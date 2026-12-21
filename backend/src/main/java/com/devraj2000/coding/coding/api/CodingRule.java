package com.devraj2000.coding.coding.api;

/** Deterministic rule contract. Rules must be versioned and source-backed. */
public interface CodingRule {
    String ruleId();
    RuleResult evaluate(CodingContext context);

    record RuleResult(boolean passed, String severity, String message) {}
    record CodingContext(String encounterType, String codeSystem,
        String release, String serviceDate) {}
}
