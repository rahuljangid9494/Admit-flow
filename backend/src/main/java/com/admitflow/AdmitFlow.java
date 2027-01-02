package com.admitflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class AdmitFlow {
    public static void main(String[] args) {
        SpringApplication.run(AdmitFlow.class, args);
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        // CSRF stays enabled. Application access is checked per record in the API.
        return http.authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                .requestMatchers("/actuator/health", "/api/v1/health", "/api/v1/auth/**",
                        "/api/v1/courses", "/api/v1/courses/*",
                        "/api/v1/applications", "/api/v1/applications/**",
                        "/api/v1/rounds", "/api/v1/rounds/**",
                        "/api/v1/allotments/**").permitAll()
                .anyRequest().denyAll())
            .build();
    }
}
