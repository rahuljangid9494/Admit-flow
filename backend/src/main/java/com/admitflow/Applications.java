package com.admitflow;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.*;

import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
public class Applications {
    private static final String ACADEMY = "ascent";
    private final JdbcClient db;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    Applications(JdbcClient db) {
        this.db = db;
    }

    record Login(@NotBlank @Size(max=80) String username, @NotBlank @Size(max=72) String password) {}
    record Staff(String institution, String hash) {}
    record Form(@NotBlank @Size(max=120) String studentName, @NotNull @Past LocalDate dob,
                @NotNull @Pattern(regexp="[0-9]{10}") String parentMobile,
                @NotNull @Pattern(regexp="(JEE|NEET) (2-Yr \\(XI\\)|1-Yr \\(XII\\)|Repeater)") String course,
                @NotBlank @Size(max=80) String centre, @NotBlank @Size(max=80) String source,
                @NotNull @Pattern(regexp="One shot|2 instalments|3 instalments") String feePlan) {}
    record Decision(@NotNull @Pattern(regexp="VERIFIED|REJECTED") String status,
                    @Size(max=500) String reason) {}
    record Receipt(UUID id, String key) {}

    @GetMapping("/health")
    Map<String,String> health() {
        db.sql("select 1").query(Integer.class).single();
        return Map.of("status", "UP");
    }

    @GetMapping("/auth/csrf")
    Map<String,String> csrf(CsrfToken token) {
        return Map.of("token", token.getToken());
    }

    @PostMapping("/auth/login")
    void login(@Valid @RequestBody Login login, HttpServletRequest request) {
        var staff = db.sql("select institution, password_hash as hash from admissions.reviewer where username=?")
                .param(login.username()).query(Staff.class).optional()
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED));
        if (!passwords.matches(login.password(), staff.hash())) throw new ResponseStatusException(UNAUTHORIZED);
        var session = request.getSession();
        request.changeSessionId();
        session.setAttribute("reviewer", login.username());
        session.setAttribute("reviewInstitution", staff.institution());
    }

    @PostMapping("/auth/logout")
    void logout(HttpSession session) {
        session.invalidate();
    }

    private String institution(HttpSession session) {
        var username = (String) session.getAttribute("reviewer");
        if (username == null) throw new ResponseStatusException(FORBIDDEN);
        // Recheck permissions on every request so revocation takes effect immediately.
        return db.sql("""
                select r.institution from admissions.reviewer r
                join admissions.staff_role s on s.institution=r.institution and s.code=r.role_code
                where r.username=? and r.institution=? and s.can_review
                """).params(username, session.getAttribute("reviewInstitution"))
                .query(String.class).optional().orElseThrow(() -> new ResponseStatusException(FORBIDDEN));
    }

    @GetMapping("/courses")
    List<Map<String,Object>> courses(HttpSession session) {
        return db.sql("select id, name from admissions.course where institution=? order by name")
                .param(institution(session)).query().listOfRows();
    }

    @GetMapping("/courses/{id}")
    Map<String,Object> course(@PathVariable UUID id, HttpSession session) {
        var rows = db.sql("select id, name from admissions.course where id=? and institution=?")
                .params(id, institution(session)).query().listOfRows();
        if (rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        return rows.getFirst();
    }

    private static byte[] hash(String key) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @PostMapping(value="/applications", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(CREATED)
    @Transactional(rollbackFor=IOException.class)
    public Receipt submit(@Valid @RequestPart Form form,
                          @RequestPart List<MultipartFile> documents) throws IOException {
        if (documents.isEmpty() || documents.size() > 5) throw new ResponseStatusException(BAD_REQUEST);
        UUID id = UUID.randomUUID();
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        String key = HexFormat.of().formatHex(bytes);
        db.sql("""
                insert into admissions.application
                (id,institution,access_hash,student_name,dob,parent_mobile,course,centre,source,fee_plan)
                values (?,?,?,?,?,?,?,?,?,?)
                """).params(id, ACADEMY, hash(key), form.studentName().strip(), form.dob(), form.parentMobile(),
                        form.course(), form.centre().strip(), form.source().strip(), form.feePlan()).update();
        for (var document : documents) {
            byte[] content = document.getBytes();
            String name = Objects.toString(document.getOriginalFilename(), "");
            if (name.isBlank() || name.length() > 180 || name.matches("(?s).*[\\p{Cntrl}/\\\\].*"))
                throw new ResponseStatusException(BAD_REQUEST);
            String type = mediaType(content, name.toLowerCase(Locale.ROOT));
            db.sql("insert into admissions.document(id,application_id,filename,media_type,content) values (?,?,?,?,?)")
                    .params(UUID.randomUUID(), id, name, type, content).update();
        }
        return new Receipt(id, key);
    }

    private String mediaType(byte[] data, String name) {
        if (data.length >= 8) {
            String prefix = HexFormat.of().formatHex(data, 0, 8);
            if (name.endsWith(".pdf") && prefix.startsWith("255044462d")) return "application/pdf";
            if (name.endsWith(".png") && prefix.equals("89504e470d0a1a0a")) return "image/png";
            if (name.matches(".*\\.jpe?g") && prefix.startsWith("ffd8ff")) return "image/jpeg";
        }
        throw new ResponseStatusException(UNSUPPORTED_MEDIA_TYPE);
    }

    @GetMapping("/applications")
    List<Map<String,Object>> queue(HttpSession session) {
        return db.sql("""
                select id, student_name as "studentName", course from admissions.application
                where institution=? order by submitted_at desc
                """).param(institution(session)).query().listOfRows();
    }

    @GetMapping("/applications/{id}")
    Map<String,Object> get(@PathVariable UUID id, @RequestHeader(value="X-Application-Key",required=false) String key,
                           HttpSession session) {
        boolean staffSession = session.getAttribute("reviewer") != null;
        String scope = staffSession || key == null ? institution(session) : ACADEMY;
        var query = db.sql("""
                select id, student_name as "studentName", course, centre, submitted_at as "submittedAt"
                from admissions.application where id=? and institution=?
                """ + (key == null ? "" : " and access_hash=?"))
                .params(id, scope);
        if (key != null) query = query.param(hash(key));
        var rows = query.query().listOfRows();
        if (rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        var result = new LinkedHashMap<>(rows.getFirst());
        var docs = db.sql("""
                select id,filename,status,reason from admissions.document
                where application_id=? order by filename,id
                """).param(id).query().listOfRows();
        result.put("documents", docs);
        result.put("status", docs.stream().anyMatch(d -> "REJECTED".equals(d.get("status"))) ? "REJECTED" :
                docs.stream().allMatch(d -> "VERIFIED".equals(d.get("status"))) ? "VERIFIED" : "PENDING");
        var allotment = db.sql("""
                select al.id, al.round_id as "roundId", al.merit_rank as "rank",
                       al.asat_score as "asatScore", al.batch_name as "batchName",
                       r.status, r.approved_by as "approvedBy", r.approved_at as "approvedAt",
                       al.accepted_at as "acceptedAt"
                from admissions.allotment al
                join admissions.allotment_round r on r.id = al.round_id
                where al.application_id=?""" + (staffSession ? "" : " and r.status='APPROVED'") + """
                order by r.approved_at desc nulls last, r.created_at desc
                limit 1
                """).param(id).query().listOfRows();
        if (!allotment.isEmpty()) result.put("allotment", allotment.getFirst());
        return result;
    }

    @GetMapping("/applications/{id}/documents/{docId}")
    ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID docId, HttpSession session) {
        var file = db.sql("""
                select filename,content from admissions.document d
                join admissions.application a on d.application_id=a.id
                where a.id=? and d.id=? and a.institution=?
                """).params(id, docId, institution(session)).query().listOfRows();
        if (file.isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        var row = file.getFirst();
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("Content-Disposition", ContentDisposition.attachment()
                        .filename((String)row.get("filename"), StandardCharsets.UTF_8).build().toString())
                .body((byte[]) row.get("content"));
    }

    @PostMapping("/applications/{id}/documents/{docId}/verify")
    void review(@PathVariable UUID id, @PathVariable UUID docId, @Valid @RequestBody Decision decision,
                HttpSession session) {
        String tenant = institution(session);
        String reason = Objects.toString(decision.reason(), "").strip();
        if (decision.status().equals("REJECTED") && reason.isBlank()) throw new ResponseStatusException(BAD_REQUEST);
        int updated = db.sql("""
                update admissions.document d set status=?, reason=nullif(?,''), reviewed_at=now()
                from admissions.application a where a.id=d.application_id and a.id=? and d.id=? and a.institution=?
                """).params(decision.status(), reason, id, docId, tenant).update();
        if (updated != 1) throw new ResponseStatusException(NOT_FOUND);
    }
}
