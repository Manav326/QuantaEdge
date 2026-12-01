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
    List<Map<String, Object>> invalid = List.of(Map.of(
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
        () -> bpsc.validateAssessment(invalid, 150));
    assertTrue(error.getMessage().contains("150 questions"));
  }

  @Test
  void bpscMeritThresholdsAreCalculatedFromTheScoredSectionMaximum() {
    List<Map<String, Object>> thresholds = bpsc.categoryMinimums(new BigDecimal("120"));
    assertEquals(new BigDecimal("48.00"), thresholds.get(0).get("minimum_marks"));
    assertEquals(new BigDecimal("43.80"), thresholds.get(1).get("minimum_marks"));
    assertEquals(new BigDecimal("40.80"), thresholds.get(2).get("minimum_marks"));
    assertEquals(new BigDecimal("38.40"), thresholds.get(3).get("minimum_marks"));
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
