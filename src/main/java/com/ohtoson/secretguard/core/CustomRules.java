package com.ohtoson.secretguard.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Custom regex rules (Pro): parsing, validation, ids and storage helpers.
 * The same rule objects are used by the editor and by the pre-commit CLI.
 */
public final class CustomRules {
    private CustomRules() {}

    /** Parses a raw list (as produced by MiniJson / settings) into valid CustomRule objects. */
    public static List<Types.CustomRule> parseCustomRules(Object raw) {
        List<Types.CustomRule> out = new ArrayList<>();
        if (!(raw instanceof List<?> list)) return out;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> record)) continue;
            Object nameObj = record.get("name");
            Object patternObj = record.get("pattern");
            String name = nameObj instanceof String s ? s.trim() : "";
            String pattern = patternObj instanceof String s ? s.trim() : "";
            if (name.isEmpty() || pattern.isEmpty()) continue;
            String severity = "error".equals(record.get("severity")) ? "error" : "warning";
            out.add(new Types.CustomRule(name, pattern, severity));
        }
        return out;
    }

    /** Returns an error message, or null when the pattern is a valid regular expression. */
    public static String validateCustomPattern(String pattern) {
        String value = pattern == null ? "" : pattern.trim();
        if (value.isEmpty()) return "The pattern is empty.";
        if (value.length() > 500) return "The pattern is too long (maximum 500 characters).";
        String source = value;
        if (source.startsWith("(?i)")) source = source.substring(4);
        if (source.isEmpty()) return "The pattern is empty.";
        try {
            Pattern.compile(source);
        } catch (PatternSyntaxException e) {
            return "Invalid regular expression: " + e.getMessage();
        }
        return null;
    }

    public static String customRuleId(String name) {
        return "custom:" + Scanner.slugifyRuleName(name);
    }

    /** Serializes custom rules to the JSON string stored in settings. */
    public static String toJson(List<Types.CustomRule> rules) {
        List<Object> list = new ArrayList<>();
        if (rules != null) {
            for (Types.CustomRule r : rules) {
                java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                m.put("name", r.name);
                m.put("pattern", r.pattern);
                m.put("severity", r.severity);
                list.add(m);
            }
        }
        return MiniJson.stringify(list);
    }

    /** Parses the JSON string stored in settings back into CustomRule objects. */
    public static List<Types.CustomRule> fromJson(String json) {
        if (json == null || json.trim().isEmpty()) return new ArrayList<>();
        return parseCustomRules(MiniJson.parse(json));
    }
}
