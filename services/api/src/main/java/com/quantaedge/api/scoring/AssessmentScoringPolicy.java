package com.quantaedge.api.scoring;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Strategy contract for exam-specific marking rules.
 *
 * Implementations own response semantics and mark arithmetic. The attempt service remains
 * independent of any particular examination or notification.
 */
public interface AssessmentScoringPolicy {
  String code();
  int version();

  /** Whether a response is the policy's explicit "not attempted" selection. */
  boolean isExplicitNotAttempted(Object response);

  /** Penalty for a submitted but incorrect response. Returned at calculation precision. */
  BigDecimal incorrectPenalty(
      Map<String, Object> questionSnapshot,
      BigDecimal maxMarks,
      BigDecimal configuredFraction);

  /** Penalty for leaving the response completely blank. */
  BigDecimal unansweredPenalty(BigDecimal maxMarks);

  /** Legacy exams retain the platform's historical zero floor; notification profiles may differ. */
  BigDecimal finalScore(BigDecimal earnedMarks, BigDecimal penaltyMarks);

  /**
   * Adds policy-specific result metadata using this exact strategy version. Historical attempts
   * must not resolve the newest policy while their released result is being rendered.
   */
  default void populateResultMetadata(
      Map<String, Object> attempt,
      List<Map<String, Object>> scoredSections,
      List<Map<String, Object>> qualifyingSections) {
    // No additional result metadata for the compatibility policy.
  }

  /** Exam-specific structural validation for newly authored/imported assessments. */
  default void validateAssessment(List<Map<String, Object>> questions, int durationMinutes) {
    // No additional structural constraints for the compatibility policy.
  }
}
