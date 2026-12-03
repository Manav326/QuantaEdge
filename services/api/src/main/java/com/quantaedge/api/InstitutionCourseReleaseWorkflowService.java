package com.quantaedge.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Shared source-release state transitions. Both the legacy institution client and the
 * Education Admin workspace use these same server-authoritative checks and lifecycle events.
 * This service never approves or publishes a Marketplace offer.
 */
@Service
public class InstitutionCourseReleaseWorkflowService {
  private final JdbcTemplate jdbc;
  private final ObjectMapper objectMapper;

  public InstitutionCourseReleaseWorkflowService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
    this.jdbc = jdbc;
    this.objectMapper = objectMapper;
  }

  @Transactional
  public Map<String,Object> submitRelease(long programId, long institutionId,
      Long actorStaffId, Long actorAdminId) {
    List<Map<String,Object>> owned=jdbc.queryForList("""
        select p.id,p.code,p.display_name,p.status,p.course_type_code,
          identity.id as course_identity_id,identity.public_id as course_identity_public_id,
          identity.stable_course_key,
          coalesce((select delivery_mode from curriculum_program_delivery_mode where program_id=p.id),'LEARNING_CONTENT') as delivery_model
        from curriculum_program p
        join institution_course_identity identity
          on identity.id=p.course_identity_id
         and identity.status='ACTIVE'
         and identity.source_institution_id=?
         and identity.course_type_code=p.course_type_code
        where p.id=? and p.status='ACTIVE' and p.code<>'GENERAL'
          and exists(select 1 from institution_course_release r
            where r.program_id=p.id and r.source_institution_id=?
              and r.legacy_migration=false
              and r.release_state<>'LEGACY_MIGRATED'
              and r.obsolete_at is null)
        for update of p
        """,institutionId,programId,institutionId);
    if(owned.isEmpty()) throw new SecurityException("This active course is not owned by the current institution.");

    Map<String,Object> evidence=jdbc.queryForMap("""
        select count(distinct s.id) as subject_count,
          count(distinct case when l.id is not null then s.id end) as subjects_with_published_lessons,
          count(distinct ch.id) as published_chapters,count(distinct l.id) as published_lessons
        from curriculum_program_subject ps
        join curriculum_subject s on s.id=ps.subject_id and s.class_id=ps.class_id and s.active=true
          and (s.program_id=ps.program_id or s.program_id is null)
        left join curriculum_chapter ch on ch.subject_id=s.id and ch.active=true and ch.content_status='PUBLISHED'
        left join lesson l on l.chapter_id=ch.id and l.active=true and l.status='PUBLISHED'
        where ps.program_id=?
        """,programId);
    String courseType=String.valueOf(owned.getFirst().get("course_type_code"));
    String deliveryMode=String.valueOf(owned.getFirst().get("delivery_model"));
    boolean assessmentOnly="ASSESSMENT".equals(courseType)&&"ASSESSMENT_ONLY".equals(deliveryMode);
    boolean k12Learning="K12".equals(courseType)&&"LEARNING_CONTENT".equals(deliveryMode);
    if(!assessmentOnly&&!k12Learning) {
      throw conflict("This course type/delivery-mode combination is not supported for release submission. Correct the registered course type or delivery mode before submitting.");
    }
    Boolean typeReady=jdbc.queryForObject(
        "select course_marketplace_content_type_ready(?)",Boolean.class,programId);
    if(!Boolean.TRUE.equals(typeReady)) {
      throw conflict(assessmentOnly
          ? "Before submitting an assessment-only release, finish human question/answer review and publish every assessment and its complete test pack. The release graph freezes once HRMS quality review starts; complete test review first, then submit the release."
          : "Every mapped active K12 subject must have published, content-reviewed lesson content before release review.");
    }
    if(assessmentOnly) {
      evidence.put("courseTypeCode",courseType);
      evidence.put("deliveryMode",deliveryMode);
      evidence.put("assessmentOnlyReady",true);
    } else {
      // The shared database gate is the sole readiness authority. Keep the counts as audit
      // evidence only; do not reimplement a second, slightly different K12 gate here.
      evidence.put("courseTypeCode",courseType);
      evidence.put("deliveryMode",deliveryMode);
    }

    List<Map<String,Object>> latestRows=jdbc.queryForList("""
        select id,release_version,release_state from institution_course_release
        where source_institution_id=? and program_id=?
          and legacy_migration=false and release_state<>'LEGACY_MIGRATED'
          and obsolete_at is null
        order by release_version desc,id desc limit 1 for update
        """,institutionId,programId);
    if(latestRows.isEmpty()) throw new SecurityException("This course has no institution-owned release.");
    Map<String,Object> latest=latestRows.getFirst();
    String state=String.valueOf(latest.get("release_state"));
    if(Set.of("IN_QUALITY_REVIEW","QUALITY_APPROVED").contains(state))
      throw conflict("This course already has a release in the quality review/approval workflow.");
    String fingerprint=contentFingerprint(programId);
    evidence.put("capturedAt",Instant.now().toString());
    long releaseId;
    int version;
    if("DRAFT".equals(state)) {
      releaseId=((Number)latest.get("id")).longValue();
      version=((Number)latest.get("release_version")).intValue();
      jdbc.update("""
          update institution_course_release set release_state='IN_QUALITY_REVIEW',content_fingerprint=?,
            submitted_by_institution_admin_id=?,submitted_by_staff_id=?,submitted_at=now(),
            quality_reviewed_by_staff_id=null,quality_reviewed_at=null,quality_review_notes=null,
            origin_approved_by_admin_id=null,origin_approved_by_staff_id=null,origin_approved_at=null,shareable_at=null,
            origin_rejected_by_admin_id=null,origin_rejected_at=null,origin_rejection_reason=null,updated_at=now()
          where id=? and source_institution_id=? and release_state='DRAFT'
          """,fingerprint,actorAdminId,actorStaffId,releaseId,institutionId);
    } else {
      version=jdbc.queryForObject("""
          select coalesce(max(release_version),0)+1 from institution_course_release
          where source_institution_id=? and program_id=?
          """,Integer.class,institutionId,programId);
      releaseId=jdbc.queryForObject("""
          insert into institution_course_release(
            source_institution_id,program_id,release_version,release_state,content_fingerprint,
            submitted_by_institution_admin_id,submitted_by_staff_id,submitted_at,
            legacy_migration,created_at,updated_at
          ) values(?,?,?,'IN_QUALITY_REVIEW',?,?,?,now(),false,now(),now()) returning id
          """,Long.class,institutionId,programId,version,fingerprint,actorAdminId,actorStaffId);
      jdbc.update("""
          insert into institution_course_assignment(
            institution_id,course_release_id,status,assignment_source,assigned_at,created_at,updated_at
          ) values(?,?,'ASSIGNED','ORIGIN',now(),now(),now())
          on conflict(institution_id,course_release_id) do update set status='ASSIGNED',
            assignment_source='ORIGIN',assigned_at=now(),revoked_by_staff_id=null,revoked_at=null,updated_at=now()
          """,institutionId,releaseId);
    }
    Long assignmentId=jdbc.queryForObject("""
        select id from institution_course_assignment
        where institution_id=? and course_release_id=? and status='ASSIGNED'
        """,Long.class,institutionId,releaseId);
    recordEvent(institutionId,releaseId,assignmentId,"RELEASE_SUBMITTED",actorStaffId,actorAdminId,evidence);
    return Map.of("submitted",true,"releaseId",releaseId,"programId",programId,
        "releaseVersion",version,"status","IN_QUALITY_REVIEW","qualityEvidence",evidence);
  }

  @Transactional
  public Map<String,Object> approveRelease(long releaseId, long institutionId,
      Long actorStaffId, Long actorAdminId) {
    Map<String,Object> release=loadOriginRelease(releaseId,institutionId);
    if(!"QUALITY_APPROVED".equals(String.valueOf(release.get("release_state"))))
      throw conflict("Platform content-quality review must pass before origin-institution approval.");
    long courseId=((Number)release.get("program_id")).longValue();
    if(!Boolean.TRUE.equals(jdbc.queryForObject(
        "select course_release_fingerprint_current(?,?,?)",Boolean.class,
        courseId,String.valueOf(release.get("content_fingerprint")).trim(),release.get("updated_at"))))
      throw conflict("Course content changed after review. Submit a fresh release.");
    if(!Boolean.TRUE.equals(jdbc.queryForObject(
        "select course_marketplace_content_type_ready(?)",Boolean.class,courseId)))
      throw conflict("The registered course type or delivery mode is no longer active/supported for Marketplace. Correct the course version through the supported lifecycle before origin approval.");
    int changed=jdbc.update("""
        update institution_course_release set release_state='SHAREABLE',
          origin_approved_by_admin_id=?,origin_approved_by_staff_id=?,
          origin_approved_at=now(),shareable_at=now(),updated_at=now()
        where id=? and source_institution_id=? and release_state='QUALITY_APPROVED'
        """,actorAdminId,actorStaffId,releaseId,institutionId);
    if(changed!=1) throw conflict("The release changed during approval.");
    recordEvent(institutionId,releaseId,null,"RELEASE_ORIGIN_APPROVED",actorStaffId,actorAdminId,
        Map.of("programId",courseId,"actorWorkspace",actorStaffId==null?"INSTITUTION":"EDUCATION_ADMIN"));
    return Map.of("approved",true,"releaseId",releaseId,"programId",courseId,"status","SHAREABLE");
  }

  public List<Map<String,Object>> listSourceReleases(long institutionId) {
    return jdbc.queryForList("""
        with source_releases as (
          select r.id as release_id,r.program_id as course_id,p.public_id,
            r.source_institution_id,p.course_identity_id,
            identity.public_id as course_identity_public_id,
            coalesce(identity.stable_course_key,p.code) as course_code,
            p.display_name,p.curriculum_version,p.content_version_no,
            r.release_version,r.release_state,r.content_fingerprint,
            r.legacy_migration,r.submitted_at,r.quality_reviewed_at,r.quality_review_notes,
            r.origin_approved_at,r.shareable_at,r.origin_rejection_reason,
            row_number() over (
              partition by coalesce(p.course_identity_id,-p.id)
              order by p.content_version_no desc,r.release_version desc,r.id desc
            ) as identity_rank
          from institution_course_release r
          join curriculum_program p on p.id=r.program_id and p.status='ACTIVE' and p.code<>'GENERAL'
          join institution_course_identity identity
            on identity.id=p.course_identity_id
           and identity.status='ACTIVE'
           and identity.source_institution_id=r.source_institution_id
           and identity.course_type_code=p.course_type_code
          where r.source_institution_id=?
            and r.legacy_migration=false
            and r.release_state<>'LEGACY_MIGRATED'
            and r.obsolete_at is null
        )
        select current_release.release_id,current_release.course_id,current_release.public_id,
          current_release.course_identity_public_id,current_release.course_code,current_release.display_name,
          current_release.curriculum_version,current_release.content_version_no,current_release.release_version,
          current_release.release_state,current_release.content_fingerprint,current_release.legacy_migration,
          current_release.submitted_at,current_release.quality_reviewed_at,current_release.quality_review_notes,
          current_release.origin_approved_at,current_release.shareable_at,current_release.origin_rejection_reason,
          previous_review.previous_quality_review_release_id,
          previous_review.previous_quality_review_release_version,
          previous_review.previous_quality_review_content_version_no,
          previous_review.previous_quality_reviewed_at,
          previous_review.previous_quality_review_notes
        from source_releases current_release
        left join lateral (
          select rejected.id as previous_quality_review_release_id,
            rejected.release_version as previous_quality_review_release_version,
            rejected_program.content_version_no as previous_quality_review_content_version_no,
            rejected.quality_reviewed_at as previous_quality_reviewed_at,
            rejected.quality_review_notes as previous_quality_review_notes
          from institution_course_release rejected
          join curriculum_program rejected_program
            on rejected_program.id=rejected.program_id
           and rejected_program.status='ACTIVE' and rejected_program.code<>'GENERAL'
          where rejected.source_institution_id=current_release.source_institution_id
            and rejected_program.course_identity_id=current_release.course_identity_id
            and rejected.release_state='REJECTED'
            and rejected.quality_reviewed_at is not null
            and rejected.quality_review_notes is not null
            and rejected.legacy_migration=false
            and rejected.obsolete_at is null
            and rejected.id<>current_release.release_id
            and exists (
              select 1 from institution_course_lifecycle_event quality_event
              where quality_event.course_release_id=rejected.id
                and quality_event.event_type='RELEASE_QUALITY_REJECTED'
            )
          order by rejected_program.content_version_no desc,rejected.release_version desc,rejected.id desc
          limit 1
        ) previous_review on true
        where current_release.identity_rank=1
        order by current_release.display_name,current_release.course_code
        """,institutionId);
  }

  private Map<String,Object> loadOriginRelease(long releaseId,long institutionId) {
    List<Map<String,Object>> rows=jdbc.queryForList("""
        select id,program_id,source_institution_id,release_version,release_state,content_fingerprint,updated_at
        from institution_course_release
        where id=? and source_institution_id=?
           and legacy_migration=false and release_state<>'LEGACY_MIGRATED'
           and obsolete_at is null
         for update
        """,releaseId,institutionId);
    if(rows.isEmpty()) throw new SecurityException("This course release is not owned by the current institution.");
    return rows.getFirst();
  }

  private String contentFingerprint(long programId) {
    String value=jdbc.queryForObject("select course_content_fingerprint(?)",String.class,programId);
    return value==null?"d41d8cd98f00b204e9800998ecf8427e":value.trim();
  }

  private void recordEvent(long institutionId,Long releaseId,Long assignmentId,String type,
      Long actorStaffId,Long actorAdminId,Map<String,Object> details) {
    String json;
    try { json=objectMapper.writeValueAsString(details); }
    catch(JsonProcessingException ex) { throw new IllegalArgumentException("Lifecycle event details could not be serialized.",ex); }
    jdbc.update("""
        insert into institution_course_lifecycle_event(
          institution_id,course_release_id,assignment_id,offer_id,event_type,
          actor_platform_staff_id,actor_institution_admin_id,details
        ) values(?,?,?,?,?,?,?,?::jsonb)
        """,institutionId,releaseId,assignmentId,null,type,actorStaffId,actorAdminId,json);
  }

  private static long number(Object raw) {
    if(raw instanceof Number number) return number.longValue();
    try { return Long.parseLong(String.valueOf(raw)); }
    catch(RuntimeException ex) { throw new IllegalArgumentException("A numeric value was expected."); }
  }

  private static ResponseStatusException conflict(String message) {
    return new ResponseStatusException(HttpStatus.CONFLICT,message);
  }
}
