package com.quantaedge.api.scoring;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Existing QuantaEdge assessment behavior, retained for every previously authored paper. */
@Component
public class LegacyFractionalScoringPolicy implements AssessmentScoringPolicy {
  public static final String CODE = "LEGACY_FRACTIONAL";

  @Override public String code() { return CODE; }
  @Override public int version() { return 1; }

  /** In legacy papers E may mean "None of the above"; it is an ordinary answer choice. */
  @Override public boolean isExplicitNotAttempted(Object response) { return false; }

  @Override
  public BigDecimal incorrectPenalty(
      Map<String, Object> questionSnapshot, BigDecimal maxMarks, BigDecimal configuredFraction) {
    Object configuredMarks = questionSnapshot.get("incorrect_marks");
    if (configuredMarks != null && !String.valueOf(configuredMarks).isBlank()) {
      final BigDecimal signedMarks;
      try {
        signedMarks = configuredMarks instanceof BigDecimal decimal
            ? decimal : new BigDecimal(String.valueOf(configuredMarks));
      } catch (RuntimeException ex) {
        throw new IllegalStateException("Stored per-question incorrect-mark policy is invalid.", ex);
      }
      if (signedMarks.signum() > 0 || signedMarks.abs().compareTo(new BigDecimal("1000")) > 0) {
        throw new IllegalStateException("Stored incorrect_marks must be between -1,000 and 0.");
      }
      return signedMarks.abs().setScale(2, RoundingMode.HALF_UP);
    }
    return maxMarks.multiply(configuredFraction).setScale(2, RoundingMode.HALF_UP);
  }

  @Override public BigDecimal unansweredPenalty(BigDecimal maxMarks) { return BigDecimal.ZERO; }

  @Override
  public BigDecimal finalScore(BigDecimal earnedMarks, BigDecimal penaltyMarks) {
    return earnedMarks.subtract(penaltyMarks).max(BigDecimal.ZERO);
  }
}
