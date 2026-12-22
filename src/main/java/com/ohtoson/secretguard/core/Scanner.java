package com.ohtoson.secretguard.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Secret scanner - runs the built-in rule catalog plus optional custom rules and entropy
 * detection over a piece of text and returns de-duplicated findings.
 */
public final class Scanner {
    private Scanner() {}

    public static final String ENTROPY_RULE_ID = "high-entropy-string";
    public static final String ENTROPY_RULE_NAME = "High-entropy secret-like string";

    /** Masked preview such as "sk-p\u20264f9a" - never exposes the full secret. */
    public static String maskSecret(String secret) {
        if (secret == null || secret.isEmpty()) return "";
        int len = secret.length();
        if (len >= 16) return secret.substring(0, 4) + "\u2026" + secret.substring(len - 4);
        if (len >= 8) return secret.substring(0, 2) + "\u2026" + secret.substring(len - 2);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(len, 8); i++) sb.append('\u2022');
        return sb.toString();
    }

    public static String slugifyRuleName(String name) {
        String s = name == null ? "" : name.toLowerCase(Locale.ROOT);
        s = s.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.isEmpty() ? "rule" : s;
    }

    /** Converts user-defined custom rules into executable SecretRules (invalid regexes skipped). */
    public static List<Types.SecretRule> compileCustomRules(List<Types.CustomRule> custom) {
        List<Types.SecretRule> out = new ArrayList<>();
        if (custom == null) return out;
        Set<String> seen = new HashSet<>();
        int index = 0;
        for (Types.CustomRule raw : custom) {
            index++;
            if (raw == null) continue;
            String pattern = raw.pattern == null ? "" : raw.pattern.trim();
            if (pattern.isEmpty()) continue;
            String base = pattern;
            int flags = 0;
            if (base.startsWith("(?i)")) {
                base = base.substring(4);
                flags |= Pattern.CASE_INSENSITIVE;
            }
            Pattern compiled;
            try {
                compiled = Pattern.compile(base, flags);
            } catch (PatternSyntaxException e) {
                continue;
            }
            String name = raw.name != null && !raw.name.trim().isEmpty() ? raw.name.trim() : "Custom rule " + index;
            String baseId = "custom:" + slugifyRuleName(name);
            String id = baseId;
            int suffix = 2;
            while (seen.contains(id)) id = baseId + "-" + (suffix++);
            seen.add(id);

            Types.SecretRule rule = new Types.SecretRule();
            rule.id = id;
            rule.name = name;
            rule.category = "custom";
            rule.description = "Possible " + name + " detected (custom rule).";
            rule.pattern = compiled;
            rule.severity = "error".equals(raw.severity) ? "error" : "warning";
            rule.confidence = "medium";
            out.add(rule);
        }
        return out;
    }

    private static int[] computeLineStarts(String text) {
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') count++;
        }
        int[] starts = new int[count];
        int idx = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') starts[idx++] = i + 1;
        }
        return starts;
    }

    private static int[] positionAt(int[] lineStarts, int offset) {
        int lo = 0;
        int hi = lineStarts.length - 1;
        while (lo < hi) {
            int mid = (int) Math.ceil((lo + hi) / 2.0);
            if (lineStarts[mid] <= offset) lo = mid;
            else hi = mid - 1;
        }
        return new int[]{lo + 1, offset - lineStarts[lo] + 1};
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public static Types.ScanResult scanText(String text) {
        return scanText(text, new Types.ScanOptions());
    }

    public static Types.ScanResult scanText(String text, Types.ScanOptions options) {
        if (options == null) options = new Types.ScanOptions();
        int maxBytes = options.maxBytes > 0 ? options.maxBytes : Config.DEFAULT_MAX_FILE_BYTES;
        String body = text == null ? "" : text;
        boolean truncated = false;
        if (body.length() > maxBytes) {
            body = body.substring(0, maxBytes);
            truncated = true;
        }

        Set<String> disabled = new HashSet<>(options.disabledRuleIds == null ? List.of() : options.disabledRuleIds);
        List<Types.SecretRule> rules = new ArrayList<>(Rules.SECRET_RULES);
        rules.addAll(compileCustomRules(options.customRules));
        int[] lineStarts = computeLineStarts(body);
        List<Types.SecretFinding> collected = new ArrayList<>();
        List<Integer> collectedOrder = new ArrayList<>();
        int order = 0;

        for (Types.SecretRule rule : rules) {
            if (disabled.contains(rule.id)) continue;
            Matcher m = rule.pattern.matcher(body);
            int group = rule.secretGroup;
            while (m.find()) {
                if (m.end() == m.start()) continue; // zero-length match
                if (group > m.groupCount()) continue;
                int start = m.start(group);
                int end = m.end(group);
                if (start < 0 || end <= start) continue;
                String secret = body.substring(start, end);
                if (rule.validate != null && !rule.validate.validate(secret, m.group(0))) continue;
                int[] pos = positionAt(lineStarts, start);
                int[] endPos = positionAt(lineStarts, end);
                Types.SecretFinding f = new Types.SecretFinding();
                f.ruleId = rule.id;
                f.ruleName = rule.name;
                f.category = rule.category;
                f.severity = rule.severity;
                f.confidence = rule.confidence;
                f.description = rule.description;
                f.start = start;
                f.end = end;
                f.line = pos[0];
                f.column = pos[1];
                f.endLine = endPos[0];
                f.endColumn = endPos[1];
                f.preview = maskSecret(secret);
                f.length = secret.length();
                f.entropy = round2(Entropy.shannonEntropy(secret));
                f.suggestedEnv = Redactor.suggestEnvName(body, f.start, f.ruleId);
                collected.add(f);
                collectedOrder.add(order++);
            }
        }

        if (options.enableEntropy && !disabled.contains(ENTROPY_RULE_ID)) {
            double threshold = options.entropyThreshold > 0 ? options.entropyThreshold : Config.DEFAULT_ENTROPY_THRESHOLD;
            List<Entropy.EntropyCandidate> candidates = Entropy.findHighEntropyCandidates(body, threshold);
            for (Entropy.EntropyCandidate candidate : candidates) {
                int[] pos = positionAt(lineStarts, candidate.start);
                int[] endPos = positionAt(lineStarts, candidate.end);
                double entropy = round2(candidate.entropy);
                Types.SecretFinding f = new Types.SecretFinding();
                f.ruleId = ENTROPY_RULE_ID;
                f.ruleName = ENTROPY_RULE_NAME;
                f.category = "entropy";
                f.severity = "warning";
                f.confidence = "medium";
                f.description = "High-entropy string detected (entropy "
                        + String.format(Locale.ROOT, "%.2f", entropy)
                        + " bits/char) \u2014 may be an unknown secret.";
                f.start = candidate.start;
                f.end = candidate.end;
                f.line = pos[0];
                f.column = pos[1];
                f.endLine = endPos[0];
                f.endColumn = endPos[1];
                f.preview = maskSecret(candidate.value);
                f.length = candidate.value.length();
                f.entropy = entropy;
                f.suggestedEnv = Redactor.suggestEnvName(body, f.start, f.ruleId);
                collected.add(f);
                collectedOrder.add(order++);
            }
        }

        // Sort by position, keeping rule order as the tie-breaker (stable).
        Integer[] idx = new Integer[collected.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (a, b) -> {
            int c = Integer.compare(collected.get(a).start, collected.get(b).start);
            return c != 0 ? c : Integer.compare(collectedOrder.get(a), collectedOrder.get(b));
        });

        // De-duplicate overlapping findings: the first (higher-priority) rule wins.
        List<Types.SecretFinding> findings = new ArrayList<>();
        for (int i : idx) {
            Types.SecretFinding finding = collected.get(i);
            boolean overlaps = false;
            for (Types.SecretFinding kept : findings) {
                if (finding.start < kept.end && kept.start < finding.end) {
                    overlaps = true;
                    break;
                }
            }
            if (!overlaps) findings.add(finding);
        }

        Map<String, Integer> byRule = new LinkedHashMap<>();
        int errors = 0;
        int warnings = 0;
        for (Types.SecretFinding finding : findings) {
            byRule.merge(finding.ruleId, 1, Integer::sum);
            if ("error".equals(finding.severity)) errors++;
            else warnings++;
        }

        Types.ScanResult result = new Types.ScanResult();
        result.findings = findings;
        result.scannedBytes = body.length();
        result.truncated = truncated;
        result.byRule = byRule;
        result.errors = errors;
        result.warnings = warnings;
        return result;
    }
}
