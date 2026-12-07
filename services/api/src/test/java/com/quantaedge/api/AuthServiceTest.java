package com.quantaedge.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
  @Mock private JdbcTemplate jdbc;

  @Test
  void androidLearnerSessionStoresClientTypeAndRefreshLifetimeUsesAbsoluteExpiry() {
    AuthService auth = new AuthService(jdbc, false, 168, true, 60, "");
    AuthContext student = new AuthContext(null, 81L, null, "STUDENT", "Test Learner", "STUDENT");

    auth.issueSession(student, "STUDENT", true);

    org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.ArgumentCaptor<Object[]> parameters = org.mockito.ArgumentCaptor.forClass(Object[].class);
    verify(jdbc).update(sql.capture(), parameters.capture());
    assertTrue(sql.getValue().contains("client_type"));
    Object[] args = parameters.getValue();
    assertEquals("ANDROID", args[9]);
    assertEquals(args[8], args[6], "Android refresh expiry must share the 30-day absolute expiry.");
  }

  @Test
  void localDemoOtpCanOptIntoRepeatedRequestsWithoutRateLimitQueries() throws Exception {
    String mobile = "+917070107483";
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "7070107483");
    var field = AuthService.class.getDeclaredField("allowRepeatedDemoOtp");
    field.setAccessible(true);
    field.setBoolean(auth, true);
    when(jdbc.queryForList("select active from staff_account where mobile_e164=?", mobile))
        .thenReturn(List.of());

    assertEquals("123456", auth.requestOtp("7070107483", "STAFF_LOGIN"));
    verify(jdbc, never()).queryForObject(contains("interval '1 second'"), eq(Long.class), eq(mobile), eq(60));
    verify(jdbc, never()).queryForObject(contains("interval '1 hour'"), eq(Long.class), eq(mobile));
  }

  @Test
  void configuredBootstrapAdminCanRequestOtpWithoutExistingStaffRow() {
    String mobile = "+917070107483";
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "7070107483");
    when(jdbc.queryForList("select active from staff_account where mobile_e164=?", mobile))
        .thenReturn(List.of());
    when(jdbc.queryForObject(contains("interval '1 second'"), eq(Long.class), any(Object[].class)))
        .thenReturn(0L);
    when(jdbc.queryForObject(contains("interval '1 hour'"), eq(Long.class), any(Object[].class)))
        .thenReturn(0L);

    assertEquals("123456", auth.requestOtp("7070107483", "STAFF_LOGIN"));
  }

  @Test
  void configuredLegacyAdminIsMovedToSeparateStaffIdentityAfterValidOtp() throws Exception {
    String mobile = "+917070107483";
    long otpId = 31L;
    long staffId = 41L;
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "7070107483");
    Map<String,Object> otpRow = Map.of(
        "id", otpId,
        "code_hash", hash("123456"),
        "attempts", 0,
        "expires_at", Timestamp.from(Instant.now().plusSeconds(120)),
        "purpose", "STAFF_LOGIN");
    when(jdbc.queryForList(contains("from otp_challenge"), any(Object[].class)))
        .thenReturn(List.of(otpRow));
    when(jdbc.update(contains("update otp_challenge set consumed_at=now()"), any(Object.class)))
        .thenReturn(1);
    when(jdbc.queryForList("select id, active, last_login_at from staff_account where mobile_e164=?", mobile))
        .thenReturn(List.of());
    when(jdbc.queryForObject(contains("insert into staff_account(public_id,mobile_e164,display_name,role,active)"), eq(Long.class), any(Object[].class)))
        .thenReturn(staffId);
    when(jdbc.queryForMap("select role, display_name from staff_account where id=? and active=true", staffId))
        .thenReturn(Map.of("role", "ADMIN", "display_name", "Administrator"));

    AuthContext context = auth.verifyOtp("7070107483", "123456", "STAFF_LOGIN", null, true);

    assertNotNull(context);
    assertEquals(staffId, context.staffId());
    assertEquals("ADMIN", context.role());
    verify(jdbc, never()).update(contains("update auth_session set revoked_at=now()"), eq(mobile));
    verify(jdbc, never()).update(contains("update user_account set role='PARENT', active=false"), eq(mobile));
    verify(jdbc).update(contains("insert into staff_permission_grant"), eq(staffId));
  }

  @Test
  void customerCanVerifyLoginWhenSameMobileAlsoHasStaffIdentity() throws Exception {
    String mobile = "+917070107483";
    long userId = 52L;
    Map<String,Object> otpRow = Map.of(
        "id", 71L,
        "code_hash", hash("123456"),
        "attempts", 0,
        "expires_at", Timestamp.from(Instant.now().plusSeconds(120)),
        "purpose", "LOGIN");
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "7070107483");

    when(jdbc.queryForList(contains("from otp_challenge"), any(Object[].class)))
        .thenReturn(List.of(otpRow));
    when(jdbc.update(contains("update otp_challenge set consumed_at=now()"), any(Object.class)))
        .thenReturn(1);
    when(jdbc.queryForList(
        "select id,role from user_account where mobile_e164=? and role in ('PARENT','LEARNER') and active=true", mobile))
        .thenReturn(List.of(Map.of("id", userId, "role", "PARENT")));
    when(jdbc.queryForMap("select role,display_name from user_account where id=? and active=true", userId))
        .thenReturn(Map.of("role", "PARENT", "display_name", "Existing customer"));

    AuthContext context = auth.verifyOtp("7070107483", "123456", "LOGIN", null);

    assertEquals(userId, context.userId());
    assertEquals(null, context.staffId());
    assertEquals("PARENT", context.role());
    verify(jdbc, never()).update(contains("active=true,updated_at=now(),role=?"), any(), any(), any(), any());
  }

  @Test
  void suspendedParentCannotRequestOtpForLogin() {
    String mobile = "+917070107483";
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    when(jdbc.queryForObject(
        "select exists(select 1 from user_account where mobile_e164=? and role in ('PARENT','LEARNER') and active=true)",
        Boolean.class, mobile)).thenReturn(false);
    when(jdbc.queryForObject(
        "select exists(select 1 from user_account where mobile_e164=? and role in ('PARENT','LEARNER'))",
        Boolean.class, mobile)).thenReturn(true);

    assertThrows(SecurityException.class, () -> auth.requestOtp("7070107483", "LOGIN"));
    verify(jdbc, never()).update(contains("insert into otp_challenge"), any(), any(), any());
  }

  @Test
  void validOtpCannotReactivateSuspendedParent() throws Exception {
    String mobile = "+917070107483";
    Map<String,Object> otpRow = Map.of(
        "id", 72L,
        "code_hash", hash("123456"),
        "attempts", 0,
        "expires_at", Timestamp.from(Instant.now().plusSeconds(120)),
        "purpose", "LOGIN");
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    when(jdbc.queryForList(contains("from otp_challenge"), any(Object[].class)))
        .thenReturn(List.of(otpRow));
    when(jdbc.update(contains("update otp_challenge set consumed_at=now()"), any(Object.class)))
        .thenReturn(1);
    when(jdbc.queryForList(
        "select id,role from user_account where mobile_e164=? and role in ('PARENT','LEARNER') and active=true", mobile))
        .thenReturn(List.of());
    when(jdbc.queryForObject(
        "select exists(select 1 from user_account where mobile_e164=? and role in ('PARENT','LEARNER'))",
        Boolean.class, mobile)).thenReturn(true);

    assertThrows(SecurityException.class, () -> auth.verifyOtp("7070107483", "123456", "LOGIN", null));
    verify(jdbc, never()).update(contains("update otp_challenge set consumed_at=now()"), any(Object[].class));
    verify(jdbc, never()).update(contains("active=true,updated_at=now(),role=?"), any(), any(), any(), any());
  }

  @Test
  void allowlistedBootstrapMobileIsRecognizedAsFirstAccessBeforeStaffRowExists() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "7070107483");
    when(jdbc.queryForList("select last_login_at from staff_account where mobile_e164=?", "+917070107483"))
        .thenReturn(List.of());

    assertTrue(auth.isStaffFirstAccess("7070107483"));
  }

  @Test
  void activatedStaffAccountIsRecognizedAsReturningLogin() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "7070107483");
    when(jdbc.queryForList("select last_login_at from staff_account where mobile_e164=?", "+917070107483"))
        .thenReturn(List.of(Map.of("last_login_at", Timestamp.from(Instant.now()))));

    assertFalse(auth.isStaffFirstAccess("7070107483"));
  }

  @Test
  void administratorPermissionListComesOnlyFromExplicitWorkspaceGrants() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "7070107483");
    List<String> grants = List.of("CONTENT_REVIEW", "CONTENT_PUBLISH");
    when(jdbc.queryForList(contains("from staff_permission_grant"), eq(String.class), any(Object[].class)))
        .thenReturn(grants);

    assertIterableEquals(grants, auth.permissionsForStaff(9L));
  }

  @Test
  void staffPermissionListDoesNotDependOnRoleLabel() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "7070107483");
    List<String> grants = List.of("CONTENT_VIEW", "CONTENT_EDIT");
    when(jdbc.queryForList(contains("from staff_permission_grant"), eq(String.class), any(Object[].class)))
        .thenReturn(grants);

    assertIterableEquals(grants, auth.permissionsForStaff(12L));
  }

  @Test
  void parentCannotOpenChildAsTheirLearningAccount() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");

    SecurityException error = assertThrows(SecurityException.class,
        () -> auth.selectStudent(52L, 81L));

    assertTrue(error.getMessage().contains("cannot enter a child's learning account"));
  }

  @Test
  void legacyPinLoginCannotBypassParentProvisionedCredentials() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");

    SecurityException error = assertThrows(SecurityException.class,
        () -> auth.loginStudent("00000000-0000-0000-0000-000000000081", "1234"));

    assertTrue(error.getMessage().contains("parent-created username and password"));
  }

  @Test
  void legacyParentChildSessionIsRevokedInsteadOfBecomingAStudentSession() throws Exception {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    String token = "legacy-parent-child-session";
    Map<String,Object> legacySession = new java.util.HashMap<>();
    legacySession.put("user_id", 52L);
    legacySession.put("student_id", 81L);
    legacySession.put("staff_id", null);
    legacySession.put("role", "PARENT");
    legacySession.put("display_name", "Parent");
    legacySession.put("student_name", "Child");
    legacySession.put("staff_role", null);
    legacySession.put("staff_name", null);
    when(jdbc.queryForList(contains("where s.token_hash=?"), any(Object[].class)))
        .thenReturn(List.of(legacySession));

    assertEquals(null, auth.current(token));

    verify(jdbc).update(contains("update auth_session set revoked_at=now()"), eq(hash(token)));
  }

  @Test
  void learningSessionCookieIsRejectedByStaffWorkspaceWithoutSlidingItsTimeout() throws Exception {
    AuthService auth = new AuthService(jdbc, false, 168, false, 60, "");
    String token = "parent-session-cookie";
    Map<String,Object> parentRow = new java.util.HashMap<>();
    parentRow.put("user_id", 52L);
    parentRow.put("student_id", null);
    parentRow.put("staff_id", null);
    parentRow.put("role", "PARENT");
    parentRow.put("display_name", "Parent Account");
    parentRow.put("student_name", null);
    parentRow.put("staff_role", null);
    parentRow.put("staff_name", null);
    when(jdbc.queryForList(contains("where s.token_hash=?"), any(Object[].class)))
        .thenReturn(List.of(parentRow));

    assertNull(auth.currentForWorkspace(token, "STAFF"));

    verify(jdbc, never()).update(
        contains("refresh_expires_at=case when refresh_token_hash is not null"),
        eq(4), eq(hash(token)));
  }

  @Test
  void staffSessionIsAcceptedOnlyInTheStaffWorkspace() throws Exception {
    AuthService auth = new AuthService(jdbc, false, 168, false, 60, "");
    String token = "staff-session-cookie";
    Map<String,Object> staffRow = new java.util.HashMap<>();
    staffRow.put("user_id", null);
    staffRow.put("student_id", null);
    staffRow.put("staff_id", 41L);
    staffRow.put("workspace_key", "STAFF");
    staffRow.put("role", null);
    staffRow.put("display_name", null);
    staffRow.put("student_name", null);
    staffRow.put("staff_role", "ADMIN");
    staffRow.put("staff_name", "Administrator");
    when(jdbc.queryForList(contains("where s.token_hash=?"), any(Object[].class)))
        .thenReturn(List.of(staffRow));

    AuthContext staff = auth.currentForWorkspace(token, "STAFF");

    assertEquals(41L, staff.staffId());
    assertEquals("ADMIN", staff.role());
    assertNull(auth.currentForWorkspace(token, "LEARNING"));
  }

  @Test
  void refreshQueryScopesLegacyRefreshTokensToTheRequestedWorkspace() throws Exception {
    AuthService auth = new AuthService(jdbc, false, 168, false, 60, "");
    String refreshToken = "legacy-staff-refresh";
    when(jdbc.queryForList(contains("select s.id"), any(Object[].class)))
        .thenReturn(List.of());

    assertThrows(SecurityException.class, () -> auth.refreshSession(refreshToken, "LEARNING"));

    verify(jdbc).queryForList(contains("and s.staff_id is null"), eq(hash(refreshToken)));
    verify(jdbc, never()).update(contains("set token_hash=?,refresh_token_hash=?"),
        any(), any(), any(), any(), any());
  }

  private static String hash(String value) throws Exception {
    byte[] digest = MessageDigest.getInstance("SHA-256")
        .digest(value.getBytes(StandardCharsets.UTF_8));
    return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
  }
  @Test
  void existingParentWithoutPasswordCanStillChooseOtpLogin() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    when(jdbc.queryForObject(contains("select exists(select 1 from user_account"),
        eq(Boolean.class), eq("+917070107483"))).thenReturn(true);
    when(jdbc.queryForObject(contains("requested_at > now() -"), eq(Long.class), any(Object[].class))).thenReturn(0L);
    when(jdbc.queryForObject(contains("requested_at > now()-interval '1 hour'"), eq(Long.class), any(Object[].class))).thenReturn(0L);

    assertEquals("123456", auth.requestOtp("7070107483", "LOGIN"));
  }

  @Test
  void parentCanSignInWithPasswordWithoutOtp() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    String passwordHash = new BCryptPasswordEncoder(12).encode("ParentPass!2026");
    when(jdbc.queryForList(contains("select id,password_hash from user_account"), any(Object[].class))).thenReturn(List.of(Map.of("id", 52L, "password_hash", passwordHash)));
    when(jdbc.queryForMap("select role,display_name from user_account where id=? and active=true", 52L))
        .thenReturn(Map.of("role", "PARENT", "display_name", "Existing Parent"));

    AuthContext context = auth.loginParent("7070107483", "ParentPass!2026");

    assertEquals(52L, context.userId());
    assertEquals("PARENT", context.role());
    assertEquals("Existing Parent", context.displayName());
  }

  @Test
  void parentWithoutPasswordGetsRecoveryMessageRatherThanBeingLockedOut() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    when(jdbc.queryForList(contains("select id,password_hash from user_account"), any(Object[].class))).thenReturn(List.of(Map.of("id", 52L)));

    IllegalStateException error = assertThrows(IllegalStateException.class,
        () -> auth.loginParent("7070107483", "some-password"));

    assertTrue(error.getMessage().contains("Forgot password"));
  }

  @Test
  void studentPasswordLoginOpensOnlyTheMatchedChildAccount() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    String passwordHash = new BCryptPasswordEncoder(12).encode("StudentPass!2026");
    when(jdbc.queryForList(contains("from user_account u"), any(Object[].class)))
        .thenReturn(List.of(Map.of("student_id", 81L, "password_hash", passwordHash)));
    when(jdbc.queryForObject(contains("select count(*) from account_login_failure"), eq(Long.class), any(Object[].class))).thenReturn(0L);
    when(jdbc.queryForObject("select display_name from student where id=?", String.class, 81L))
        .thenReturn("Aarav");

    AuthContext context = auth.loginStudentByParent("7070107483", "Aarav07", "StudentPass!2026");

    verify(jdbc).queryForList(contains("u.mobile_e164=? and u.mobile_verified_at is not null"),
        eq("+917070107483"), eq("+917070107483"), eq(""), eq(""), eq("aarav07"));
    assertEquals(null, context.userId());
    assertEquals(81L, context.studentId());
    assertEquals("STUDENT", context.role());
    assertEquals("Aarav", context.displayName());
  }


  @Test
  void refreshRejectsMissingTokenAndRequiresAValidSession() {
    AuthService auth = new AuthService(jdbc, false, 168, false, 60, "");

    SecurityException error = assertThrows(SecurityException.class, () -> auth.refreshSession(""));

    assertTrue(error.getMessage().contains("Session expired"));
  }


  @Test
  void refreshRotatesBothCredentialsAndRestoresTheSameParentIdentity() {
    AuthService auth = new AuthService(jdbc, false, 168, false, 60, "");
    String oldRefresh = "existing-refresh-token";
    Map<String,Object> sessionRow = Map.of("id", 91L);
    Map<String,Object> parentRow = new java.util.HashMap<>();
    parentRow.put("user_id", 52L);
    parentRow.put("student_id", null);
    parentRow.put("staff_id", null);
    parentRow.put("role", "PARENT");
    parentRow.put("display_name", "Parent Account");
    parentRow.put("student_name", null);
    parentRow.put("staff_role", null);
    parentRow.put("staff_name", null);

    when(jdbc.queryForList(contains("select s.id"), any(Object[].class))).thenReturn(List.of(sessionRow));
    when(jdbc.update(contains("set token_hash=?,refresh_token_hash=?"), any(), any(), any(), any(), eq(91L))).thenReturn(1);
    when(jdbc.queryForList(contains("select s.user_id,s.student_id,s.staff_id"), any(Object[].class))).thenReturn(List.of(parentRow));

    AuthService.SessionTokens tokens = auth.refreshSession(oldRefresh);

    assertNotNull(tokens.accessToken());
    assertNotNull(tokens.refreshToken());
    assertFalse(oldRefresh.equals(tokens.refreshToken()));
    assertEquals(52L, tokens.context().userId());
    assertEquals("PARENT", tokens.context().role());
    verify(jdbc).update(contains("set token_hash=?,refresh_token_hash=?"), any(), any(), any(), any(), eq(91L));
    verify(jdbc, org.mockito.Mockito.atLeastOnce()).queryForList(
        contains("when s.client_type='ANDROID' and s.workspace_key in ('LEARNING','PARENT','STUDENT') then interval '30 days'"), anyString());
  }


  @Test
  void idleTimeoutIsScopedWhileRefreshCookieLifetimeStaysBounded() {
    AuthService legacyLongConfig = new AuthService(jdbc, false, 168, false, 60, "");
    AuthService shortConfig = new AuthService(jdbc, false, 1, false, 60, "");

    assertEquals(4, legacyLongConfig.getSessionHours());
    assertEquals(4, shortConfig.getSessionHours());
  }

  @Test
  void authenticatedActivitySlidesTheRefreshExpiry() throws Exception {
    AuthService auth = new AuthService(jdbc, false, 168, false, 60, "");
    String token = "active-access-token";
    Map<String,Object> parentRow = new java.util.HashMap<>();
    parentRow.put("user_id", 52L);
    parentRow.put("student_id", null);
    parentRow.put("staff_id", null);
    parentRow.put("role", "PARENT");
    parentRow.put("display_name", "Parent Account");
    parentRow.put("student_name", null);
    parentRow.put("staff_role", null);
    parentRow.put("staff_name", null);
    when(jdbc.queryForList(contains("where s.token_hash=?"), any(Object[].class)))
        .thenReturn(List.of(parentRow));

    AuthContext context = auth.current(token);

    assertNotNull(context);
    assertEquals("PARENT", context.role());
    verify(jdbc).update(
        contains("refresh_expires_at=case when refresh_token_hash is not null"),
        eq(4), eq(hash(token)));
  }

  @Test
  void passwordResetOtpUsesAValidPurposeAndStillEnforcesRateLimits() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    String mobile = "+917070107483";
    when(jdbc.queryForObject(contains("role in ('PARENT','LEARNER') and active=true"), eq(Boolean.class), any(Object[].class))).thenReturn(true);
    when(jdbc.queryForObject(contains("requested_at > now() -"), eq(Long.class), any(Object[].class))).thenReturn(0L);
    when(jdbc.queryForObject(contains("requested_at > now()-interval '1 hour'"), eq(Long.class), any(Object[].class))).thenReturn(0L);

    assertEquals("123456", auth.requestOtp("7070107483", "PASSWORD_RESET"));
    verify(jdbc).update(contains("insert into otp_challenge"), eq(mobile), eq("PASSWORD_RESET"), anyString(), org.mockito.ArgumentMatchers.isNull());
  }

  @Test
  void parentPasswordLoginStopsAfterFiveRecentFailuresBeforeLookingUpTheAccount() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    when(jdbc.queryForObject(contains("select count(*) from account_login_failure"), eq(Long.class), any(Object[].class))).thenReturn(5L);

    SecurityException error = assertThrows(SecurityException.class,
        () -> auth.loginParent("7070107483", "wrong-password"));

    assertTrue(error.getMessage().contains("15 minutes"));
  }


  @Test
  void previewLoginSelectsOnlyTheCanonicalPreviewIdentity() {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    String sql = "select id from student where public_id=? and environment=? and active=true";
    when(jdbc.queryForObject(sql, Long.class, LocalPreviewIdentity.PUBLIC_ID,
        LocalPreviewIdentity.ENVIRONMENT))
        .thenThrow(new org.springframework.dao.EmptyResultDataAccessException(1));

    assertThrows(org.springframework.dao.EmptyResultDataAccessException.class, auth::previewLogin);

    verify(jdbc).queryForObject(sql, Long.class, LocalPreviewIdentity.PUBLIC_ID,
        LocalPreviewIdentity.ENVIRONMENT);
    verify(jdbc, never()).queryForObject(
        contains("environment='LOCAL_PREVIEW' and active=true order by id limit 1"), eq(Long.class));
  }

  @Test
  void parentPersonalLearningAccessIsCheckedAgainstExactInstitutionAndParentOwner() {
    AuthService auth = new AuthService(jdbc, false, 168, true, 60, "");
    when(jdbc.queryForObject(contains("select exists("), eq(Boolean.class), any(Object[].class)))
        .thenReturn(true);

    assertTrue(auth.hasParentPersonalLearningAccess(501L, 31L));

    org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
    org.mockito.ArgumentCaptor<Object[]> parameters = org.mockito.ArgumentCaptor.forClass(Object[].class);
    verify(jdbc).queryForObject(sql.capture(), eq(Boolean.class), parameters.capture());
    assertTrue(sql.getValue().contains("ce.institution_id=? and ce.holder_user_id=?"));
    assertTrue(sql.getValue().contains("holder_profile.user_account_id=ce.holder_user_id"));
    assertTrue(sql.getValue().contains("st.user_account_id=?"));
    assertTrue(sql.getValue().contains("e.status in ('ACTIVE','PAUSED')"));
    assertTrue(sql.getValue().contains("assignment.status='ASSIGNED'"));
    assertTrue(sql.getValue().contains("tenant_scope.status='ACTIVE'"));
    assertTrue(sql.getValue().contains("p.status='ACTIVE' and p.code<>'GENERAL'"));
    assertTrue(sql.getValue().contains("from course_purchase purchase"));
    assertTrue(sql.getValue().contains("st.user_account_id=?"));
    assertIterableEquals(List.of(31L, 501L, 31L, 501L, 501L, 31L), List.of(parameters.getValue()));
  }

  @Test
  void parentPersonalLearningAccessFailsClosedWhenThereIsNoOwnCourseInInstitution() {
    AuthService auth = new AuthService(jdbc, false, 168, true, 60, "");
    when(jdbc.queryForObject(contains("select exists("), eq(Boolean.class), any(Object[].class)))
        .thenReturn(false);

    assertFalse(auth.hasParentPersonalLearningAccess(501L, 32L));
  }

  @Test
  void verifyOtpRetainsAttemptIncrementOnIncorrectOtpAndLocksRow() throws Exception {
    AuthService auth = new AuthService(jdbc, true, 168, false, 60, "");
    Map<String,Object> otpRow = Map.of(
        "id", 91L,
        "code_hash", hash("123456"),
        "attempts", 0,
        "expires_at", Timestamp.from(Instant.now().plusSeconds(120)),
        "purpose", "LOGIN");
    when(jdbc.queryForList(contains("from otp_challenge"), any(Object[].class)))
        .thenReturn(List.of(otpRow));

    assertThrows(IllegalArgumentException.class,
        () -> auth.verifyOtp("7070107483", "000000", "LOGIN", null));

    verify(jdbc).queryForList(contains("for update"), any(Object[].class));
    verify(jdbc).update("update otp_challenge set attempts=attempts+1 where id=?", 91L);

    var tx = AuthService.class.getMethod("verifyOtp", String.class, String.class, String.class,
        String.class, boolean.class, String.class, Long.class)
        .getAnnotation(org.springframework.transaction.annotation.Transactional.class);
    assertNotNull(tx);
    assertTrue(List.of(tx.noRollbackFor()).contains(IllegalArgumentException.class));
    assertTrue(List.of(tx.noRollbackFor()).contains(SecurityException.class));
  }

}
