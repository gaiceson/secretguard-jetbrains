package com.ohtoson.secretguard.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Git integration (Pro): staged-change scanning and the pre-commit guard.
 * Pure Java (no IDE imports) so the same code backs the editor actions and the pre-commit CLI.
 */
public final class GitSupport {
    private GitSupport() {}

    public static final class GitResult {
        public final String stdout;
        public final String stderr;
        public final int exitCode;

        GitResult(String stdout, String stderr, int exitCode) {
            this.stdout = stdout;
            this.stderr = stderr;
            this.exitCode = exitCode;
        }
    }

    public interface GitRunner {
        GitResult run(String[] args, Path cwd) throws IOException;
    }

    public static final GitRunner DEFAULT_GIT = (args, cwd) -> {
        List<String> command = new ArrayList<>();
        command.add("git");
        for (String a : args) command.add(a);
        ProcessBuilder pb = new ProcessBuilder(command);
        if (cwd != null) pb.directory(cwd.toFile());
        Process p = pb.start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Thread tOut = new Thread(() -> drain(p.getInputStream(), out));
        Thread tErr = new Thread(() -> drain(p.getErrorStream(), err));
        tOut.start();
        tErr.start();
        int code;
        try {
            code = p.waitFor();
            tOut.join();
            tErr.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            p.destroyForcibly();
            throw new IOException("git interrupted", e);
        }
        String stdout = out.toString(StandardCharsets.UTF_8);
        String stderr = err.toString(StandardCharsets.UTF_8);
        if (code != 0) {
            throw new IOException("git " + String.join(" ", args) + " failed (" + code + "): " + stderr.trim());
        }
        return new GitResult(stdout, stderr, code);
    };

    private static void drain(InputStream in, ByteArrayOutputStream out) {
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
        } catch (IOException ignored) {
            // stream closed
        }
    }

    public static boolean isGitRepository(Path root) {
        return isGitRepository(root, DEFAULT_GIT);
    }

    public static boolean isGitRepository(Path root, GitRunner git) {
        try {
            GitResult r = git.run(new String[]{"-C", root.toString(), "rev-parse", "--is-inside-work-tree"}, null);
            return r.stdout.trim().equals("true");
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    public static Path resolveGitDir(Path root) {
        return resolveGitDir(root, DEFAULT_GIT);
    }

    public static Path resolveGitDir(Path root, GitRunner git) {
        try {
            GitResult r = git.run(new String[]{"-C", root.toString(), "rev-parse", "--git-dir"}, null);
            String dir = r.stdout.trim();
            if (dir.isEmpty()) return null;
            Path p = Path.of(dir);
            return p.isAbsolute() ? p : root.resolve(dir).normalize();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public static final class StagedFile {
        public final String path;
        public final String content;

        public StagedFile(String path, String content) {
            this.path = path;
            this.content = content;
        }
    }

    /** Lists staged (index) files with their staged content - what a commit would contain. */
    public static List<StagedFile> collectStagedFiles(Path root, GitRunner git) {
        List<StagedFile> files = new ArrayList<>();
        if (!isGitRepository(root, git)) return files;
        String listed;
        try {
            GitResult r = git.run(new String[]{"-C", root.toString(), "diff", "--cached", "--name-only", "-z",
                    "--diff-filter=ACMR"}, null);
            listed = r.stdout;
        } catch (IOException | RuntimeException e) {
            return files;
        }
        for (String relPath : listed.split("\0")) {
            if (relPath.isEmpty()) continue;
            try {
                GitResult shown = git.run(new String[]{"-C", root.toString(), "show", ":" + relPath}, null);
                files.add(new StagedFile(relPath, shown.stdout));
            } catch (IOException | RuntimeException e) {
                // File may be unreadable or a submodule entry - skip it.
            }
        }
        return files;
    }

    public static Types.StagedScanResult scanStagedChanges(Path root, Types.ScanOptions options) {
        return scanStagedChanges(root, options, DEFAULT_GIT);
    }

    public static Types.StagedScanResult scanStagedChanges(Path root, Types.ScanOptions options, GitRunner git) {
        if (options == null) options = new Types.ScanOptions();
        Path rootAbs = root.toAbsolutePath().normalize();
        Types.StagedScanResult result = new Types.StagedScanResult();
        result.root = rootAbs.toString();
        result.scannedAt = System.currentTimeMillis();
        if (!isGitRepository(rootAbs, git)) return result;

        Ignore.SecretIgnoreRules ignore = WorkspaceScanner.readSecretGuardIgnore(rootAbs);
        LinkedHashSet<String> disabled = new LinkedHashSet<>();
        if (options.disabledRuleIds != null) disabled.addAll(options.disabledRuleIds);
        disabled.addAll(ignore.disabledRuleIds);
        Types.ScanOptions scanOptions = options.copy();
        scanOptions.disabledRuleIds = new ArrayList<>(disabled);
        int maxBytes = options.maxBytes > 0 ? options.maxBytes : Config.DEFAULT_MAX_FILE_BYTES;
        scanOptions.maxBytes = maxBytes;

        List<StagedFile> staged = collectStagedFiles(rootAbs, git);
        staged.sort(Comparator.comparing(f -> f.path));

        for (StagedFile file : staged) {
            if (ignore.matcher.ignores(file.path) || ignore.matcher.ignoresDirectory(file.path)) continue;
            if (WorkspaceScanner.isBinaryPath(file.path)) continue;
            if (file.content.substring(0, Math.min(8000, file.content.length())).contains("\0")) continue;
            String text = file.content;
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
            Types.ScanResult scan = Scanner.scanText(text, scanOptions);
            Types.FileScanResult fileResult = new Types.FileScanResult();
            fileResult.path = file.path;
            fileResult.bytes = text.getBytes(StandardCharsets.UTF_8).length;
            fileResult.findings = scan.findings;
            fileResult.truncated = scan.truncated;
            result.files.add(fileResult);
            for (Types.SecretFinding finding : scan.findings) {
                result.findings.add(Types.WorkspaceFinding.of(finding, file.path));
                result.byRule.merge(finding.ruleId, 1, Integer::sum);
                if ("error".equals(finding.severity)) result.errors++;
                else warningsInc(result);
            }
        }
        result.isGitRepo = true;
        result.filesScanned = result.files.size();
        result.totalFindings = result.findings.size();
        return result;
    }

    private static void warningsInc(Types.StagedScanResult result) {
        result.warnings++;
    }

    /* ------------------------------------------------------------------ */
    /* Pre-commit hook                                                     */
    /* ------------------------------------------------------------------ */

    private static String shSingleQuote(String value) {
        return "'" + (value == null ? "" : value.replace("'", "'\\''")) + "'";
    }

    public static String buildPreCommitHookScript(String javaExecutable, String classpath) {
        String javaPath = (javaExecutable == null || javaExecutable.isEmpty()) ? "java" : javaExecutable;
        String posixJava = javaPath.replace('\\', '/');
        String posixClasspath = (classpath == null ? "" : classpath).replace('\\', '/');
        return "#!/bin/sh\n"
                + "# " + Config.HOOK_MARKER + " \u2014 installed by the SecretGuard JetBrains plugin.\n"
                + "# Scans staged Git changes for API keys, tokens and secrets and blocks the commit if any are found.\n"
                + "# Remove it with the action: SecretGuard -> Remove Pre-commit Guard (Pro)\n"
                + "# Emergency bypass: git commit --no-verify\n"
                + "JAVA_BIN=" + shSingleQuote(posixJava) + "\n"
                + "if [ ! -x \"$JAVA_BIN\" ]; then JAVA_BIN=java; fi\n"
                + "\"$JAVA_BIN\" -cp " + shSingleQuote(posixClasspath) + " " + Config.CLI_MAIN_CLASS
                + " --staged --root \"$(pwd)\"\n"
                + "exit $?\n";
    }

    public static final class HookInstallResult {
        public String status = ""; // installed | already-installed | existing-hook | no-git
        public String hookPath = "";
        public String backupPath = null;
    }

    public static HookInstallResult installPreCommitHook(Path root, String javaExecutable, String classpath) {
        return installPreCommitHook(root, javaExecutable, classpath, false, System.currentTimeMillis(), DEFAULT_GIT);
    }

    public static HookInstallResult installPreCommitHook(Path root, String javaExecutable, String classpath,
                                                         boolean force, long now, GitRunner git) {
        Path rootAbs = root.toAbsolutePath().normalize();
        Path gitDir = resolveGitDir(rootAbs, git);
        HookInstallResult result = new HookInstallResult();
        if (gitDir == null) {
            result.status = "no-git";
            return result;
        }
        Path hooksDir = gitDir.resolve("hooks");
        Path hookPath = hooksDir.resolve(Config.HOOK_FILE_NAME);
        result.hookPath = hookPath.toString();
        try {
            Files.createDirectories(hooksDir);
            String existing = null;
            if (Files.exists(hookPath)) {
                existing = Files.readString(hookPath, StandardCharsets.UTF_8);
            }
            if (existing != null) {
                if (existing.contains(Config.HOOK_MARKER)) {
                    result.status = "already-installed";
                    return result;
                }
                if (!force) {
                    result.status = "existing-hook";
                    return result;
                }
            }
            if (existing != null) {
                String stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss-SSS'Z'")
                        .withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(now));
                Path backup = hooksDir.resolve(Config.HOOK_FILE_NAME + ".secretguard-backup-" + stamp);
                Files.writeString(backup, existing, StandardCharsets.UTF_8);
                makeExecutable(backup);
                result.backupPath = backup.toString();
            }
            Files.writeString(hookPath, buildPreCommitHookScript(javaExecutable, classpath), StandardCharsets.UTF_8);
            makeExecutable(hookPath);
            result.status = "installed";
            return result;
        } catch (IOException e) {
            throw new RuntimeException("Could not install the SecretGuard pre-commit hook: " + e.getMessage(), e);
        }
    }

    private static void makeExecutable(Path path) {
        try {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwxr-xr-x"));
        } catch (UnsupportedOperationException | IOException e) {
            path.toFile().setExecutable(true, false);
        }
    }

    public static final class HookRemoveResult {
        public String status = ""; // removed | not-installed | foreign-hook | no-git
        public String hookPath = "";
    }

    public static HookRemoveResult removePreCommitHook(Path root) {
        return removePreCommitHook(root, DEFAULT_GIT);
    }

    public static HookRemoveResult removePreCommitHook(Path root, GitRunner git) {
        Path rootAbs = root.toAbsolutePath().normalize();
        Path gitDir = resolveGitDir(rootAbs, git);
        HookRemoveResult result = new HookRemoveResult();
        if (gitDir == null) {
            result.status = "no-git";
            return result;
        }
        Path hookPath = gitDir.resolve("hooks").resolve(Config.HOOK_FILE_NAME);
        result.hookPath = hookPath.toString();
        if (!Files.exists(hookPath)) {
            result.status = "not-installed";
            return result;
        }
        try {
            String existing = Files.readString(hookPath, StandardCharsets.UTF_8);
            if (!existing.contains(Config.HOOK_MARKER)) {
                result.status = "foreign-hook";
                return result;
            }
            Files.delete(hookPath);
            result.status = "removed";
            return result;
        } catch (IOException e) {
            throw new RuntimeException("Could not remove the SecretGuard pre-commit hook: " + e.getMessage(), e);
        }
    }

    public static boolean isPreCommitHookInstalled(Path root) {
        return isPreCommitHookInstalled(root, DEFAULT_GIT);
    }

    public static boolean isPreCommitHookInstalled(Path root, GitRunner git) {
        Path rootAbs = root.toAbsolutePath().normalize();
        Path gitDir = resolveGitDir(rootAbs, git);
        if (gitDir == null) return false;
        try {
            String content = Files.readString(gitDir.resolve("hooks").resolve(Config.HOOK_FILE_NAME), StandardCharsets.UTF_8);
            return content.contains(Config.HOOK_MARKER);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Reads custom regex rules from the workspace's `.vscode/settings.json`
     * (`secretguard.customRules`), so the pre-commit CLI honours the same rules as the
     * VS Code edition. Tolerates JSONC comments and trailing commas.
     */
    public static List<Types.CustomRule> readWorkspaceCustomRules(Path root) {
        try {
            Path settings = root.resolve(".vscode").resolve("settings.json");
            if (!Files.isRegularFile(settings)) return new ArrayList<>();
            String raw = Files.readString(settings, StandardCharsets.UTF_8);
            Object parsed = parseJsonc(raw);
            if (!(parsed instanceof Map<?, ?> map)) return new ArrayList<>();
            return CustomRules.parseCustomRules(map.get("secretguard.customRules"));
        } catch (IOException | RuntimeException e) {
            return new ArrayList<>();
        }
    }

    /** Minimal JSON-with-comments / trailing-comma parser for `.vscode/settings.json`. */
    public static Object parseJsonc(String text) {
        if (text == null) return null;
        StringBuilder out = new StringBuilder();
        boolean inString = false;
        boolean escape = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            char next = i + 1 < text.length() ? text.charAt(i + 1) : '\0';
            if (inString) {
                out.append(ch);
                if (escape) escape = false;
                else if (ch == '\\') escape = true;
                else if (ch == '"') inString = false;
                continue;
            }
            if (ch == '"') {
                inString = true;
                out.append(ch);
                continue;
            }
            if (ch == '/' && next == '/') {
                while (i < text.length() && text.charAt(i) != '\n') i++;
                out.append('\n');
                continue;
            }
            if (ch == '/' && next == '*') {
                i += 2;
                while (i < text.length() && !(text.charAt(i) == '*' && i + 1 < text.length() && text.charAt(i + 1) == '/')) i++;
                i++;
                continue;
            }
            out.append(ch);
        }
        String cleaned = out.toString().replaceAll(",\\s*([}\\]])", "$1");
        return MiniJson.parse(cleaned);
    }
}
