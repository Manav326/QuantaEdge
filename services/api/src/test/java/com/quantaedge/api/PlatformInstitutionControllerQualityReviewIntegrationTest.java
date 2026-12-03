package com.quantaedge.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Exercises HRMS quality review and source resubmission against the migrated PostgreSQL schema.
 * Only the reviewer permission decision is stubbed; release rows, fingerprint gates, lifecycle
 * events, audit events and the resubmission transition all use the real database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class PlatformInstitutionControllerQualityReviewIntegrationTest {

  private static final String REVIEW_NOTE = "Submitted content is stale; correct and resubmit.";
  private static final AuthContext REVIEWER =
      new AuthContext(null, null, null, "PLATFORM_OWNER", "Synthetic HRMS reviewer", "HRMS");

  @Autowired private JdbcTemplate jdbc;
  @Autowired private InstitutionCourseReleaseWorkflowService releaseWorkflow;
  @Autowired private ObjectMapper objectMapper;

  @Test
  void staleReleaseCanBeRejectedThenSourceCanSubmitANewCurrentRelease() {
    Fixture stale = createStaleRelease();

    Map<String,Object> result = controller().reviewCourseRelease(stale.releaseId(),
        Map.of("approved", false, "notes", REVIEW_NOTE), REVIEWER);

    assertEquals("REJECTED", result.get("status"));
    Map<String,Object> rejected = jdbc.queryForMap("""
      select release_state,quality_review_notes,quality_reviewed_at
      from institution_course_release where id=?
      """, stale.releaseId());
    assertEquals("REJECTED", rejected.get("release_state"));
    assertEquals(REVIEW_NOTE, rejected.get("quality_review_notes"));
    assertTrue(rejected.get("quality_reviewed_at") instanceof Timestamp);

    assertEquals(1L, count("""
      select count(*) from institution_course_lifecycle_event
      where course_release_id=? and event_type='RELEASE_QUALITY_REJECTED'
        and details->>'approved'='false' and details->>'notes'=?
      """, stale.releaseId(), REVIEW_NOTE));
    assertEquals(1L, count("""
      select count(*) from institution_audit_log
      where action='COURSE_RELEASE_QUALITY_REVIEWED' and target_id=?
      """, String.valueOf(stale.releaseId())));

    // Rejection is a terminal decision for this immutable release snapshot. The source
    // workflow must create a new release version instead of reopening or overwriting it.
    Map<String,Object> resubmitted = releaseWorkflow.submitRelease(
        stale.courseId(), stale.sourceInstitutionId(), null, null);
    assertEquals(true, resubmitted.get("submitted"));
    assertEquals("IN_QUALITY_REVIEW", resubmitted.get("status"));
    long newReleaseId = ((Number) resubmitted.get("releaseId")).longValue();
    int newReleaseVersion = ((Number) resubmitted.get("releaseVersion")).intValue();

    assertNotEquals(stale.releaseId(), newReleaseId);
    assertTrue(newReleaseVersion > stale.releaseVersion());
    assertEquals("REJECTED", jdbc.queryForObject(
        "select release_state from institution_course_release where id=?",
        String.class, stale.releaseId()));
    assertEquals("IN_QUALITY_REVIEW", jdbc.queryForObject(
        "select release_state from institution_course_release where id=?",
        String.class, newReleaseId));

    String newFingerprint = jdbc.queryForObject(
        "select content_fingerprint from institution_course_release where id=?",
        String.class, newReleaseId);
    Timestamp newUpdatedAt = jdbc.queryForObject(
        "select updated_at from institution_course_release where id=?",
        Timestamp.class, newReleaseId);
    assertTrue(Boolean.TRUE.equals(jdbc.queryForObject(
        "select course_release_fingerprint_current(?,?,?)", Boolean.class,
        stale.courseId(), newFingerprint.trim(), newUpdatedAt)),
        "A newly submitted release must capture the current content fingerprint.");

    assertEquals(1L, count("""
      select count(*) from institution_course_lifecycle_event
      where course_release_id=? and event_type='RELEASE_SUBMITTED'
      """, newReleaseId));
  }

  @Test
  void staleReleaseCannotBeApprovedEvenWhenReviewerEchoesItsSavedFingerprint() {
    Fixture stale = createStaleRelease();

    ResponseStatusException error = assertThrows(ResponseStatusException.class,
        () -> controller().reviewCourseRelease(stale.releaseId(), Map.of(
            "approved", true,
            "notes", "Reviewed the submitted release.",
            "reviewedContentFingerprint", stale.fingerprint()), REVIEWER));

    assertEquals(409, error.getStatusCode().value());
    assertEquals("IN_QUALITY_REVIEW", jdbc.queryForObject(
        "select release_state from institution_course_release where id=?",
        String.class, stale.releaseId()));
    assertEquals(0L, count("""
      select count(*) from institution_course_lifecycle_event where course_release_id=?
      """, stale.releaseId()));
    assertEquals(0L, count("""
      select count(*) from institution_audit_log
      where action='COURSE_RELEASE_QUALITY_REVIEWED' and target_id=?
      """, String.valueOf(stale.releaseId())));
  }

  private PlatformInstitutionController controller() {
    AuthorizationService authorization = mock(AuthorizationService.class);
    when(authorization.requirePermission(REVIEWER, "QE_PLATFORM_OWNER")).thenReturn(REVIEWER);
    return new PlatformInstitutionController(
        jdbc, authorization, mock(InstitutionAuthService.class), objectMapper);
  }

  private Fixture createStaleRelease() {
    long sourceInstitutionId = jdbc.queryForObject("""
      select id from institution_tenant
      where tenant_code='QUANTA-EDGE' and status='ACTIVE'
      """, Long.class);
    long courseId = jdbc.queryForObject("""
      select p.id
      from curriculum_program p
      join institution_course_identity identity
        on identity.id=p.course_identity_id
       and identity.status='ACTIVE'
       and identity.source_institution_id=?
       and identity.course_type_code=p.course_type_code
      where identity.stable_course_key='CLASS_6'
        and p.status='ACTIVE' and p.code<>'GENERAL'
      order by p.content_version_no desc,p.id desc
      limit 1
      """, Long.class, sourceInstitutionId);
    int releaseVersion = jdbc.queryForObject("""
      select coalesce(max(release_version),0)+1
      from institution_course_release where source_institution_id=? and program_id=?
      """, Integer.class, sourceInstitutionId, courseId);
    String staleFingerprint = jdbc.queryForObject(
        "select md5('stale-quality-review:' || clock_timestamp()::text || random()::text)",
        String.class);
    long releaseId = jdbc.queryForObject("""
      insert into institution_course_release(
        source_institution_id,program_id,release_version,release_state,
        content_fingerprint,submitted_at,legacy_migration,created_at,updated_at
      ) values(
        ?,?,?, 'IN_QUALITY_REVIEW',?,now(),false,now(),
        (select installed_on::timestamptz - interval '2 minutes'
         from flyway_schema_history
         where version='196' and success=true
         order by installed_rank desc limit 1)
      )
      returning id
      """, Long.class, sourceInstitutionId, courseId, releaseVersion, staleFingerprint);
    Timestamp updatedAt = jdbc.queryForObject(
        "select updated_at from institution_course_release where id=?",
        Timestamp.class, releaseId);
    assertFalse(Boolean.TRUE.equals(jdbc.queryForObject(
        "select course_release_fingerprint_current(?,?,?)", Boolean.class,
        courseId, staleFingerprint, updatedAt)),
        "The fixture must represent a release whose saved fingerprint is stale.");
    return new Fixture(sourceInstitutionId, courseId, releaseId, releaseVersion, staleFingerprint);
  }

  private long count(String sql, Object... args) {
    Long result = jdbc.queryForObject(sql, Long.class, args);
    return result == null ? 0L : result;
  }

  private record Fixture(
      long sourceInstitutionId,
      long courseId,
      long releaseId,
      int releaseVersion,
      String fingerprint) {}
}
