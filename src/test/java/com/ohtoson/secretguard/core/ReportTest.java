package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ReportTest {

    private static final Instant GENERATED_AT = Instant.parse("2026-12-21T12:00:00Z");

    private static Reports.ReportMeta meta() {
        return new Reports.ReportMeta("demo-project", GENERATED_AT);
    }

    private static Path makeWorkspace(Path root) throws IOException {
        write(root, "src/config.ts", "export const key = \"" + Fixtures.openai + "\";\nexport const ok = 1;\n");
        write(root, "src/clean.ts", "export const hello = 'world';\n");
        write(root, ".env", "STRIPE_SECRET_KEY=" + Fixtures.stripe + "\n");
        return root;
    }

    private static void write(Path root, String rel, String content) throws IOException {
        Path full = root.resolve(rel);
        Files.createDirectories(full.getParent());
        Files.writeString(full, content, StandardCharsets.UTF_8);
    }

    @Test
    void markdownSummarisesFindingsWithMaskedPreviewsAndNoRawSecrets(@TempDir Path root) throws IOException {
        Types.WorkspaceScanResult result = WorkspaceScanner.scanWorkspace(makeWorkspace(root));
        String markdown = Reports.buildMarkdownReport(result, meta());
        assertTrue(markdown.contains("# SecretGuard Security Audit Report"));
        assertTrue(markdown.contains("**Workspace:** demo-project"));
        assertTrue(markdown.contains("**Generator:** SecretGuard 1.0.0"));
        assertTrue(markdown.contains("**Findings:** 2"));
        assertTrue(markdown.contains("## Summary by rule"));
        assertTrue(markdown.contains("OpenAI API key (`openai-api-key`)"));
        assertTrue(markdown.contains("### `src/config.ts`"));
        assertTrue(markdown.contains("### `.env`"));
        assertTrue(markdown.contains(Fixtures.openai.substring(0, 4) + "\u2026"));
        assertFalse(markdown.contains(Fixtures.openai));
        assertFalse(markdown.contains(Fixtures.stripe));
        assertTrue(markdown.contains("## Recommendations"));
    }

    @Test
    void markdownReportsACleanResultWhenThereAreNoFindings(@TempDir Path root) throws IOException {
        write(root, "clean.ts", "export const ok = 1;\n");
        String markdown = Reports.buildMarkdownReport(WorkspaceScanner.scanWorkspace(root), meta());
        assertTrue(markdown.contains("No secrets or high-entropy credentials were detected"));
        assertTrue(markdown.contains("**Findings:** 0"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void jsonEmitsAStructuredReportWithoutRawSecrets(@TempDir Path root) throws IOException {
        Types.WorkspaceScanResult result = WorkspaceScanner.scanWorkspace(makeWorkspace(root));
        String json = Reports.buildJsonReport(result, meta());
        Map<String, Object> parsed = (Map<String, Object>) MiniJson.parse(json);
        assertNotNull(parsed);
        assertEquals("SecretGuard", parsed.get("generator"));
        assertEquals("1.0.0", parsed.get("version"));
        assertEquals("2026-12-21T12:00:00Z", parsed.get("generatedAt"));
        assertEquals("demo-project", parsed.get("workspace"));
        Map<String, Object> summary = (Map<String, Object>) parsed.get("summary");
        assertTrue(((Number) summary.get("filesScanned")).intValue() >= 3);
        assertEquals(2.0, ((Number) summary.get("totalFindings")).doubleValue());
        List<Object> findings = (List<Object>) parsed.get("findings");
        assertEquals(2, findings.size());
        Map<String, Object> configFinding = findings.stream().map(o -> (Map<String, Object>) o)
                .filter(m -> "src/config.ts".equals(m.get("path"))).findFirst().orElseThrow();
        assertEquals("openai-api-key", configFinding.get("ruleId"));
        assertEquals(1.0, ((Number) configFinding.get("line")).doubleValue());
        assertEquals("error", configFinding.get("severity"));
        assertEquals("high", configFinding.get("confidence"));
        assertTrue(String.valueOf(configFinding.get("preview")).contains("\u2026"));
        assertFalse(json.contains(Fixtures.openai));
        assertFalse(json.contains(Fixtures.stripe));
        assertTrue(parsed.get("recommendations") instanceof List);
    }

    @Test
    void formatsFileSafeTimestamps() {
        assertEquals("20261221-090507", Reports.timestampForFile(LocalDateTime.of(2026, 12, 21, 9, 5, 7)));
    }
}
