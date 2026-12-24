package com.admitflow;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdmitFlowTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:16-alpine");

    @Test
    void migratesDatabase(@Autowired JdbcTemplate jdbc) {
        assertThat(jdbc.queryForObject(
            "select count(*) from information_schema.schemata where schema_name='admissions'",
            Integer.class)).isEqualTo(1);
    }

    @Test
    void exposesHealthAndRestrictsEnvironment(@Autowired TestRestTemplate client) {
        var missing = client.getForEntity("/api/v1/applications/00000000-0000-0000-0000-000000000000",
                String.class);
        assertThat(missing.getStatusCode().value()).isEqualTo(403);
        var invalid = client.getForEntity("/api/v1/applications/invalid", String.class);
        assertThat(invalid.getStatusCode().value()).isEqualTo(400);
        var health = client.getForEntity("/actuator/health", String.class);
        assertThat(health.getStatusCode().value()).isEqualTo(200);
        assertThat(health.getBody()).isEqualTo("{\"status\":\"UP\"}");
        assertThat(client.getForEntity("/actuator/env", String.class)
            .getStatusCode().value()).isEqualTo(403);
    }
}
