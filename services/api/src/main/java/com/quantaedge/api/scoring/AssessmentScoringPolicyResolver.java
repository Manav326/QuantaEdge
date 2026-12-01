package com.quantaedge.api.scoring;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Resolves a named immutable scoring strategy while keeping callers independent of concrete policies. */
@Component
public class AssessmentScoringPolicyResolver {
  private final Map<String, AssessmentScoringPolicy> policies;

  public AssessmentScoringPolicyResolver(List<AssessmentScoringPolicy> policies) {
    Map<String, AssessmentScoringPolicy> indexed = new LinkedHashMap<>();
    for (AssessmentScoringPolicy policy : policies) {
      String code = normalize(policy.code());
      if (indexed.putIfAbsent(code, policy) != null) {
        throw new IllegalStateException("Duplicate assessment scoring policy registered: " + code);
      }
    }
    this.policies = Map.copyOf(indexed);
  }

  public AssessmentScoringPolicy resolve(String code) {
    String selected = code == null || code.isBlank()
        ? LegacyFractionalScoringPolicy.CODE : normalize(code);
    AssessmentScoringPolicy policy = policies.get(selected);
    if (policy == null) throw new IllegalArgumentException("Unsupported assessment scoring policy: " + selected);
    return policy;
  }

  public String normalize(String code) {
    return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
  }
}
