package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CustomRulesTest {

    private static Map<String, Object> rule(Object name, Object pattern, Object severity) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("pattern", pattern);
        if (severity != null) m.put("severity", severity);
        return m;
    }

    @Test
    void keepsValidRulesAndNormalizesSeverity() {
        List<Object> raw = new ArrayList<>();
        raw.add(rule(" Internal token ", " corp_[A-Za-z0-9]{32} ", "error"));
        raw.add(rule("Other", "other_[0-9]+", null));
        raw.add(rule("Bad severity", "x", "critical"));
        List<Types.CustomRule> rules = CustomRules.parseCustomRules(raw);
        assertEquals(3, rules.size());
        assertEquals("Internal token", rules.get(0).name);
        assertEquals("corp_[A-Za-z0-9]{32}", rules.get(0).pattern);
        assertEquals("error", rules.get(0).severity);
        assertEquals("Other", rules.get(1).name);
        assertEquals("warning", rules.get(1).severity);
        assertEquals("warning", rules.get(2).severity);
    }

    @Test
    void dropsMalformedItems() {
        assertTrue(CustomRules.parseCustomRules(null).isEmpty());
        assertTrue(CustomRules.parseCustomRules("nope").isEmpty());
        List<Object> raw = new ArrayList<>();
        raw.add(null);
        raw.add(1);
        raw.add("x");
        raw.add(rule("", "abc", null));
        raw.add(rule("No pattern", null, null));
        Map<String, Object> onlyPattern = new LinkedHashMap<>();
        onlyPattern.put("pattern", "x");
        raw.add(onlyPattern);
        assertTrue(CustomRules.parseCustomRules(raw).isEmpty());
    }

    @Test
    void acceptsValidPatterns() {
        assertNull(CustomRules.validateCustomPattern("corp_[A-Za-z0-9]{32}"));
        assertNull(CustomRules.validateCustomPattern("(?i)corp_[a-z0-9]+"));
    }

    @Test
    void rejectsEmptyOverlyLongAndInvalidPatterns() {
        assertTrue(CustomRules.validateCustomPattern("").contains("empty"));
        assertTrue(CustomRules.validateCustomPattern("   ").contains("empty"));
        assertTrue(CustomRules.validateCustomPattern("a".repeat(501)).contains("too long"));
        assertTrue(CustomRules.validateCustomPattern("([unclosed").contains("Invalid regular expression"));
        assertTrue(CustomRules.validateCustomPattern("(?i)").contains("empty"));
    }

    @Test
    void buildsStableRuleIds() {
        assertEquals("custom:internal-token", CustomRules.customRuleId("Internal Token"));
        assertEquals("custom:rule", CustomRules.customRuleId("\ud55c\uae00 \ub8f0"));
    }

    @Test
    void roundTripsThroughJson() {
        List<Types.CustomRule> rules = List.of(
                new Types.CustomRule("Internal token", "corp_[A-Za-z0-9]{32}", "error"),
                new Types.CustomRule("Other", "other_[0-9]+", "warning"));
        String json = CustomRules.toJson(rules);
        List<Types.CustomRule> back = CustomRules.fromJson(json);
        assertEquals(2, back.size());
        assertEquals("Internal token", back.get(0).name);
        assertEquals("error", back.get(0).severity);
        assertEquals("other_[0-9]+", back.get(1).pattern);
        assertTrue(CustomRules.fromJson(null).isEmpty());
        assertTrue(CustomRules.fromJson("").isEmpty());
    }
}
