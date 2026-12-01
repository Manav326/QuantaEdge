package com.quantaedge.api.scoring;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Resolves a named immutable scoring strategy while keeping callers independent of concrete policies. */
@Component
public class AssessmentScoringPolicyResolver {
  private final Map<String,Map<Integer,AssessmentScoringPolicy>> policies;

  public AssessmentScoringPolicyResolver(List<AssessmentScoringPolicy> policies) {
    Map<String,Map<Integer,AssessmentScoringPolicy>> indexed = new LinkedHashMap<>();
    for (AssessmentScoringPolicy policy : policies) {
      String code = normalize(policy.code());
      int version = policy.version();
      if (version < 1) throw new IllegalStateException("Assessment scoring policy versions must be positive: " + code);
      Map<Integer,AssessmentScoringPolicy> versions=indexed.computeIfAbsent(code,key->new LinkedHashMap<>());
      if (versions.putIfAbsent(version,policy) != null) {
        throw new IllegalStateException("Duplicate assessment scoring policy registered: " + code + " v" + version);
      }
    }
    Map<String,Map<Integer,AssessmentScoringPolicy>> immutable = new LinkedHashMap<>();
    indexed.forEach((code,versions)->immutable.put(code,Map.copyOf(versions)));
    this.policies = Map.copyOf(immutable);
  }

  /** Resolves the newest registered version for newly-created assessments. */
  public AssessmentScoringPolicy resolve(String code) {
    String selected = code == null || code.isBlank()
        ? LegacyFractionalScoringPolicy.CODE : normalize(code);
    Map<Integer,AssessmentScoringPolicy> versions=policies.get(selected);
    if (versions == null || versions.isEmpty()) {
      throw new IllegalArgumentException("Unsupported assessment scoring policy: " + selected);
    }
    return versions.entrySet().stream()
        .max(Map.Entry.comparingByKey()).orElseThrow().getValue();
  }

  /**
   * Resolves the exact policy version frozen into an assessment/attempt snapshot.
   * Older implementations can remain registered alongside newer versions.
   */
  public AssessmentScoringPolicy resolve(String code,int version) {
    String selected=code == null || code.isBlank()
        ? LegacyFractionalScoringPolicy.CODE : normalize(code);
    AssessmentScoringPolicy policy=policies.getOrDefault(selected,Map.of()).get(version);
    if(policy==null) {
      throw new IllegalArgumentException("Unsupported assessment scoring policy version: "
          + selected + " v" + version);
    }
    return policy;
  }

  public String normalize(String code) {
    return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
  }
}
