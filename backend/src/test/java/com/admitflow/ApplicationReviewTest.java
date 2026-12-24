package com.admitflow;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ApplicationReviewTest {
    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;

    final MockHttpSession session = new MockHttpSession();
    static final String API = "/api/v1/applications";
    static final String FORM = """
            {"studentName":"Demo Student","parentMobile":"9000000000","dob":"2009-04-02",
             "course":"NEET Repeater","centre":"Demo","source":"Web","feePlan":"One shot"}
            """;
    static final String PDF = "%PDF-1.4 demo";
    String csrf;

    @BeforeEach
    void start() throws Exception {
        var response = mvc.perform(get("/api/v1/auth/csrf").session(session)).andReturn().getResponse();
        csrf = json.readTree(response.getContentAsString()).get("token").asText();
    }

    MockHttpServletRequestBuilder send(String uri, String body) {
        return post(uri).session(session).header("X-CSRF-TOKEN", csrf).contentType("application/json").content(body);
    }

    MockMultipartFile file(String name) {
        return new MockMultipartFile("documents", name, "application/pdf", PDF.getBytes());
    }

    MockMultipartFile form() {
        return new MockMultipartFile("form", "form.json", "application/json", FORM.getBytes());
    }

    @Test
    void staffSeeOnlyTheirCoursesAndLoseAccessWhenRoleIsRevoked() throws Exception {
        db.update("insert into admissions.institution values ('north','North Academy')");
        db.update("insert into admissions.staff_role values ('north','REVIEWER',true)");
        db.update("insert into admissions.course(institution,name) values ('north','JEE Repeater')");
        db.update("insert into admissions.reviewer(username,institution,password_hash) values ('north-user','north',?)",
                new BCryptPasswordEncoder().encode("fixture"));
        String sql = "select id::text from admissions.course where institution=? and name='JEE Repeater'";
        String own = db.queryForObject(sql, String.class, "north");
        String foreign = db.queryForObject(sql, String.class, "ascent");
        String courses = "/api/v1/courses";
        mvc.perform(get(courses)).andExpect(status().isForbidden());
        mvc.perform(send("/api/v1/auth/login","{\"username\":\"north-user\",\"password\":\"fixture\"}"))
                .andExpect(status().isOk());
        mvc.perform(get(courses).session(session).param("institution","ascent"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(own));
        mvc.perform(get(courses+"/"+own).session(session)).andExpect(status().isOk());
        mvc.perform(get(courses+"/"+foreign).session(session).header("X-Institution-Id","ascent"))
                .andExpect(status().isNotFound());
        db.update("update admissions.staff_role set can_review=false where institution='north'");
        mvc.perform(get(courses).session(session)).andExpect(status().isForbidden());
        mvc.perform(get(API).session(session)).andExpect(status().isForbidden());
    }

    @Test
    void requiresDocumentsAndRollsBackInvalidFiles() throws Exception {
        int before = db.queryForObject("select count(*) from admissions.application", Integer.class);
        mvc.perform(multipart(API).file(form()).session(session).header("X-CSRF-TOKEN", csrf))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(API).file(form()).file(file("good.pdf")).file(file("bad.png"))
                .session(session).header("X-CSRF-TOKEN", csrf)).andExpect(status().isUnsupportedMediaType());
        assertThat(db.queryForObject("select count(*) from admissions.application", Integer.class)).isEqualTo(before);
    }

    @Test
    void applicantSeesEachDecisionAndOnlyStaffCanReview() throws Exception {
        var result = mvc.perform(multipart(API).file(form()).file(file("a.pdf")).file(file("b.pdf"))
                .session(session).header("X-CSRF-TOKEN", csrf)).andExpect(status().isCreated()).andReturn();
        var receipt = json.readTree(result.getResponse().getContentAsString());
        String uri = API + "/" + receipt.get("id").asText();
        String key = receipt.get("key").asText();
        mvc.perform(get(uri).header("X-Application-Key","wrong")).andExpect(status().isNotFound());
        var view = mvc.perform(get(uri).header("X-Application-Key", key))
                .andExpect(jsonPath("$.documents[0].status").value("PENDING")).andReturn();
        var docs = json.readTree(view.getResponse().getContentAsString()).get("documents");
        String first = uri + "/documents/" + docs.get(0).get("id").asText();
        String second = uri + "/documents/" + docs.get(1).get("id").asText();
        String verify = "{\"status\":\"VERIFIED\"}";
        mvc.perform(send(first + "/verify", verify)).andExpect(status().isForbidden());
        mvc.perform(get(first)).andExpect(status().isForbidden());
        String hash = new BCryptPasswordEncoder().encode("fixture");
        db.update("insert into admissions.institution values ('other','Test Academy')");
        db.update("insert into admissions.staff_role values ('other','REVIEWER',true)");
        for (String institution : new String[]{"other","ascent"}) {
            db.update("insert into admissions.reviewer(username,institution,password_hash) values (?,?,?)",
                    institution, institution, hash);
            mvc.perform(send("/api/v1/auth/login", "{\"username\":\"" + institution + "\",\"password\":\"fixture\"}"))
                    .andExpect(status().isOk());
            if (institution.equals("other")) {
                mvc.perform(get(API).session(session)).andExpect(jsonPath("$").isEmpty());
                mvc.perform(get(uri).session(session).header("X-Application-Key",key))
                        .andExpect(status().isNotFound());
                mvc.perform(get(uri).session(session)).andExpect(status().isNotFound());
                mvc.perform(get(first).session(session)).andExpect(status().isNotFound());
                mvc.perform(send(first + "/verify", verify)).andExpect(status().isNotFound());
            }
        }
        mvc.perform(get(first).session(session)).andExpect(content().bytes(PDF.getBytes()));
        mvc.perform(send(first + "/verify", verify)).andExpect(status().isOk());
        mvc.perform(send(second + "/verify","{\"status\":\"REJECTED\",\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(send(second + "/verify","{\"status\":\"REJECTED\",\"reason\":\"Unreadable\"}"))
                .andExpect(status().isOk());
        mvc.perform(get(uri).header("X-Application-Key",key))
                .andExpect(jsonPath("$.documents[0].status").value("VERIFIED"))
                .andExpect(jsonPath("$.documents[1].status").value("REJECTED"))
                .andExpect(jsonPath("$.documents[1].reason").value("Unreadable"));
        mvc.perform(send("/api/v1/auth/logout","{}")).andExpect(status().isOk());
    }
}
