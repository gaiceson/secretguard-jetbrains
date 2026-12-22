package com.ohtoson.secretguard.core;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Security audit reports (Pro) - Markdown and JSON export.
 * Reports only contain masked previews, never raw secret values.
 */
public final class Reports {
    private Reports() {}

    public static final class ReportMeta {
        public String productName = Config.PRODUCT_NAME;
        public String productVersion = Config.PRODUCT_VERSION;
        public Instant generatedAt = Instant.now();
        public String workspaceName = "";

        public ReportMeta() {}

        public ReportMeta(String workspaceName, Instant generatedAt) {
            this.workspaceName = workspaceName;
            this.generatedAt = generatedAt;
        }
    }

    public static final String[] RECOMMENDATIONS = {
            "Rotate every credential that was committed, pushed or shared \u2014 assume any exposed key is compromised.",
            "Replace hard-coded values with environment variables (`process.env.*`) or a secret manager, and add the file to `.gitignore`.",
            "Install the pre-commit guard (\"SecretGuard: Install Pre-commit Guard\") so secrets are blocked before they reach Git history.",
            "Add generated or third-party paths to `.secretguardignore`, or disable a noisy rule with a `rule:<rule-id>` line.",
            "Review warnings manually: high-entropy and generic-assignment findings can occasionally be false positives."
    };

    private static String escapeCell(String value) {
        return value == null ? "" : value.replace("|", "\\|").replaceAll("\\r?\\n", " ");
    }

    private static String escapeInlineCode(String value) {
        return value == null ? "" : value.replace("`", "'");
    }

    private static String ruleLabel(String ruleId, String ruleName) {
        return ruleName + " (`" + ruleId + "`)";
    }

    private static String iso(Instant instant) {
        return DateTimeFormatter.ISO_INSTANT.format(instant);
    }

    public static String buildMarkdownReport(Types.WorkspaceScanResult result, ReportMeta meta) {
        List<String> lines = new ArrayList<>();
        lines.add("# SecretGuard Security Audit Report");
        lines.add("");
        lines.add("- **Generated:** " + iso(meta.generatedAt));
        lines.add("- **Workspace:** " + meta.workspaceName);
        lines.add("- **Generator:** " + meta.productName + " " + meta.productVersion);
        lines.add("- **Files scanned:** " + result.filesScanned);
        lines.add("- **Files skipped:** " + result.filesSkipped);
        lines.add("- **Findings:** " + result.totalFindings + " (" + result.errors + " error" + (result.errors == 1 ? "" : "s")
                + ", " + result.warnings + " warning" + (result.warnings == 1 ? "" : "s") + ")");
        lines.add("");

        if (result.totalFindings == 0) {
            lines.add("## Result");
            lines.add("");
            lines.add("No secrets or high-entropy credentials were detected in the scanned files.");
            lines.add("");
        } else {
            lines.add("## Summary by rule");
            lines.add("");
            lines.add("| Rule | Severity | Findings |");
            lines.add("| --- | --- | --- |");
            List<Map.Entry<String, Integer>> rows = new ArrayList<>(result.byRule.entrySet());
            rows.sort((a, b) -> {
                int c = Integer.compare(b.getValue(), a.getValue());
                return c != 0 ? c : a.getKey().compareTo(b.getKey());
            });
            Map<String, String> severityByRule = new LinkedHashMap<>();
            Map<String, String> nameByRule = new LinkedHashMap<>();
            for (Types.WorkspaceFinding finding : result.findings) {
                severityByRule.put(finding.ruleId, finding.severity);
                nameByRule.putIfAbsent(finding.ruleId, finding.ruleName);
            }
            for (Map.Entry<String, Integer> row : rows) {
                String ruleId = row.getKey();
                String ruleName = nameByRule.getOrDefault(ruleId, ruleId);
                lines.add("| " + escapeCell(ruleLabel(ruleId, ruleName)) + " | "
                        + severityByRule.getOrDefault(ruleId, "warning") + " | " + row.getValue() + " |");
            }
            lines.add("");

            lines.add("## Findings");
            lines.add("");
            Map<String, List<Types.WorkspaceFinding>> byFile = new TreeMap<>();
            for (Types.WorkspaceFinding finding : result.findings) {
                byFile.computeIfAbsent(finding.path, k -> new ArrayList<>()).add(finding);
            }
            for (Map.Entry<String, List<Types.WorkspaceFinding>> entry : byFile.entrySet()) {
                lines.add("### `" + entry.getKey() + "`");
                lines.add("");
                lines.add("| Line | Rule | Severity | Confidence | Masked preview |");
                lines.add("| --- | --- | --- | --- | --- |");
                for (Types.WorkspaceFinding finding : entry.getValue()) {
                    lines.add("| " + finding.line + " | " + escapeCell(ruleLabel(finding.ruleId, finding.ruleName))
                            + " | " + finding.severity + " | " + finding.confidence
                            + " | `" + escapeInlineCode(finding.preview) + "` |");
                }
                lines.add("");
            }
        }

        lines.add("## Recommendations");
        lines.add("");
        for (String item : RECOMMENDATIONS) lines.add("- " + item);
        lines.add("");
        return String.join("\n", lines);
    }

    public static String buildJsonReport(Types.WorkspaceScanResult result, ReportMeta meta) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("generator", meta.productName);
        payload.put("version", meta.productVersion);
        payload.put("generatedAt", iso(meta.generatedAt));
        payload.put("workspace", meta.workspaceName);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("filesScanned", result.filesScanned);
        summary.put("filesSkipped", result.filesSkipped);
        summary.put("skippedReasons", result.skippedReasons);
        summary.put("totalFindings", result.totalFindings);
        summary.put("errors", result.errors);
        summary.put("warnings", result.warnings);
        summary.put("byRule", result.byRule);
        payload.put("summary", summary);

        List<Object> findings = new ArrayList<>();
        for (Types.WorkspaceFinding f : result.findings) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("path", f.path);
            m.put("line", f.line);
            m.put("column", f.column);
            m.put("endLine", f.endLine);
            m.put("endColumn", f.endColumn);
            m.put("ruleId", f.ruleId);
            m.put("ruleName", f.ruleName);
            m.put("category", f.category);
            m.put("severity", f.severity);
            m.put("confidence", f.confidence);
            m.put("description", f.description);
            m.put("preview", f.preview);
            m.put("length", f.length);
            m.put("entropy", f.entropy);
            findings.add(m);
        }
        payload.put("findings", findings);
        payload.put("recommendations", List.of(RECOMMENDATIONS));
        return MiniJson.stringifyPretty(payload) + "\n";
    }

    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    public static String timestampForFile(LocalDateTime dateTime) {
        return FILE_STAMP.format(dateTime);
    }

    public static String timestampForFile(Instant instant) {
        return FILE_STAMP.format(LocalDateTime.ofInstant(instant, ZoneId.systemDefault()));
    }

    /** Orders findings by path then line for display. */
    public static Comparator<Types.WorkspaceFinding> byPathThenLine() {
        return Comparator.comparing((Types.WorkspaceFinding f) -> f.path)
                .thenComparingInt(f -> f.line)
                .thenComparingInt(f -> f.column);
    }
}
