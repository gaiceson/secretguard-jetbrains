package com.ohtoson.secretguard.core;

import com.ohtoson.secretguard.cli.SecretGuardCli;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CliTest {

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

    private static final class Run {
        int code;
        String out = "";
        String err = "";
    }

    private static Run runCli(Path cwd, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Run r = new Run();
        r.code = SecretGuardCli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8), cwd);
        r.out = out.toString(StandardCharsets.UTF_8);
        r.err = err.toString(StandardCharsets.UTF_8);
        return r;
    }

    /** Resolves the plugin jar/directory that contains the CLI class (works for file: and jar:file: URLs). */
    private static Path pluginClasspath() throws Exception {
        java.net.URL res = SecretGuardCli.class.getResource("SecretGuardCli.class");
        assertNotNull(res, "CLI class resource must be available");
        String s = res.toString();
        if (s.startsWith("jar:file:")) {
            String encoded = s.substring("jar:file:".length(), s.indexOf("!/"));
            return Path.of(java.net.URLDecoder.decode(encoded, StandardCharsets.UTF_8));
        }
        Path p = Path.of(res.toURI());
        for (int i = 0; i < 5; i++) p = p.getParent();
        return p;
    }

    @Test
    void parsesCliArguments() {
        SecretGuardCli.Options o = SecretGuardCli.parseArgs(new String[]{"--staged", "--root", "/tmp/x", "--quiet"}, Path.of("/work"));
        assertTrue(o.staged);
        assertTrue(o.quiet);
        assertEquals(Path.of("/tmp/x"), o.root);

        SecretGuardCli.Options rel = SecretGuardCli.parseArgs(new String[]{"--root", "sub"}, Path.of("/work"));
        assertEquals(Path.of("/work/sub"), rel.root);
    }

    @Test
    void skipsNonGitDirectoriesWithZeroExitCode(@TempDir Path plain) {
        Run r = runCli(plain, "--staged");
        assertEquals(0, r.code);
        assertTrue(r.err.contains("not a Git repository"));
    }

    @Test
    void passesWhenStagedChangesAreClean(@TempDir Path root) throws Exception {
        initRepo(root);
        write(root, "README.md", "# clean\n");
        git(root, "add", "README.md");
        Run r = runCli(root, "--staged");
        assertEquals(0, r.code);
        assertTrue(r.out.contains("pre-commit scan passed"));
        assertTrue(r.out.contains("1 staged file(s)"));
    }

    @Test
    void blocksCommitsWithStagedSecretsAndPrintsMaskedFindings(@TempDir Path root) throws Exception {
        initRepo(root);
        write(root, "src/app.ts", "export const key = \"" + Fixtures.openai + "\";\n");
        git(root, "add", "src/app.ts");
        Run r = runCli(root, "--staged");
        assertEquals(1, r.code);
        assertTrue(r.err.contains("commit blocked"));
        assertTrue(r.err.contains("src/app.ts:1:"));
        assertTrue(r.err.contains("openai-api-key"));
        assertTrue(r.err.contains("\u2026"), "preview must be masked");
        assertFalse(r.err.contains(Fixtures.openai), "raw secret must never be printed");
        assertTrue(r.err.contains("--no-verify"));
    }

    @Test
    void honoursIgnoreRulesAndWorkspaceCustomRules(@TempDir Path root) throws Exception {
        initRepo(root);
        write(root, ".secretguardignore", "rule:openai-api-key\n");
        write(root, "src/token.ts", "const t = \"corp_AbCdEfGhIjKlMnOpQrStUvWx\";\nconst key = \"" + Fixtures.openai + "\";\n");
        write(root, ".vscode/settings.json", "{ \"secretguard.customRules\": [ { \"name\": \"Corp token\", \"pattern\": \"corp_[A-Za-z0-9]{24}\", \"severity\": \"error\" } ] }");
        git(root, "add", "-A");
        Run r = runCli(root, "--staged");
        assertEquals(1, r.code);
        assertTrue(r.err.contains("custom:corp-token"));
        assertFalse(r.err.contains("openai-api-key"));
    }

    @Test
    void installedHookBlocksAndAllowsGitCommitsEndToEnd(@TempDir Path root) throws Exception {
        initRepo(root);
        String javaExec = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Path classes = pluginClasspath();
        GitSupport.HookInstallResult installed = GitSupport.installPreCommitHook(root, javaExec, classes.toString());
        assertEquals("installed", installed.status);

        write(root, "src/leak.ts", "const token = \"" + Fixtures.stripe + "\";\n");
        git(root, "add", "src/leak.ts");

        // git commit must be blocked by the hook (exit code != 0, message on stderr)
        List<String> cmd = new ArrayList<>(List.of("git", "-C", root.toString(), "commit", "-m", "leak"));
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = p.waitFor();
        assertNotEquals(0, code, "the pre-commit hook should block the commit: " + out);
        assertTrue(out.contains("commit blocked"), out);
        assertFalse(out.contains(Fixtures.stripe), "the hook output must not print the raw secret");

        // fix the file, stage it, and commit again: the hook passes
        write(root, "src/leak.ts", "const token = process.env.STRIPE_SECRET_KEY;\n");
        git(root, "add", "src/leak.ts");
        ProcessBuilder pb2 = new ProcessBuilder("git", "-C", root.toString(), "commit", "-m", "fixed");
        pb2.redirectErrorStream(true);
        Process p2 = pb2.start();
        String out2 = new String(p2.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, p2.waitFor(), "clean commit should pass: " + out2);
        assertTrue(out2.contains("pre-commit scan passed") || out2.contains("[main"), out2);

        assertEquals("removed", GitSupport.removePreCommitHook(root).status);
        assertFalse(GitSupport.isPreCommitHookInstalled(root));
    }
}
