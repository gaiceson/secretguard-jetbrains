package com.ohtoson.secretguard.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shannon-entropy detection for unknown / high-entropy secrets, plus the placeholder
 * heuristics shared with the provider rules. Ported from the VS Code SecretGuard core.
 */
public final class Entropy {
    private Entropy() {}

    /** Shannon entropy in bits per character. Empty string gives 0. */
    public static double shannonEntropy(String value) {
        if (value == null || value.isEmpty()) return 0;
        Map<Integer, Integer> freq = new HashMap<>();
        int total = 0;
        for (int i = 0; i < value.length(); ) {
            int cp = value.codePointAt(i);
            i += Character.charCount(cp);
            freq.merge(cp, 1, Integer::sum);
            total++;
        }
        double entropy = 0;
        for (int count : freq.values()) {
            double p = (double) count / (double) total;
            entropy -= p * (Math.log(p) / Math.log(2));
        }
        return entropy;
    }

    public static final class CharClasses {
        public boolean lower;
        public boolean upper;
        public boolean digit;
        public boolean symbol;
        public int count;
    }

    public static CharClasses charClasses(String value) {
        CharClasses classes = new CharClasses();
        if (value != null) {
            for (int i = 0; i < value.length(); i++) {
                char ch = value.charAt(i);
                if (ch >= 'a' && ch <= 'z') classes.lower = true;
                else if (ch >= 'A' && ch <= 'Z') classes.upper = true;
                else if (ch >= '0' && ch <= '9') classes.digit = true;
                else classes.symbol = true;
            }
        }
        classes.count = (classes.lower ? 1 : 0) + (classes.upper ? 1 : 0)
                + (classes.digit ? 1 : 0) + (classes.symbol ? 1 : 0);
        return classes;
    }

    public static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$",
            Pattern.CASE_INSENSITIVE);

    private static final Set<String> PLACEHOLDER_TOKENS = Set.of(
            "example", "examples", "sample", "samples", "placeholder", "changeme", "dummy",
            "fake", "mock", "test", "testing", "todo", "fixme", "redacted", "secret",
            "secrets", "password", "passwd", "pwd", "pass", "your", "yourkey", "yourkeyhere",
            "yourtoken", "yoursecret", "insert", "replace", "none", "null", "undefined",
            "true", "false", "localhost", "development", "production", "staging", "local",
            "default", "value", "values"
    );

    private static final Pattern WRAPPED_PLACEHOLDER = Pattern.compile("^[<\\[{(].*[>\\]})]$");
    private static final Pattern MASK_ONLY = Pattern.compile("^[\u2022*#xX._\\-]+$");
    private static final Pattern ANY_WORD_SPLIT = Pattern.compile("[^a-z0-9]+");

    /**
     * Heuristic test for obvious placeholders / template expressions that should never be
     * reported as leaked secrets by the generic (medium-confidence) rules.
     */
    public static boolean isPlaceholderValue(String raw) {
        if (raw == null) return true;
        String value = raw.trim();
        if (value.isEmpty()) return true;
        String lower = value.toLowerCase(Locale.ROOT);
        if (value.contains("process.env") || value.contains("${") || value.contains("{{")
                || value.contains("<%") || lower.contains("[redacted]")) {
            return true;
        }
        if (WRAPPED_PLACEHOLDER.matcher(value).matches()) return true;
        if (MASK_ONLY.matcher(value).matches()) return true;
        if (lower.contains("xxxx") || lower.contains("0000")) return true;
        if (lower.startsWith("changeme") || lower.startsWith("change_me") || lower.startsWith("change-me")) return true;
        if (lower.startsWith("your") || lower.endsWith("here")) return true;
        for (String token : ANY_WORD_SPLIT.split(lower)) {
            if (!token.isEmpty() && PLACEHOLDER_TOKENS.contains(token)) return true;
        }
        return false;
    }

    public static final class EntropyCandidate {
        public String value = "";
        /** Offset of the first character of the value in the scanned text. */
        public int start;
        /** Offset one past the last character of the value. */
        public int end;
        public double entropy;
    }

    /** Quoted string literal directly assigned with `=` or `:`. */
    private static final Pattern ASSIGNED_QUOTED = Pattern.compile(
            "(?:[:=]\\s*)([\"'`])([A-Za-z0-9+/=_\\-.]{20,160})\\1");
    private static final Pattern PATH_LIKE = Pattern.compile(
            "^(?:\\.{0,2}/|[A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)+$)");

    public static List<EntropyCandidate> findHighEntropyCandidates(String text) {
        return findHighEntropyCandidates(text, Config.DEFAULT_ENTROPY_THRESHOLD,
                Config.DEFAULT_ENTROPY_MIN_LENGTH, Config.DEFAULT_ENTROPY_MAX_LENGTH);
    }

    public static List<EntropyCandidate> findHighEntropyCandidates(String text, double threshold) {
        return findHighEntropyCandidates(text, threshold, Config.DEFAULT_ENTROPY_MIN_LENGTH,
                Config.DEFAULT_ENTROPY_MAX_LENGTH);
    }

    public static List<EntropyCandidate> findHighEntropyCandidates(String text, double threshold, int minLength, int maxLength) {
        List<EntropyCandidate> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        Matcher m = ASSIGNED_QUOTED.matcher(text);
        while (m.find()) {
            String value = m.group(2);
            if (value.length() < minLength || value.length() > maxLength) continue;
            if (value.contains("://")) continue;
            if (PATH_LIKE.matcher(value).matches()) continue;
            if (UUID_PATTERN.matcher(value).matches()) continue;
            if (isPlaceholderValue(value)) continue;
            CharClasses classes = charClasses(value);
            if (!classes.digit) continue;
            if (!classes.lower && !classes.upper) continue;
            if (classes.count < 2) continue;
            double entropy = shannonEntropy(value);
            if (entropy < threshold) continue;
            EntropyCandidate c = new EntropyCandidate();
            c.value = value;
            c.start = m.start(2);
            c.end = m.end(2);
            c.entropy = entropy;
            out.add(c);
        }
        return out;
    }
}
