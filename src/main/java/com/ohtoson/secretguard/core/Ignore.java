package com.ohtoson.secretguard.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * `.secretguardignore` support.
 *
 * - gitignore-style path patterns: comments, blank lines, `!` negation, directory-only
 *   (`build/`), anchored (`/dist`, `src/*.ts`), `*`, `?`, `**` and simple `[...]` classes.
 * - `rule:<rule-id>` lines disable specific detection rules for the workspace.
 */
public final class Ignore {
    private Ignore() {}

    public static final class IgnoreRule {
        public final String raw;
        public final boolean negated;
        public final boolean dirOnly;
        public final boolean anchored;
        public final Pattern regex;

        IgnoreRule(String raw, boolean negated, boolean dirOnly, boolean anchored, Pattern regex) {
            this.raw = raw;
            this.negated = negated;
            this.dirOnly = dirOnly;
            this.anchored = anchored;
            this.regex = regex;
        }
    }

    private static String escapeRegex(char ch) {
        if (".*+?^$()|[]\\{}".indexOf(ch) >= 0) return "\\" + ch;
        return String.valueOf(ch);
    }

    static String globToRegexSource(String glob, boolean anchored) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        int n = glob.length();
        while (i < n) {
            char ch = glob.charAt(i);
            if (ch == '*') {
                if (i + 1 < n && glob.charAt(i + 1) == '*') {
                    if (i + 2 < n && glob.charAt(i + 2) == '/') {
                        out.append("(?:.*/)?");
                        i += 3;
                        continue;
                    }
                    out.append(".*");
                    i += 2;
                    continue;
                }
                out.append("[^/]*");
                i++;
                continue;
            }
            if (ch == '?') {
                out.append("[^/]");
                i++;
                continue;
            }
            if (ch == '[') {
                int end = glob.indexOf(']', i + 1);
                if (end > i + 1) {
                    String body = glob.substring(i + 1, end);
                    if (body.startsWith("!")) body = "^" + body.substring(1);
                    body = body.replace("\\", "\\\\");
                    out.append('[').append(body).append(']');
                    i = end + 1;
                    continue;
                }
            }
            out.append(escapeRegex(ch));
            i++;
        }
        String prefix = anchored ? "^" : "(?:^|/)";
        return prefix + out + "$";
    }

    public static String normalizeRelativePath(String relativePath) {
        String p = relativePath == null ? "" : relativePath;
        p = p.replace('\\', '/');
        p = p.replaceAll("^(\\./)+", "");
        p = p.replaceAll("^/+", "");
        p = p.replaceAll("/{2,}", "/");
        p = p.replaceAll("/+$", "");
        return p.trim();
    }

    public static List<IgnoreRule> parseIgnoreLines(String text) {
        if (text == null) return new ArrayList<>();
        return parseIgnoreLines(Arrays.asList(text.split("\\r?\\n", -1)));
    }

    public static List<IgnoreRule> parseIgnoreLines(Collection<String> source) {
        List<IgnoreRule> rules = new ArrayList<>();
        if (source == null) return rules;
        for (String rawLine : source) {
            if (rawLine == null) continue;
            String line = rawLine;
            if (line.isEmpty()) continue;
            if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
            while (line.endsWith(" ") && !line.endsWith("\\ ")) line = line.substring(0, line.length() - 1);
            if (line.isEmpty() || line.trim().isEmpty()) continue;
            if (line.startsWith("#")) continue;

            boolean negated = false;
            if (line.startsWith("!")) {
                negated = true;
                line = line.substring(1);
            } else if (line.startsWith("\\#") || line.startsWith("\\!")) {
                line = line.substring(1);
            }
            if (line.isEmpty()) continue;

            line = line.replace('\\', '/');

            boolean dirOnly = false;
            if (line.endsWith("/")) {
                dirOnly = true;
                line = line.replaceAll("/+$", "");
            }
            if (line.isEmpty()) continue;

            boolean anchored = false;
            if (line.startsWith("/")) {
                anchored = true;
                line = line.replaceAll("^/+", "");
            } else if (line.contains("/")) {
                anchored = true;
            }
            if (line.isEmpty()) continue;

            Pattern regex;
            try {
                regex = Pattern.compile(globToRegexSource(line, anchored));
            } catch (PatternSyntaxException e) {
                continue;
            }
            rules.add(new IgnoreRule(rawLine.trim(), negated, dirOnly, anchored, regex));
        }
        return rules;
    }

    private static List<String> ancestorsOf(String path) {
        String[] parts = path.split("/");
        List<String> out = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            out.add(String.join("/", Arrays.copyOfRange(parts, 0, i)));
        }
        return out;
    }

    public static final class IgnoreMatcher {
        private final List<IgnoreRule> rules;

        public IgnoreMatcher(List<IgnoreRule> rules) {
            this.rules = rules == null ? new ArrayList<>() : rules;
        }

        public static IgnoreMatcher fromLines(String text) {
            return new IgnoreMatcher(parseIgnoreLines(text));
        }

        public static IgnoreMatcher fromLines(Collection<String> lines) {
            return new IgnoreMatcher(parseIgnoreLines(lines));
        }

        public int ruleCount() {
            return rules.size();
        }

        /**
         * Returns true when `relativePath` is ignored by the rules. A rule that matches a
         * parent directory also ignores everything below it.
         */
        public boolean ignores(String relativePath) {
            String path = normalizeRelativePath(relativePath);
            if (path.isEmpty()) return false;
            List<String> ancestors = ancestorsOf(path);
            boolean ignored = false;
            for (IgnoreRule rule : rules) {
                boolean direct = rule.regex.matcher(path).find();
                boolean parentMatch = false;
                if (!direct) {
                    for (String dir : ancestors) {
                        if (rule.regex.matcher(dir).find()) {
                            parentMatch = true;
                            break;
                        }
                    }
                }
                if (direct) {
                    ignored = !rule.negated;
                } else if (parentMatch && !rule.negated) {
                    ignored = true;
                }
            }
            return ignored;
        }

        /** True when a directory path itself is ignored (used to prune folder walks). */
        public boolean ignoresDirectory(String relativePath) {
            String path = normalizeRelativePath(relativePath);
            if (path.isEmpty()) return false;
            boolean ignored = false;
            for (IgnoreRule rule : rules) {
                if (rule.regex.matcher(path).find()) ignored = !rule.negated;
            }
            return ignored;
        }
    }

    public static final class SecretIgnoreRules {
        public final IgnoreMatcher matcher;
        public final List<String> disabledRuleIds;
        public final int patternCount;

        public SecretIgnoreRules(IgnoreMatcher matcher, List<String> disabledRuleIds, int patternCount) {
            this.matcher = matcher;
            this.disabledRuleIds = disabledRuleIds;
            this.patternCount = patternCount;
        }
    }

    public static final SecretIgnoreRules EMPTY_IGNORE_RULES =
            new SecretIgnoreRules(new IgnoreMatcher(new ArrayList<>()), new ArrayList<>(), 0);

    /** Parses a `.secretguardignore` file into a path matcher and disabled rule ids. */
    public static SecretIgnoreRules parseSecretGuardIgnore(String content) {
        if (content == null || content.isEmpty()) return EMPTY_IGNORE_RULES;
        List<String> pathLines = new ArrayList<>();
        List<String> disabledRuleIds = new ArrayList<>();
        for (String raw : content.split("\\r?\\n", -1)) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.toLowerCase(Locale.ROOT).startsWith("rule:")) {
                String rest = line.substring(5);
                for (String id : rest.split("[\\s,]+")) {
                    String id2 = id.trim();
                    if (!id2.isEmpty()) disabledRuleIds.add(id2);
                }
                continue;
            }
            pathLines.add(raw);
        }
        IgnoreMatcher matcher = IgnoreMatcher.fromLines(pathLines);
        return new SecretIgnoreRules(matcher, disabledRuleIds, matcher.ruleCount());
    }
}
