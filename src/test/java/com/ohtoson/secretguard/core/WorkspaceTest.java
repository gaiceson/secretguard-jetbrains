package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceTest {

    private static void write(Path root, String rel, byte[] content) throws IOException {
        Path full = root.resolve(rel);
        Files.createDirectories(full.getParent());
        Files.write(full, content);
    }

    private static void write(Path root, String rel, String content) throws IOException {
        write(root, rel, content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void scansTextFilesAppliesIgnoreAndSkipsNoise(@TempDir Path root) throws IOException {
        write(root, ".secretguardignore", String.join("\n", "# project ignore", "dist/", "*.log", "rule:generic-password-assignment"));
        write(root, "src/config.ts", "export const key = \"" + Fixtures.openai + "\";\nexport const pw = { password: \"" + Fixtures.genericPassword + "\" };\n");
        write(root, "src/clean.ts", "export const ok = 1;\n");
        write(root, ".env", "STRIPE_SECRET_KEY=" + Fixtures.stripe + "\n");
        write(root, "dist/bundle.js", "const leaked = \"" + Fixtures.githubPat + "\";\n");
        write(root, "debug.log", "token = \"" + Fixtures.githubOauth + "\"\n");
        write(root, "node_modules/pkg/index.js", "const x = \"" + Fixtures.googleAi + "\";\n");
        write(root, "package-lock.json", "{\"x\": \"" + Fixtures.gitlab + "\"}\n");
        write(root, "assets/logo.png", new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x00, 0x01});
        write(root, "notes/nul.txt", "abc\u0000def".getBytes(StandardCharsets.UTF_8));

        Types.WorkspaceScanResult result = WorkspaceScanner.scanWorkspace(root);
        List<String> scannedPaths = result.files.stream().map(f -> f.path).toList();
        assertEquals(List.of(".env", ".secretguardignore", "src/clean.ts", "src/config.ts"), scannedPaths);

        List<String> paths = result.findings.stream().map(f -> f.path).toList();
        assertTrue(paths.contains("src/config.ts"));
        assertTrue(paths.contains(".env"));
        assertFalse(paths.contains("dist/bundle.js"));
        assertFalse(paths.contains("debug.log"));
        assertFalse(paths.contains("node_modules/pkg/index.js"));
        assertFalse(paths.contains("package-lock.json"));

        // rule:generic-password-assignment disabled via .secretguardignore
        assertNull(result.byRule.get("generic-password-assignment"));
        assertEquals(1, result.byRule.get("openai-api-key"));
        assertEquals(1, result.byRule.get("stripe-secret-key"));

        assertTrue(result.skippedReasons.getOrDefault("ignored", 0) >= 2);
        assertTrue(result.skippedReasons.getOrDefault("default_dir", 0) >= 1);
        assertTrue(result.skippedReasons.getOrDefault("lockfile", 0) >= 1);
        assertTrue(result.skippedReasons.getOrDefault("binary", 0) >= 2);
    }

    @Test
    void respectsMaxFileBytesAndRecordsSkippedReasons(@TempDir Path root) throws IOException {
        write(root, "big.txt", "a".repeat(2000));
        write(root, "small.ts", "const key = \"" + Fixtures.googleAi + "\";\n");
        Types.ScanOptions options = new Types.ScanOptions();
        options.maxBytes = 500;
        Types.WorkspaceScanResult result = WorkspaceScanner.scanWorkspace(root, options);
        assertEquals(List.of("small.ts"), result.files.stream().map(f -> f.path).toList());
        assertEquals(1, result.skippedReasons.get("too_large"));
        assertEquals(1, result.totalFindings);
    }

    @Test
    void returnsCorrectLineColumnMetadataAndErrorWarningCounts(@TempDir Path root) throws IOException {
        write(root, "src/a.ts", "// x\n// y\nconst key = \"" + Fixtures.stripe + "\";\nconst pw = \"Tr0ub4dor&3xK\";\nconst password = \"Tr0ub4dor&3xK\";\n");
        Types.WorkspaceScanResult result = WorkspaceScanner.scanWorkspace(root);
        Types.WorkspaceFinding stripe = result.findings.stream().filter(f -> f.ruleId.equals("stripe-secret-key")).findFirst().orElseThrow();
        assertEquals("src/a.ts", stripe.path);
        assertEquals(3, stripe.line);
        assertEquals(14, stripe.column);
        assertEquals("error", stripe.severity);
        assertEquals(1, result.errors);
        assertTrue(result.warnings >= 1);
    }

    @Test
    void supportsCustomRulesAndDisablingThem(@TempDir Path root) throws IOException {
        write(root, "src/token.ts", "const t = \"corp_AbCdEfGhIjKlMnOpQrStUvWx\";\n");
        Types.ScanOptions enabledOptions = new Types.ScanOptions();
        enabledOptions.customRules = List.of(new Types.CustomRule("Corp token", "corp_[A-Za-z0-9]{24}", "error"));
        Types.WorkspaceScanResult enabled = WorkspaceScanner.scanWorkspace(root, enabledOptions);
        assertEquals(List.of("custom:corp-token"), enabled.findings.stream().map(f -> f.ruleId).toList());

        Types.ScanOptions disabledOptions = enabledOptions.copy();
        disabledOptions.disabledRuleIds = List.of("custom:corp-token");
        Types.WorkspaceScanResult disabled = WorkspaceScanner.scanWorkspace(root, disabledOptions);
        assertTrue(disabled.findings.isEmpty());
    }

    @Test
    void returnsEmptyResultForMissingDirectory(@TempDir Path root) {
        Types.WorkspaceScanResult missing = WorkspaceScanner.scanWorkspace(root.resolve("does-not-exist"));
        assertEquals(0, missing.filesScanned);
        assertEquals(1, missing.filesSkipped);
        assertEquals(1, missing.skippedReasons.get("unreadable"));
    }

    @Test
    void detectsBinaryPathsByExtension() {
        assertTrue(WorkspaceScanner.isBinaryPath("assets/logo.PNG"));
        assertTrue(WorkspaceScanner.isBinaryPath("dist/archive.vsix"));
        assertFalse(WorkspaceScanner.isBinaryPath("src/index.ts"));
        assertFalse(WorkspaceScanner.isBinaryPath(".env"));
    }

    @Test
    void readsSecretGuardIgnoreOrReturnsEmptyRuleSet(@TempDir Path root) throws IOException {
        assertEquals(0, WorkspaceScanner.readSecretGuardIgnore(root).patternCount);
        write(root, ".secretguardignore", "dist/\n");
        Ignore.SecretIgnoreRules parsed = WorkspaceScanner.readSecretGuardIgnore(root);
        assertEquals(1, parsed.patternCount);
        assertTrue(parsed.matcher.ignores("dist/x.js"));
    }
}
