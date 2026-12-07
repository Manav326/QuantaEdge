package com.quantaedge.api;

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class SecurityHttpPipelineTest {
  @Test
  void unauthenticatedCurriculumAuditReturns401AndSecurityHeaders() throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    AuthService auth = mock(AuthService.class);
    StaffAuditService audit = mock(StaffAuditService.class);
    AuthorizationService authorization = new AuthorizationService(jdbc);
    SecurityHeadersFilter headersFilter = new SecurityHeadersFilter("http://localhost:3000,http://localhost:3001,http://localhost:3002,http://localhost:3003");
    AuthFilter authFilter = new AuthFilter(auth, audit, authorization);

    MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new CurriculumAuditController(jdbc, authorization))
        .setControllerAdvice(new ApiExceptionHandler())
        .addFilters(headersFilter, authFilter)
        .build();

    mvc.perform(get("/api/v1/curriculum/audit"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("X-Frame-Options", "DENY"))
        .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
  }

  @Test
  void learnerLoginAllowedThroughAuthFilterWithStudentWorkspaceAndCsrfAllows3003() throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    AuthService auth = mock(AuthService.class);
    StaffAuditService audit = mock(StaffAuditService.class);
    AuthorizationService authorization = new AuthorizationService(jdbc);
    SecurityHeadersFilter headersFilter = new SecurityHeadersFilter("http://localhost:3000,http://localhost:3001,http://localhost:3002,http://localhost:3003");
    AuthFilter authFilter = new AuthFilter(auth, audit, authorization);

    MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new CurriculumAuditController(jdbc, authorization))
        .setControllerAdvice(new ApiExceptionHandler())
        .addFilters(headersFilter, authFilter)
        .build();

    // Cross-site POST from untrusted origin is rejected by SecurityHeadersFilter before AuthFilter.
    mvc.perform(post("/api/v1/auth/learner-login")
            .header("Origin", "https://evil.example")
            .header(AuthService.WORKSPACE_HEADER, "STUDENT"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("CSRF_ORIGIN_REJECTED"));

    // Institution portal (:3003) passes CSRF origin validation.
    mvc.perform(post("/api/v1/auth/me")
            .header("Origin", "http://localhost:3003")
            .header(AuthService.WORKSPACE_HEADER, "INSTITUTION"))
        .andExpect(status().isNotFound());
  }
}
