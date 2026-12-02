package com.quantaedge.api.scoring;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * BPSC TRE-4 (Advt. 15/2026) marking profile.
 *
 * A-D are answer choices, E is an explicit skip worth zero, and a fully blank response
 * receives the one-third deduction. The language section is qualifying-only; the two merit
 * sections are scored separately. This strategy never changes the meaning of E in old papers.
 */
@Component
public class BpscTre2026ScoringPolicy implements AssessmentScoringPolicy {
  public static final String CODE = "BPSC_TRE_4_2026";
  public static final BigDecimal ONE_THIRD = BigDecimal.ONE.divide(BigDecimal.valueOf(3), MathContext.DECIMAL128);
  public static final BigDecimal LANGUAGE_MINIMUM_PERCENT = new BigDecimal("30");
  public static final int EXAM_QUESTION_COUNT = 150;
  public static final int EXAM_DURATION_MINUTES = 150;
  public static final BigDecimal MERIT_MAXIMUM_MARKS = new BigDecimal("120");

  @Override public String code() { return CODE; }
  @Override public int version() { return 1; }

  @Override
  public boolean isExplicitNotAttempted(Object response) {
    if (response instanceof String value) return "E".equals(value.trim().toUpperCase(Locale.ROOT));
    if (response instanceof Map<?, ?> values) {
      Object key = values.containsKey("option_key") ? values.get("option_key")
          : values.containsKey("key") ? values.get("key") : values.get("answer");
      return key != null && "E".equals(String.valueOf(key).trim().toUpperCase(Locale.ROOT));
    }
    return false;
  }

  @Override
  public BigDecimal incorrectPenalty(
      Map<String, Object> questionSnapshot, BigDecimal maxMarks, BigDecimal configuredFraction) {
    return maxMarks.multiply(ONE_THIRD, MathContext.DECIMAL128);
  }

  @Override
  public BigDecimal unansweredPenalty(BigDecimal maxMarks) {
    return maxMarks.multiply(ONE_THIRD, MathContext.DECIMAL128);
  }

  @Override
  public BigDecimal finalScore(BigDecimal earnedMarks, BigDecimal penaltyMarks) {
    // Do not floor a notification-scored paper at zero. Keep precision until the result is rendered.
    return earnedMarks.subtract(penaltyMarks).setScale(12, RoundingMode.HALF_UP);
  }

  public BigDecimal minimumLanguageScore(BigDecimal languageMaximum) {
    return languageMaximum.multiply(LANGUAGE_MINIMUM_PERCENT)
        .divide(new BigDecimal("100"), 0, RoundingMode.CEILING);
  }

  /**
   * Calculate BPSC result fields using this exact strategy version. Do not resolve a newer
   * implementation here: old attempts must retain the qualification rule they started with.
   */
  @Override
  public void populateResultMetadata(
      Map<String, Object> attempt,
      List<Map<String, Object>> scoredSections,
      List<Map<String, Object>> qualifyingSections) {
    BigDecimal languageScore = BigDecimal.ZERO;
    BigDecimal languageMaximum = BigDecimal.ZERO;
    for (Map<String, Object> section : qualifyingSections) {
      languageScore = languageScore.add(new BigDecimal(
          String.valueOf(section.getOrDefault("net_score", BigDecimal.ZERO))));
      languageMaximum = languageMaximum.add(new BigDecimal(
          String.valueOf(section.getOrDefault("max_score", BigDecimal.ZERO))));
    }
    BigDecimal meritMaximum = BigDecimal.ZERO;
    for (Map<String, Object> section : scoredSections) {
      meritMaximum = meritMaximum.add(new BigDecimal(
          String.valueOf(section.getOrDefault("max_score", BigDecimal.ZERO))));
    }
    BigDecimal minimumLanguage = minimumLanguageScore(languageMaximum);
    attempt.put("language_qualifying_score", languageScore);
    attempt.put("language_qualifying_max_score", languageMaximum);
    attempt.put("language_minimum_score", minimumLanguage);
    attempt.put("language_minimum_percent", LANGUAGE_MINIMUM_PERCENT);
    attempt.put("language_qualifies",
        languageMaximum.signum() > 0 && languageScore.compareTo(minimumLanguage) >= 0);
    attempt.put("merit_score", attempt.get("final_score"));
    attempt.put("merit_max_score", meritMaximum);
    attempt.put("category_minimums", categoryMinimums());
    attempt.put("category_minimums_basis_note",
        "Category minimum percentages are applied to the 120-mark merit score (General Studies + Computer Science); the 30-mark Language part is a separate qualifying requirement. Candidate category and domicile are not inferred.");
    attempt.put("result_policy_note",
        "Language must reach 30% separately; only General Studies and Computer Science contribute to merit score.");
  }

  /**
   * The advertisement makes Part I qualifying-only and the Parts II + III merit maximum 120.
   * Category percentages therefore apply to the merit-bearing 120 marks, not to the 150 marks
   * that include the qualifying Language part. A candidate category is never inferred here.
   */
  public List<Map<String, Object>> categoryMinimums() {
    List<Map<String, Object>> result = new ArrayList<>();
    addCategory(result, "GENERAL", "General / unreserved", new BigDecimal("40"));
    addCategory(result, "BC", "Backward Class", new BigDecimal("36.5"));
    addCategory(result, "EBC", "Extremely Backward Class", new BigDecimal("34"));
    addCategory(result, "SC_ST_WOMEN_DIVYANG", "SC / ST / Women / Divyang", new BigDecimal("32"));
    return result;
  }

  private void addCategory(List<Map<String, Object>> result, String code, String label,
                           BigDecimal percent) {
    Map<String, Object> row = new LinkedHashMap<>();
    BigDecimal marks = MERIT_MAXIMUM_MARKS.multiply(percent)
        .divide(new BigDecimal("100"));
    row.put("category_code", code);
    row.put("label", label);
    row.put("minimum_percent", percent);
    row.put("minimum_marks", marks.setScale(2, RoundingMode.HALF_UP));
    row.put("denominator_marks", MERIT_MAXIMUM_MARKS);
    if ("SC_ST_WOMEN_DIVYANG".equals(code)) {
      row.put("domicile_note",
          "The 32% women/Divyang reservation-linked concession applies only to Bihar-domiciled candidates; verify the candidate's applicable category and domicile before treating this as their personal threshold.");
    }
    result.add(row);
  }

  @Override
  public void validateAssessment(List<Map<String, Object>> questions, int durationMinutes) {
    if (durationMinutes != EXAM_DURATION_MINUTES) {
      throw new IllegalArgumentException("BPSC TRE-4 mock duration must be exactly 150 minutes.");
    }
    if (questions == null || questions.size() != EXAM_QUESTION_COUNT) {
      throw new IllegalArgumentException("BPSC TRE-4 mocks must contain exactly 150 questions.");
    }
    Map<String, Integer> sectionCounts = new LinkedHashMap<>();
    for (int index = 0; index < questions.size(); index++) {
      Map<String, Object> question = questions.get(index);
      String type = String.valueOf(question.getOrDefault("question_type", "")).trim().toUpperCase(Locale.ROOT);
      if (!"MCQ".equals(type)) {
        throw new IllegalArgumentException("BPSC TRE-4 mock question " + (index + 1) + " must be an MCQ.");
      }
      String section = String.valueOf(question.getOrDefault("section_code", "")).trim().toUpperCase(Locale.ROOT);
      if (!List.of("LANGUAGE_QUALIFYING", "GENERAL_STUDIES", "COMPUTER_SCIENCE").contains(section)) {
        throw new IllegalArgumentException("BPSC TRE-4 mock question " + (index + 1) + " has an unsupported section.");
      }
      String expectedSection = index < 30 ? "LANGUAGE_QUALIFYING"
          : index < 70 ? "GENERAL_STUDIES" : "COMPUTER_SCIENCE";
      if (!expectedSection.equals(section)) {
        throw new IllegalArgumentException("BPSC TRE-4 question " + (index + 1)
            + " must belong to " + expectedSection + " in notification order.");
      }
      sectionCounts.merge(section, 1, Integer::sum);
      String resultPolicy = String.valueOf(question.getOrDefault("section_result_policy", "")).trim().toUpperCase(Locale.ROOT);
      String expectedPolicy = "LANGUAGE_QUALIFYING".equals(section) ? "QUALIFYING_ONLY" : "SCORED";
      if (!expectedPolicy.equals(resultPolicy)) {
        throw new IllegalArgumentException("BPSC TRE-4 section " + section + " must use " + expectedPolicy + ".");
      }
      Object rawOptions = question.get("options");
      if (!(rawOptions instanceof List<?> options) || options.size() != 4) {
        throw new IllegalArgumentException("BPSC TRE-4 mock question " + (index + 1) + " must have exactly options A-D; E is reserved for Not Attempted.");
      }
      java.util.Set<String> keys = new java.util.HashSet<>();
      for (Object raw : options) {
        if (!(raw instanceof Map<?, ?> option)) continue;
        Object rawKey = option.containsKey("option_key") ? option.get("option_key") : option.get("key");
        if (rawKey != null) keys.add(String.valueOf(rawKey).trim().toUpperCase(Locale.ROOT));
      }
      if (!keys.equals(java.util.Set.of("A", "B", "C", "D"))) {
        throw new IllegalArgumentException("BPSC TRE-4 mock question " + (index + 1) + " must contain choices A, B, C and D only.");
      }
      Object marks = question.get("marks");
      if (marks == null) {
        throw new IllegalArgumentException("BPSC TRE-4 mock questions must explicitly carry one mark each.");
      }
      final BigDecimal parsedMarks;
      try {
        String marksText = String.valueOf(marks).trim();
        if (marksText.isEmpty()) throw new NumberFormatException("marks is blank");
        parsedMarks = new BigDecimal(marksText);
      } catch (NumberFormatException ex) {
        throw new IllegalArgumentException(
            "BPSC TRE-4 mock question " + (index + 1) + " must have a valid numeric one-mark value.", ex);
      }
      if (parsedMarks.compareTo(BigDecimal.ONE) != 0) {
        throw new IllegalArgumentException("BPSC TRE-4 mock questions must carry one mark each.");
      }
    }
    if (sectionCounts.getOrDefault("LANGUAGE_QUALIFYING", 0) != 30
        || sectionCounts.getOrDefault("GENERAL_STUDIES", 0) != 40
        || sectionCounts.getOrDefault("COMPUTER_SCIENCE", 0) != 80) {
      throw new IllegalArgumentException("BPSC TRE-4 Class 11-12 Computer Science mocks require 30 Language, 40 General Studies and 80 Computer Science questions.");
    }
  }
}
