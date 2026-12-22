package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GitTest {

    private static void git(Path dir, String... args) throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>();
        cmd.add("git");
        cmd.add("-C");
        cmd.add(dir.toString());
        cmd.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = p.waitFor();
        if (code != 0) throw new IOException("git " + String.join(" ", args) + " failed: " + out);
    }

    private static void initRepo(Path dir) throws IOException, InterruptedException {
        git(dir, "init", "-q", "-b", "main");
        git(dir, "config", "user.email", "tester@example.com");
        git(dir, "config", "user.name", "Tester");
        git(dir, "config", "commit.gpgsign", "false");
    }

    private static void write(Path dir, String rel, String content) throws IOException {
        Path full = dir.resolve(rel);
        Files.createDirectories(full.getParent());
        Files.writeString(full, content, StandardCharsets.UTF_8);
    }

    @Test
    void reportsNotAGitRepoForPlainFolders(@TempDir Path plainDir) {
        assertFalse(GitSupport.isGitRepository(plainDir));
        Types.StagedScanResult result = GitSupport.scanStagedChanges(plainDir, new Types.ScanOptions());
        assertFalse(result.isGitRepo);
        assertEquals(0, result.totalFindings);
        GitSupport.HookInstallResult install = GitSupport.installPreCommitHook(plainDir, "/tmp/java", "/tmp/cli.jar");
        assertEquals("no-git", install.status);
        assertEquals("", install.hookPath);
        assertEquals("no-git", GitSupport.removePreCommitHook(plainDir).status);
    }

    @Test
    void scansOnlyStagedContentNotUnstagedWorkingTreeEdits(@TempDir Path root) throws Exception {
        initRepo(root);
        write(root, "src/app.ts", "export const key = \"" + Fixtures.openai + "\";\n");
        git(root, "add", "src/app.ts");
        write(root, "src/draft.ts", "export const draft = \"" + Fixtures.stripe + "\";\n");
        write(root, "README.md", "# clean\n");
        git(root, "add", "README.md");

        List<String> stagedPaths = GitSupport.collectStagedFiles(root, GitSupport.DEFAULT_GIT).stream()
                .map(f -> f.path).sorted().toList();
        assertEquals(List.of("README.md", "src/app.ts"), stagedPaths);

        Types.StagedScanResult result = GitSupport.scanStagedChanges(root, new Types.ScanOptions());
        assertTrue(result.isGitRepo);
        assertEquals(2, result.filesScanned);
        assertEquals(1, result.totalFindings);
        assertEquals("src/app.ts", result.findings.get(0).path);
        assertEquals("openai-api-key", result.findings.get(0).ruleId);
        assertEquals("error", result.findings.get(0).severity);
        assertFalse(result.findings.stream().anyMatch(f -> f.path.equals("src/draft.ts")));
    }

    @Test
    void usesTheStagedVersionEvenWhenTheWorkingTreeWasFixedAfterwards(@TempDir Path root) throws Exception {
        initRepo(root);
        write(root, "config.ts", "export const key = \"" + Fixtures.openai + "\";\n");
        git(root, "add", "config.ts");
        write(root, "config.ts", "export const key = process.env.OPENAI_API_KEY;\n");
        Types.StagedScanResult result = GitSupport.scanStagedChanges(root, new Types.ScanOptions());
        assertEquals(1, result.totalFindings);
    }

    @Test
    void respectsSecretGuardIgnoreAndCustomRulesFromVscodeSettings(@TempDir Path root) throws Exception {
        initRepo(root);
        write(root, ".secretguardignore", "generated/\nrule:generic-password-assignment\n");
        write(root, "generated/bundle.js", "const a = \"" + Fixtures.githubPat + "\";\n");
        write(root, "src/token.ts", "const t = \"corp_AbCdEfGhIjKlMnOpQrStUvWx\";\nconst password = \"" + Fixtures.genericPassword + "\";\n");
        write(root, ".vscode/settings.json", "{\n  // comment\n  \"editor.tabSize\": 2,\n  \"secretguard.customRules\": [\n    { \"name\": \"Corp token\", \"pattern\": \"corp_[A-Za-z0-9]{24}\", \"severity\": \"error\" },\n  ],\n}\n");
        git(root, "add", "-A");

        List<Types.CustomRule> customRules = GitSupport.readWorkspaceCustomRules(root);
        assertEquals(1, customRules.size());

        Types.ScanOptions options = new Types.ScanOptions();
        options.customRules = customRules;
        Types.StagedScanResult result = GitSupport.scanStagedChanges(root, options);
        assertEquals(List.of("custom:corp-token"), result.findings.stream().map(f -> f.ruleId).toList());
        assertEquals("src/token.ts", result.findings.get(0).path);
    }

    @Test
    void returnsZeroStagedFilesOnACleanRepository(@TempDir Path root) throws Exception {
        initRepo(root);
        write(root, "a.txt", "hello\n");
        git(root, "add", "a.txt");
        git(root, "commit", "-q", "-m", "init");
        Types.StagedScanResult result = GitSupport.scanStagedChanges(root, new Types.ScanOptions());
        assertTrue(result.isGitRepo);
        assertEquals(0, result.filesScanned);
        assertEquals(0, result.totalFindings);
    }

    @Test
    void buildsAShellHookScriptThatCallsTheBundledCli() {
        String script = GitSupport.buildPreCommitHookScript("/opt/idea/jbr/bin/java", "/plugins/secretguard/lib/secretguard.jar");
        assertTrue(script.startsWith("#!/bin/sh"));
        assertTrue(script.contains("SecretGuard pre-commit guard"));
        assertTrue(script.contains("'/plugins/secretguard/lib/secretguard.jar'"));
        assertTrue(script.contains("--staged"));
        assertTrue(script.contains("exit"));
        assertTrue(script.contains(Config.CLI_MAIN_CLASS));
    }

    @Test
    void installsDetectsAndRemovesTheHook(@TempDir Path root) throws Exception {
        initRepo(root);
        Path gitDir = GitSupport.resolveGitDir(root);
        assertEquals(root.resolve(".git"), gitDir);

        String cliPath = root.resolve("dist/secretguard-cli.jar").toString();
        GitSupport.HookInstallResult installed = GitSupport.installPreCommitHook(root, "/tmp/java", cliPath);
        assertEquals("installed", installed.status);
        assertEquals(root.resolve(".git/hooks/pre-commit").toString(), installed.hookPath);
        String content = Files.readString(Path.of(installed.hookPath));
        assertTrue(content.contains("SecretGuard pre-commit guard"));
        assertTrue(content.contains(cliPath));
        Set<PosixFilePermission> perms = Files.getPosixFilePermissions(Path.of(installed.hookPath));
        assertTrue(perms.contains(PosixFilePermission.OWNER_EXECUTE));
        assertTrue(GitSupport.isPreCommitHookInstalled(root));

        assertEquals("already-installed", GitSupport.installPreCommitHook(root, "/tmp/java", cliPath).status);

        assertEquals("removed", GitSupport.removePreCommitHook(root).status);
        assertFalse(GitSupport.isPreCommitHookInstalled(root));
        assertEquals("not-installed", GitSupport.removePreCommitHook(root).status);
    }

    @Test
    void neverOverwritesAForeignHookWithoutForceAndBacksItUpWhenForced(@TempDir Path root) throws Exception {
        initRepo(root);
        Path hookPath = root.resolve(".git/hooks/pre-commit");
        Files.createDirectories(hookPath.getParent());
        String foreign = "#!/bin/sh\necho foreign hook\n";
        Files.writeString(hookPath, foreign);

        GitSupport.HookInstallResult blocked = GitSupport.installPreCommitHook(root, "/tmp/java", "/cli.jar");
        assertEquals("existing-hook", blocked.status);
        assertEquals(foreign, Files.readString(hookPath));

        long now = 1797854400000L; // 2026-12-21T12:00:00Z
        GitSupport.HookInstallResult forced = GitSupport.installPreCommitHook(root, "/tmp/java", "/cli.jar", true, now, GitSupport.DEFAULT_GIT);
        assertEquals("installed", forced.status);
        assertNotNull(forced.backupPath);
        assertEquals(foreign, Files.readString(Path.of(forced.backupPath)));
        assertTrue(Files.readString(hookPath).contains("SecretGuard pre-commit guard"));
    }

    @Test
    void refusesToRemoveAForeignHook(@TempDir Path root) throws Exception {
        initRepo(root);
        Path hookPath = root.resolve(".git/hooks/pre-commit");
        Files.createDirectories(hookPath.getParent());
        Files.writeString(hookPath, "#!/bin/sh\necho foreign hook\n");
        assertEquals("foreign-hook", GitSupport.removePreCommitHook(root).status);
        assertTrue(Files.readString(hookPath).contains("foreign hook"));
    }

    @Test
    void parsesJsoncWithCommentsAndTrailingCommas(@TempDir Path dir) {
        String text = "{\n  // line comment\n  \"url\": \"https://example.com/a//b\",\n  /* block */\n  \"list\": [1, 2,],\n}";
        Object parsed = GitSupport.parseJsonc(text);
        assertInstanceOf(Map.class, parsed);
        Map<?, ?> map = (Map<?, ?>) parsed;
        assertEquals("https://example.com/a//b", map.get("url"));
        assertEquals(List.of(1.0, 2.0), map.get("list"));
    }

    @Test
    void returnsEmptyCustomRulesForMissingOrInvalidSettings(@TempDir Path dir) throws IOException {
        assertTrue(GitSupport.readWorkspaceCustomRules(dir).isEmpty());
        write(dir, ".vscode/settings.json", "{ not json ]");
        assertTrue(GitSupport.readWorkspaceCustomRules(dir).isEmpty());
    }

    @Test
    void sortsStagedFilesByPath(@TempDir Path root) throws Exception {
        initRepo(root);
        write(root, "b.txt", "b\n");
        write(root, "a.txt", "a\n");
        git(root, "add", "a.txt", "b.txt");
        List<String> paths = GitSupport.collectStagedFiles(root, GitSupport.DEFAULT_GIT).stream().map(f -> f.path).sorted(Comparator.naturalOrder()).toList();
        assertEquals(List.of("a.txt", "b.txt"), paths);
    }
}
