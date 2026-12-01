package com.quantaedge.api.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AssessmentScoringPolicyTest {
  private final LegacyFractionalScoringPolicy legacy = new LegacyFractionalScoringPolicy();
  private final BpscTre2026ScoringPolicy bpsc = new BpscTre2026ScoringPolicy();

  @Test
  void legacyPolicyKeepsOptionEAsAnOrdinaryAnswerAndDoesNotPenalizeBlank() {
    assertFalse(legacy.isExplicitNotAttempted("E"));
    assertEquals(new BigDecimal("0.00"),
        legacy.incorrectPenalty(Map.of(), BigDecimal.ONE, BigDecimal.ZERO));
    assertEquals(BigDecimal.ZERO, legacy.unansweredPenalty(BigDecimal.ONE));
    assertEquals(new BigDecimal("0.00"),
        legacy.finalScore(BigDecimal.ZERO, new BigDecimal("1.00")));
  }

  @Test
  void bpscCorrectWrongExplicitEAndBlankHaveDistinctRules() {
    assertFalse(bpsc.isExplicitNotAttempted("A"));
    assertTrue(bpsc.isExplicitNotAttempted("e"));
    assertTrue(bpsc.isExplicitNotAttempted(Map.of("option_key", "E")));
    assertEquals(BpscTre2026ScoringPolicy.ONE_THIRD,
        bpsc.incorrectPenalty(Map.of(), BigDecimal.ONE, BigDecimal.ZERO));
    assertEquals(BpscTre2026ScoringPolicy.ONE_THIRD, bpsc.unansweredPenalty(BigDecimal.ONE));
    assertEquals(BigDecimal.ZERO, bpsc.finalScore(BigDecimal.ZERO, BigDecimal.ZERO));
  }

  @Test
  void bpscKeepsSubCentPrecisionUntilTheAggregateIsRounded() {
    BigDecimal threeWrong = bpsc.incorrectPenalty(Map.of(), BigDecimal.ONE, BigDecimal.ZERO)
        .multiply(new BigDecimal("3"));
    assertEquals(new BigDecimal("1.00"), threeWrong.setScale(2, java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("-1.000000000000"),
        bpsc.finalScore(BigDecimal.ZERO, threeWrong));
  }

  @Test
  void languageQualifiesAtNineOutOfThirtyAndNotAtEight() {
    assertEquals(new BigDecimal("9"), bpsc.minimumLanguageScore(new BigDecimal("30")));
    assertTrue(new BigDecimal("9").compareTo(bpsc.minimumLanguageScore(new BigDecimal("30"))) >= 0);
    assertFalse(new BigDecimal("8").compareTo(bpsc.minimumLanguageScore(new BigDecimal("30"))) >= 0);
  }

  @Test
  void bpscMockRequiresNotificationStructureAndReservesE() {
    List<Map<String, Object>> paper = new java.util.ArrayList<>();
    for (int number = 1; number <= 150; number++) {
      String section = number <= 30 ? "LANGUAGE_QUALIFYING"
          : number <= 70 ? "GENERAL_STUDIES" : "COMPUTER_SCIENCE";
      String policy = number <= 30 ? "QUALIFYING_ONLY" : "SCORED";
      paper.add(Map.of(
          "question_type", "MCQ",
          "section_code", section,
          "section_result_policy", policy,
          "options", List.of(
              Map.of("key", "A"), Map.of("key", "B"),
              Map.of("key", "C"), Map.of("key", "D")),
          "marks", 1
      ));
    }

    assertEquals(150, paper.size());
    bpsc.validateAssessment(paper, 150);

    List<Map<String, Object>> withReservedE = new java.util.ArrayList<>(paper);
    withReservedE.set(149, Map.of(
        "question_type", "MCQ",
        "section_code", "COMPUTER_SCIENCE",
        "section_result_policy", "SCORED",
        "options", List.of(
            Map.of("key", "A"), Map.of("key", "B"), Map.of("key", "C"),
            Map.of("key", "D"), Map.of("key", "E")
        ),
        "marks", 1
    ));
    IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(withReservedE, 150));
    assertTrue(error.getMessage().contains("exactly options A-D"));
  }

  @Test
  void bpscRejectsWrongDurationAndUnbalancedSectionCounts() {
    List<Map<String, Object>> paper = new java.util.ArrayList<>();
    for (int number = 1; number <= 150; number++) {
      String section = number <= 30 ? "LANGUAGE_QUALIFYING"
          : number <= 70 ? "GENERAL_STUDIES" : "COMPUTER_SCIENCE";
      paper.add(Map.of(
          "question_type", "MCQ",
          "section_code", section,
          "section_result_policy", number <= 30 ? "QUALIFYING_ONLY" : "SCORED",
          "options", List.of(Map.of("key", "A"), Map.of("key", "B"), Map.of("key", "C"), Map.of("key", "D")),
          "marks", 1
      ));
    }
    assertThrows(IllegalArgumentException.class, () -> bpsc.validateAssessment(paper, 120));
    paper.set(0, Map.of(
        "question_type", "MCQ",
        "section_code", "GENERAL_STUDIES",
        "section_result_policy", "SCORED",
        "options", List.of(Map.of("key", "A"), Map.of("key", "B"), Map.of("key", "C"), Map.of("key", "D")),
        "marks", 1
    ));
    assertThrows(IllegalArgumentException.class, () -> bpsc.validateAssessment(paper, 150));
  }

  @Test
  void bpscCategoryMinimumPercentagesAreShownWithoutAssumingAMarkDenominator() {
    List<Map<String, Object>> thresholds = bpsc.categoryMinimums();
    assertEquals(new BigDecimal("40"), thresholds.get(0).get("minimum_percent"));
    assertEquals(new BigDecimal("36.5"), thresholds.get(1).get("minimum_percent"));
    assertEquals(new BigDecimal("34"), thresholds.get(2).get("minimum_percent"));
    assertEquals(new BigDecimal("32"), thresholds.get(3).get("minimum_percent"));
    assertFalse(thresholds.get(0).containsKey("minimum_marks"));
  }

  @Test
  void resolverKeepsLegacyAsTheDefaultAndRejectsUnknownProfiles() {
    AssessmentScoringPolicyResolver resolver =
        new AssessmentScoringPolicyResolver(List.of(legacy, bpsc));
    assertEquals(LegacyFractionalScoringPolicy.CODE, resolver.resolve(null).code());
    assertEquals(BpscTre2026ScoringPolicy.CODE, resolver.resolve("bpsc_tre_4_2026").code());
    assertThrows(IllegalArgumentException.class, () -> resolver.resolve("UNKNOWN"));
  }
}
