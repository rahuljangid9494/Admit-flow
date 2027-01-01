package com.admitflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AllotmentRoundTest {
    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    static final String PDF = "%PDF-1.4 demo";
    final MockHttpSession session = new MockHttpSession();
    String csrf;

    record Submitted(String id, String key) {}

    @BeforeEach
    void initCsrf() throws Exception {
        var response = mvc.perform(get("/api/v1/auth/csrf").session(session)).andReturn().getResponse();
        csrf = json.readTree(response.getContentAsString()).get("token").asText();
    }

    MockHttpServletRequestBuilder send(String uri, String body) {
        return post(uri).session(session).header("X-CSRF-TOKEN", csrf)
                .contentType("application/json").content(body);
    }

    Submitted submitApplicant(String name, String mobile) throws Exception {
        String form = """
                {"studentName":"%s","parentMobile":"%s","dob":"2009-05-10",
                 "course":"JEE 2-Yr (XI)","centre":"Indra Vihar","source":"Web","feePlan":"One shot"}
                """.formatted(name, mobile);
        var res = mvc.perform(multipart("/api/v1/applications")
                        .file(new MockMultipartFile("form", "form.json", "application/json", form.getBytes()))
                        .file(new MockMultipartFile("documents", "id.pdf", "application/pdf", PDF.getBytes()))
                        .session(session).header("X-CSRF-TOKEN", csrf))
                .andExpect(status().isCreated()).andReturn();
        var body = json.readTree(res.getResponse().getContentAsString());
        return new Submitted(body.get("id").asText(), body.get("key").asText());
    }

    @Test
    void allotmentIsDeterministicAndHiddenUntilApprovedByAuthorizedStaff() throws Exception {
        // 5 sample applicants (with a score tie and one unscored)
        var s1 = submitApplicant("Rohan Mehta", "9000000001");
        var s2 = submitApplicant("Ananya Verma", "9000000002");
        var s3 = submitApplicant("Kabir Singh", "9000000003");
        var s4 = submitApplicant("Meera Nair", "9000000004");
        var s5 = submitApplicant("Dev Patel", "9000000005");

        // Ensure deterministic submission timestamps for the tie between s2 and s3
        db.update("update admissions.application set submitted_at='2026-12-20T09:00:00Z' where id=?::uuid", s1.id());
        db.update("update admissions.application set submitted_at='2026-12-20T09:01:00Z' where id=?::uuid", s2.id());
        db.update("update admissions.application set submitted_at='2026-12-20T09:02:00Z' where id=?::uuid", s3.id());
        db.update("update admissions.application set submitted_at='2026-12-20T09:03:00Z' where id=?::uuid", s4.id());
        db.update("update admissions.application set submitted_at='2026-12-20T09:04:00Z' where id=?::uuid", s5.id());

        String hash = new BCryptPasswordEncoder().encode("fixture");
        db.update("insert into admissions.reviewer(username,institution,password_hash,role_code) values ('ascent-rev','ascent',?,'REVIEWER')", hash);
        db.update("insert into admissions.reviewer(username,institution,password_hash,role_code) values ('ascent-head','ascent',?,'APPROVER')", hash);
        db.update("insert into admissions.institution values ('other-inst','Other Academy')");
        db.update("insert into admissions.staff_role(institution,code,can_review,can_approve) values ('other-inst','APPROVER',true,true)");
        db.update("insert into admissions.reviewer(username,institution,password_hash,role_code) values ('other-head','other-inst',?,'APPROVER')", hash);

        // Sign in as regular reviewer (can run, cannot approve)
        mvc.perform(send("/api/v1/auth/login", "{\"username\":\"ascent-rev\",\"password\":\"fixture\"}"))
                .andExpect(status().isOk());

        mvc.perform(send("/api/v1/applications/" + s1.id() + "/score", "{\"asatScore\":180}")).andExpect(status().isOk());
        mvc.perform(send("/api/v1/applications/" + s2.id() + "/score", "{\"asatScore\":210}")).andExpect(status().isOk());
        mvc.perform(send("/api/v1/applications/" + s3.id() + "/score", "{\"asatScore\":210}")).andExpect(status().isOk());
        mvc.perform(send("/api/v1/applications/" + s4.id() + "/score", "{\"asatScore\":225}")).andExpect(status().isOk());
        // s5 left unscored (absent)

        var created = mvc.perform(send("/api/v1/rounds",
                        "{\"course\":\"JEE 2-Yr (XI)\",\"centre\":\"Indra Vihar\",\"starCapacity\":2,\"regularCapacity\":2}"))
                .andExpect(status().isCreated()).andReturn();
        String roundId = json.readTree(created.getResponse().getContentAsString()).get("id").asText();

        // Run twice on the same data and verify both runs produce the exact same order and batches
        var run1 = json.readTree(mvc.perform(send("/api/v1/rounds/" + roundId + "/run", "{}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        var run2 = json.readTree(mvc.perform(send("/api/v1/rounds/" + roundId + "/run", "{}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        List<String> order1 = extractOrder(run1.get("allotments"));
        List<String> order2 = extractOrder(run2.get("allotments"));
        assertThat(order1).containsExactly(
                s4.id() + ":1:STAR",
                s2.id() + ":2:STAR",
                s3.id() + ":3:REG-1",
                s1.id() + ":4:REG-1",
                s5.id() + ":5:REG-1"
        );
        assertThat(order2).isEqualTo(order1);

        String topAllotmentId = run2.get("allotments").get(0).get("id").asText();

        // Results must stay hidden from applicants before approval
        mvc.perform(get("/api/v1/applications/" + s4.id()).header("X-Application-Key", s4.key()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allotment").doesNotExist());
        mvc.perform(post("/api/v1/allotments/" + topAllotmentId + "/accept")
                        .session(session).header("X-CSRF-TOKEN", csrf)
                        .header("X-Application-Key", s4.key()))
                .andExpect(status().isNotFound());

        // Regular reviewer without approval rights cannot approve
        mvc.perform(send("/api/v1/rounds/" + roundId + "/approve", "{}"))
                .andExpect(status().isForbidden());

        // Approver from another institution gets 404
        mvc.perform(send("/api/v1/auth/login", "{\"username\":\"other-head\",\"password\":\"fixture\"}"))
                .andExpect(status().isOk());
        mvc.perform(send("/api/v1/rounds/" + roundId + "/approve", "{}"))
                .andExpect(status().isNotFound());

        // Authorized approver approves the round and records staff name + timestamp
        mvc.perform(send("/api/v1/auth/login", "{\"username\":\"ascent-head\",\"password\":\"fixture\"}"))
                .andExpect(status().isOk());
        mvc.perform(send("/api/v1/rounds/" + roundId + "/approve", "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedBy").value("ascent-head"))
                .andExpect(jsonPath("$.approvedAt").isNotEmpty());

        // Now applicant can see the approved result with staff name and time, and accept the seat
        mvc.perform(get("/api/v1/applications/" + s4.id()).header("X-Application-Key", s4.key()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allotment.rank").value(1))
                .andExpect(jsonPath("$.allotment.batchName").value("STAR"))
                .andExpect(jsonPath("$.allotment.approvedBy").value("ascent-head"))
                .andExpect(jsonPath("$.allotment.approvedAt").isNotEmpty());

        mvc.perform(post("/api/v1/allotments/" + topAllotmentId + "/accept")
                        .session(session).header("X-CSRF-TOKEN", csrf)
                        .header("X-Application-Key", s4.key()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchName").value("STAR"))
                .andExpect(jsonPath("$.acceptedAt").isNotEmpty());
    }

    private static List<String> extractOrder(JsonNode allotments) {
        List<String> out = new ArrayList<>();
        for (JsonNode item : allotments) {
            out.add(item.get("applicationId").asText() + ":" + item.get("rank").asInt() + ":" + item.get("batchName").asText());
        }
        return out;
    }
}
