package com.ohtoson.secretguard.cli;

import com.ohtoson.secretguard.core.GitSupport;
import com.ohtoson.secretguard.core.Types;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Locale;

/**
 * SecretGuard pre-commit CLI.
 *
 * Runs outside the IDE (from the Git pre-commit hook installed by the JetBrains plugin):
 * scans the staged changes for secrets and exits non-zero when any are found.
 *
 *   java -cp secretguard.jar com.ohtoson.secretguard.cli.SecretGuardCli --staged [--root <repo>] [--quiet]
 */
public final class SecretGuardCli {
    private SecretGuardCli() {}

    public static final class Options {
        public Path root = Path.of("").toAbsolutePath();
        public boolean quiet;
        public boolean staged;
    }

    public static void main(String[] args) {
        int code = run(args, System.out, System.err, Path.of("").toAbsolutePath());
        System.exit(code);
    }

    public static Options parseArgs(String[] argv, Path cwd) {
        Options options = new Options();
        options.root = cwd == null ? Path.of("").toAbsolutePath() : cwd;
        if (argv == null) return options;
        for (int i = 0; i < argv.length; i++) {
            String arg = argv[i];
            if ("--root".equals(arg) && i + 1 < argv.length) {
                Path p = Path.of(argv[i + 1]);
                options.root = (p.isAbsolute() ? p : options.root.resolve(p)).normalize();
                i++;
            } else if ("--quiet".equals(arg)) {
                options.quiet = true;
            } else if ("--staged".equals(arg)) {
                options.staged = true;
            }
        }
        return options;
    }

    public static int run(String[] argv, PrintStream out, PrintStream err, Path cwd) {
        Options options = parseArgs(argv, cwd);

        Types.ScanOptions scanOptions = new Types.ScanOptions();
        try {
            scanOptions.customRules = GitSupport.readWorkspaceCustomRules(options.root);
        } catch (RuntimeException e) {
            scanOptions.customRules = new java.util.ArrayList<>();
        }

        Types.StagedScanResult result;
        try {
            result = GitSupport.scanStagedChanges(options.root, scanOptions);
        } catch (RuntimeException e) {
            String msg = e.getMessage() == null ? String.valueOf(e) : e.getMessage();
            err.println("SecretGuard: pre-commit scan failed: " + msg);
            return 1;
        }

        if (!result.isGitRepo) {
            err.println("SecretGuard: not a Git repository \u2014 skipping the pre-commit secret scan.");
            return 0;
        }

        if (result.totalFindings == 0) {
            if (!options.quiet) {
                out.println("SecretGuard: pre-commit scan passed (" + result.filesScanned
                        + " staged file(s), no secrets detected).");
            }
            return 0;
        }

        err.println("SecretGuard: commit blocked \u2014 " + result.totalFindings
                + " potential secret(s) found in staged changes.");
        err.println();
        for (Types.WorkspaceFinding finding : result.findings) {
            String level = "error".equals(finding.severity) ? "ERROR" : "WARN ";
            err.println("  " + finding.path + ":" + finding.line + ":" + finding.column
                    + "  [" + level + "] " + finding.ruleName + " (" + finding.ruleId + ")  " + finding.preview);
        }
        err.println();
        err.println("Fix: move the value to an environment variable or replace it with [REDACTED], then stage the change again.");
        err.println("Ignore a path or rule: add it to .secretguardignore (for example \"rule:generic-password-assignment\").");
        err.println("Emergency bypass: git commit --no-verify");
        return 1;
    }

    static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }
}
