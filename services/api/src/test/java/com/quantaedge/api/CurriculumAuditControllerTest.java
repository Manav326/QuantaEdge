package com.quantaedge.api;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class CurriculumAuditControllerTest {
  @Test
  void unauthenticatedRequestsToCurriculumAuditAreRejected() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    AuthorizationService authorization = new AuthorizationService(jdbc);
    CurriculumAuditController controller = new CurriculumAuditController(jdbc, authorization);

    assertThrows(SecurityException.class, () -> controller.audit(null));
    assertThrows(SecurityException.class, () -> controller.strictAudit(null));
    verifyNoInteractions(jdbc);
  }

  @Test
  void learnerIdentityCannotAccessCurriculumAudit() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    AuthorizationService authorization = new AuthorizationService(jdbc);
    CurriculumAuditController controller = new CurriculumAuditController(jdbc, authorization);
    AuthContext student = new AuthContext(null, 42L, null, "STUDENT", "Student", "STUDENT");

    assertThrows(SecurityException.class, () -> controller.audit(student));
    assertThrows(SecurityException.class, () -> controller.strictAudit(student));
    verifyNoInteractions(jdbc);
  }
}
