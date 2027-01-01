package com.admitflow;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
public class Allotments {
    private final JdbcClient db;

    Allotments(JdbcClient db) {
        this.db = db;
    }

    record ScoreInput(@Min(0) @Max(240) Integer asatScore) {}
    record NewRound(@NotBlank @Size(max = 40) String course,
                    @NotBlank @Size(max = 80) String centre,
                    @Min(1) Integer starCapacity,
                    @Min(1) Integer regularCapacity) {}
    record StaffUser(String username, String institution, boolean canApprove) {}
    record RoundRow(UUID id, String institution, String course, String centre,
                    int starCapacity, int regularCapacity, String status) {}

    private StaffUser staff(HttpSession session, boolean requireApproval) {
        var username = (String) session.getAttribute("reviewer");
        if (username == null) throw new ResponseStatusException(FORBIDDEN);
        var user = db.sql("""
                select r.username, r.institution, s.can_approve as "canApprove"
                from admissions.reviewer r
                join admissions.staff_role s on s.institution=r.institution and s.code=r.role_code
                where r.username=? and r.institution=? and s.can_review
                """).params(username, session.getAttribute("reviewInstitution"))
                .query(StaffUser.class).optional()
                .orElseThrow(() -> new ResponseStatusException(FORBIDDEN));
        if (requireApproval && !user.canApprove()) throw new ResponseStatusException(FORBIDDEN);
        return user;
    }

    @PostMapping("/applications/{id}/score")
    void setScore(@PathVariable UUID id, @Valid @RequestBody ScoreInput input, HttpSession session) {
        var user = staff(session, false);
        int updated = db.sql("""
                update admissions.application set asat_score=?
                where id=? and institution=?
                """).params(input.asatScore(), id, user.institution()).update();
        if (updated != 1) throw new ResponseStatusException(NOT_FOUND);
    }

    @PostMapping("/rounds")
    @ResponseStatus(CREATED)
    Map<String, Object> createRound(@Valid @RequestBody NewRound body, HttpSession session) {
        var user = staff(session, false);
        int starCap = body.starCapacity() == null ? AllotmentOrder.DEFAULT_STAR_CAPACITY : body.starCapacity();
        int regCap = body.regularCapacity() == null ? AllotmentOrder.DEFAULT_REGULAR_CAPACITY : body.regularCapacity();
        Integer exists = db.sql("select count(*) from admissions.course where institution=? and name=?")
                .params(user.institution(), body.course()).query(Integer.class).single();
        if (exists == 0) throw new ResponseStatusException(BAD_REQUEST);

        UUID id = UUID.randomUUID();
        db.sql("""
                insert into admissions.allotment_round
                (id, institution, course, centre, star_capacity, regular_capacity)
                values (?,?,?,?,?,?)
                """).params(id, user.institution(), body.course(), body.centre().strip(), starCap, regCap).update();
        return Map.of("id", id, "course", body.course(), "centre", body.centre().strip(), "status", "DRAFT");
    }

    @PostMapping("/rounds/{id}/run")
    @Transactional
    public Map<String, Object> run(@PathVariable UUID id, HttpSession session) {
        var user = staff(session, false);
        var round = db.sql("""
                select id, institution, course, centre,
                       star_capacity as "starCapacity", regular_capacity as "regularCapacity", status
                from admissions.allotment_round where id=? and institution=?
                """).params(id, user.institution()).query(RoundRow.class).optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        if ("APPROVED".equals(round.status())) throw new ResponseStatusException(CONFLICT);

        var rows = db.sql("""
                select id, asat_score, submitted_at from admissions.application
                where institution=? and course=? and centre=?
                order by id
                """).params(round.institution(), round.course(), round.centre()).query().listOfRows();

        List<AllotmentOrder.Entry> entries = new ArrayList<>(rows.size());
        for (var r : rows) {
            Number score = (Number) r.get("asat_score");
            Instant submitted = ((Timestamp) r.get("submitted_at")).toInstant();
            entries.add(new AllotmentOrder.Entry((UUID) r.get("id"), score == null ? null : score.intValue(), submitted));
        }

        List<AllotmentOrder.Slot> slots = AllotmentOrder.rank(entries, round.starCapacity(), round.regularCapacity());
        db.sql("delete from admissions.allotment where round_id=?").param(id).update();
        for (var slot : slots) {
            db.sql("""
                    insert into admissions.allotment (id, round_id, application_id, merit_rank, asat_score, batch_name)
                    values (?,?,?,?,?,?)
                    """).params(UUID.randomUUID(), id, slot.applicationId(), slot.rank(), slot.asatScore(), slot.batchName()).update();
        }
        return roundView(id, user.institution());
    }

    @PostMapping("/rounds/{id}/approve")
    @Transactional
    public Map<String, Object> approve(@PathVariable UUID id, HttpSession session) {
        var user = staff(session, true);
        var round = db.sql("""
                select id, institution, course, centre,
                       star_capacity as "starCapacity", regular_capacity as "regularCapacity", status
                from admissions.allotment_round where id=? and institution=?
                """).params(id, user.institution()).query(RoundRow.class).optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        if ("APPROVED".equals(round.status())) throw new ResponseStatusException(CONFLICT);

        int count = db.sql("select count(*) from admissions.allotment where round_id=?")
                .param(id).query(Integer.class).single();
        if (count == 0) throw new ResponseStatusException(CONFLICT);

        db.sql("""
                update admissions.allotment_round
                set status='APPROVED', approved_by=?, approved_at=now()
                where id=? and institution=?
                """).params(user.username(), id, user.institution()).update();
        return roundView(id, user.institution());
    }

    @GetMapping("/rounds/{id}/allotments")
    Map<String, Object> list(@PathVariable UUID id, HttpSession session) {
        var user = staff(session, false);
        return roundView(id, user.institution());
    }

    @PostMapping("/allotments/{id}/accept")
    Map<String, Object> accept(@PathVariable UUID id,
                               @RequestHeader(value = "X-Application-Key", required = false) String key) {
        if (key == null || key.isBlank()) throw new ResponseStatusException(NOT_FOUND);
        int updated = db.sql("""
                update admissions.allotment al
                set accepted_at = coalesce(al.accepted_at, now())
                from admissions.allotment_round r, admissions.application a
                where al.round_id = r.id and al.application_id = a.id
                  and al.id = ? and r.status = 'APPROVED' and a.access_hash = ?
                """).params(id, sha256(key)).update();
        if (updated != 1) throw new ResponseStatusException(NOT_FOUND);
        return db.sql("""
                select id, round_id as "roundId", application_id as "applicationId",
                       merit_rank as "rank", batch_name as "batchName", accepted_at as "acceptedAt"
                from admissions.allotment where id=?
                """).param(id).query().listOfRows().getFirst();
    }

    private Map<String, Object> roundView(UUID roundId, String institution) {
        var rounds = db.sql("""
                select id, course, centre, status,
                       approved_by as "approvedBy", approved_at as "approvedAt"
                from admissions.allotment_round where id=? and institution=?
                """).params(roundId, institution).query().listOfRows();
        if (rounds.isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        var result = new LinkedHashMap<>(rounds.getFirst());
        var items = db.sql("""
                select al.id, al.application_id as "applicationId", a.student_name as "studentName",
                       al.merit_rank as "rank", al.asat_score as "asatScore",
                       al.batch_name as "batchName", al.accepted_at as "acceptedAt"
                from admissions.allotment al
                join admissions.application a on a.id = al.application_id
                where al.round_id=?
                order by al.merit_rank
                """).param(roundId).query().listOfRows();
        result.put("allotments", items);
        return result;
    }

    private static byte[] sha256(String key) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
