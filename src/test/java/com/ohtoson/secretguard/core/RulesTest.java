package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RulesTest {

    @Test
    void shipsFortyEightBuiltInPatternsWithUniqueIds() {
        assertTrue(Rules.RULE_COUNT >= 30);
        assertEquals(48, Rules.RULE_COUNT, "VS Code SecretGuard ships 48 rules");
        Set<String> ids = new HashSet<>();
        for (Types.SecretRule rule : Rules.SECRET_RULES) ids.add(rule.id);
        assertEquals(Rules.SECRET_RULES.size(), ids.size(), "rule ids must be unique");
    }

    @Test
    void everyRuleHasNameDescriptionCategorySeverityAndCompilableRegex() {
        for (Types.SecretRule rule : Rules.SECRET_RULES) {
            assertTrue(rule.id.matches("^[a-z0-9-]+$"), "bad id: " + rule.id);
            assertTrue(rule.name.length() > 2, "short name: " + rule.id);
            assertTrue(rule.description.endsWith("."), "description must end with a period: " + rule.id);
            assertTrue(List.of("error", "warning").contains(rule.severity), "severity: " + rule.id);
            assertTrue(List.of("high", "medium").contains(rule.confidence), "confidence: " + rule.id);
            assertTrue(rule.category.length() > 1, "category: " + rule.id);
            assertNotNull(rule.pattern, "pattern: " + rule.id);
            assertSame(rule, Rules.ruleById(rule.id));
        }
    }

    @Test
    void hasProcessEnvNameHintsForEveryBuiltInRulePlusEntropy() {
        for (Types.SecretRule rule : Rules.SECRET_RULES) {
            assertNotNull(Rules.RULE_ENV_HINTS.get(rule.id), "missing env hint for " + rule.id);
        }
        assertNotNull(Rules.RULE_ENV_HINTS.get("high-entropy-string"));
        assertEquals(49, Rules.RULE_ENV_HINTS.size());
    }

    @Test
    void hasPositiveSampleForEveryRule() {
        Set<String> sampled = Fixtures.sampleByRule().keySet();
        for (Types.SecretRule rule : Rules.SECRET_RULES) {
            assertTrue(sampled.contains(rule.id), "missing sample for " + rule.id);
        }
    }

    @Test
    void everyExplicitSampleIsDetectedWithTheExpectedRuleId() {
        Map<String, String> samples = Fixtures.sampleByRule();
        for (Map.Entry<String, String> entry : samples.entrySet()) {
            String ruleId = entry.getKey();
            String text = entry.getValue();
            Types.ScanResult result = Scanner.scanText(text);
            assertFalse(result.findings.isEmpty(), "no finding for " + ruleId + ": " + text);
            assertEquals(ruleId, result.findings.get(0).ruleId, "first finding rule for " + ruleId + ": " + text);
        }
    }

    @Test
    void reportsExactSecretValueRangeForCapturingGroups() {
        String stripeToken = Fixtures.stripe;
        String text = "const stripeKey = \"" + stripeToken + "\";";
        Types.ScanResult stripe = Scanner.scanText(text);
        assertEquals(1, stripe.findings.size());
        assertEquals("stripe-secret-key", stripe.findings.get(0).ruleId);
        assertTrue(stripe.findings.get(0).length > 20);
        assertEquals(stripeToken, text.substring(stripe.findings.get(0).start, stripe.findings.get(0).end));
    }

    @Test
    void benignSamplesProduceNoFindings() {
        for (String sample : Fixtures.BENIGN_SAMPLES) {
            Types.ScanResult result = Scanner.scanText(sample);
            assertTrue(result.findings.isEmpty(), "false positive for: " + sample + " -> " + result.findings.stream().map(f -> f.ruleId + ":" + f.preview).toList());
        }
    }

    @Test
    void ignoresPlaceholderAssignments() {
        assertTrue(Scanner.scanText("const apiKey = \"your_api_key_here\";").findings.isEmpty());
        assertTrue(Scanner.scanText("API_KEY=changeme12345").findings.isEmpty());
        assertTrue(Scanner.scanText("password = \"<enter password>\"").findings.isEmpty());
    }
}
