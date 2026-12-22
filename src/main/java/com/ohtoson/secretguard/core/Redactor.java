package com.ohtoson.secretguard.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Quick Fix helpers - replace a detected secret with `[REDACTED]` or with a
 * `process.env.<NAME>` reference whose variable name is suggested from the
 * surrounding assignment or from the rule that matched.
 */
public final class Redactor {
    private Redactor() {}

    public static final String REDACTED_TOKEN = "[REDACTED]";
    public static final String STYLE_REDACTED = "redacted";
    public static final String STYLE_ENV = "env";

    private static final Set<String> GENERIC_IDENTIFIERS = new HashSet<>(Arrays.asList(
            "key", "value", "val", "data", "secret", "token", "password", "passwd", "pwd",
            "api_key", "apikey", "access_key", "accesskey", "secret_key", "secretkey",
            "auth_token", "authtoken", "bearer_token", "private_key", "privatekey",
            "token_value", "secret_value", "string", "str", "text", "raw", "id", "code",
            "credential", "credentials", "connection_string", "connectionstring", "dsn"
    ));

    private static final Pattern CAMEL_BOUNDARY = Pattern.compile("([a-z0-9])([A-Z])");
    private static final Pattern NON_ALNUM = Pattern.compile("[^A-Za-z0-9]+");
    private static final Pattern EDGE_UNDERSCORES = Pattern.compile("^_+|_+$");
    private static final Pattern NON_ENV_CHAR = Pattern.compile("[^A-Za-z0-9_]");
    private static final Pattern ASSIGNMENT = Pattern.compile(
            "(?:export\\s+)?(?:const|let|var)?\\s*[\"']?([A-Za-z_][A-Za-z0-9_]*)[\"']?\\s*(?::[^=]*)?[:=]\\s*[\"'`]?\\s*$");

    public static String toEnvName(String identifier) {
        if (identifier == null) identifier = "";
        String name = CAMEL_BOUNDARY.matcher(identifier).replaceAll("$1_$2");
        name = NON_ALNUM.matcher(name).replaceAll("_");
        name = EDGE_UNDERSCORES.matcher(name).replaceAll("");
        name = name.toUpperCase(Locale.ROOT);
        if (name.isEmpty()) return "SECRET_KEY";
        if (Character.isDigit(name.charAt(0))) name = "SECRET_" + name;
        return name;
    }

    public static String sanitizeEnvName(String name) {
        String cleaned = NON_ENV_CHAR.matcher(name == null ? "" : name).replaceAll("_");
        cleaned = EDGE_UNDERSCORES.matcher(cleaned).replaceAll("");
        if (cleaned.isEmpty()) return "SECRET_KEY";
        if (Character.isDigit(cleaned.charAt(0))) return "SECRET_" + cleaned;
        return cleaned;
    }

    /**
     * Looks at the text right before the secret on the same line:
     *   `const stripeSecretKey = "..."`, `"apiKey": "..."`, `export OPENAI_API_KEY=...`
     * and derives an environment variable name. Falls back to a rule-specific hint
     * or `SECRET_KEY`.
     */
    public static String suggestEnvName(String text, int secretStart, String ruleId) {
        String before = text.substring(0, Math.max(0, Math.min(secretStart, text.length())));
        int nl = before.lastIndexOf('\n');
        String prefix = before.substring(nl + 1);
        String hint = Rules.envHint(ruleId);
        Matcher m = ASSIGNMENT.matcher(prefix);
        if (m.find()) {
            String identifier = m.group(1);
            String lower = identifier.toLowerCase(Locale.ROOT);
            String compact = NON_ALNUM.matcher(lower).replaceAll("");
            if (GENERIC_IDENTIFIERS.contains(lower) || GENERIC_IDENTIFIERS.contains(compact)) {
                return hint != null ? hint : "SECRET_KEY";
            }
            return toEnvName(identifier);
        }
        return hint != null ? hint : "SECRET_KEY";
    }

    public static String suggestEnvName(String text, Types.SecretFinding finding) {
        return suggestEnvName(text, finding.start, finding.ruleId);
    }

    /**
     * For the `process.env.<NAME>` Quick Fix: when the secret is the entire quoted
     * string literal ("...", '...' or `...`), the replacement also removes the quotes so
     * the result is an expression (`process.env.SECRET_KEY`) instead of a string.
     */
    public static int[] envReplacementSpan(String text, int start, int end) {
        char before = start > 0 ? text.charAt(start - 1) : '\0';
        char after = end < text.length() ? text.charAt(end) : '\0';
        if ((before == '"' || before == '\'' || before == '`') && before == after) {
            return new int[]{start - 1, end + 1};
        }
        return new int[]{start, end};
    }

    public static String applyRedaction(String text, int start, int end, String style, String envName) {
        if (STYLE_REDACTED.equals(style)) {
            return text.substring(0, start) + REDACTED_TOKEN + text.substring(end);
        }
        int[] span = envReplacementSpan(text, start, end);
        return text.substring(0, span[0]) + "process.env." + sanitizeEnvName(envName) + text.substring(span[1]);
    }

    /** Applies several redactions to the same text, from the end so offsets stay valid. */
    public static String applyRedactions(String text, List<? extends Types.SecretFinding> findings, String style) {
        return applyRedactions(text, findings, style, null);
    }

    public interface EnvNameFor<T> {
        String envName(T finding);
    }

    public static <T extends Types.SecretFinding> String applyRedactions(String text, List<T> findings, String style, EnvNameFor<T> envNameFor) {
        java.util.List<T> sorted = new java.util.ArrayList<>(findings);
        sorted.sort((a, b) -> Integer.compare(b.start, a.start));
        String out = text;
        int boundary = Integer.MAX_VALUE;
        for (T finding : sorted) {
            if (finding.end > boundary) continue; // overlapping finding already covered
            String envName = envNameFor != null ? envNameFor.envName(finding) : "SECRET_KEY";
            out = applyRedaction(out, finding.start, finding.end, style, envName);
            boundary = finding.start;
        }
        return out;
    }
}
