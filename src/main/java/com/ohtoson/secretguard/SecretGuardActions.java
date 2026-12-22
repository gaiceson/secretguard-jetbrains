package com.ohtoson.secretguard;

import com.intellij.ide.BrowserUtil;
import com.intellij.notification.Notification;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.InputValidator;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDocumentManager;
import com.ohtoson.secretguard.cli.SecretGuardCli;
import com.ohtoson.secretguard.core.Config;
import com.ohtoson.secretguard.core.CustomRules;
import com.ohtoson.secretguard.core.EnvExample;
import com.ohtoson.secretguard.core.GitSupport;
import com.ohtoson.secretguard.core.Ignore;
import com.ohtoson.secretguard.core.LicenseLogic;
import com.ohtoson.secretguard.core.Redactor;
import com.ohtoson.secretguard.core.Reports;
import com.ohtoson.secretguard.core.Scanner;
import com.ohtoson.secretguard.core.Types;
import com.ohtoson.secretguard.core.WorkspaceScanner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Shared orchestration for SecretGuard actions: scan -> notify / dialog / fix. */
public final class SecretGuardActions {
    private SecretGuardActions() {}

    public static final String NOTIFICATION_GROUP = "SecretGuard";

    /* ------------------------------------------------------------------ */
    /* Settings / license helpers                                          */
    /* ------------------------------------------------------------------ */

    public static boolean isPro() {
        return SecretGuardLicenseService.getInstance().isPro();
    }

    @Nullable
    public static Path projectRoot(@Nullable Project project) {
        if (project == null) return null;
        String base = project.getBasePath();
        if (base == null || base.isEmpty()) return null;
        return Path.of(base);
    }

    /** Builds scan options from settings (custom rules only when Pro, ignore rules from .secretguardignore). */
    public static Types.ScanOptions optionsFor(@Nullable Project project, boolean applyIgnore) {
        SecretGuardSettingsService.State s = SecretGuardSettingsService.getInstance().copyState();
        Types.ScanOptions o = new Types.ScanOptions();
        o.enableEntropy = s.entropyDetection;
        o.entropyThreshold = s.entropyThreshold;
        o.maxBytes = s.maxFileSizeKB * 1024;
        o.customRules = isPro() ? CustomRules.fromJson(s.customRulesJson) : new ArrayList<>();
        if (applyIgnore) {
            Path root = projectRoot(project);
            if (root != null) {
                Ignore.SecretIgnoreRules ignore = WorkspaceScanner.readSecretGuardIgnore(root);
                o.disabledRuleIds = new ArrayList<>(ignore.disabledRuleIds);
            }
        }
        return o;
    }

    /** Directory / jar that contains the plugin classes (used by the pre-commit hook classpath). */
    public static String pluginClasspath() {
        try {
            URL loc = SecretGuardCli.class.getProtectionDomain().getCodeSource().getLocation();
            if (loc != null) return Path.of(loc.toURI()).toString();
        } catch (Exception ignored) {
            // fall through to the resource-based lookup
        }
        try {
            URL res = SecretGuardCli.class.getResource("SecretGuardCli.class");
            if (res != null) {
                String s = res.toString();
                if (s.startsWith("jar:file:")) {
                    String encoded = s.substring("jar:file:".length(), s.indexOf("!/"));
                    return Path.of(java.net.URLDecoder.decode(encoded, StandardCharsets.UTF_8)).toString();
                }
                if (s.startsWith("file:")) {
                    Path p = Path.of(res.toURI());
                    for (int i = 0; i < 5 && p != null; i++) p = p.getParent();
                    if (p != null) return p.toString();
                }
            }
        } catch (Exception ignored) {
            // no classpath available
        }
        return "";
    }

    public static String javaExecutable() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }


    /** Non-deprecated choose dialog (wraps Messages.showDialog). */
    public static int chooseDialog(@Nullable Project project, String message, String title,
                                   javax.swing.Icon icon, String[] options, String defaultOption) {
        int idx = 0;
        if (defaultOption != null) {
            for (int i = 0; i < options.length; i++) {
                if (options[i].equals(defaultOption)) { idx = i; break; }
            }
        }
        return Messages.showDialog(project, message, title, options, idx, icon);
    }

    /* ------------------------------------------------------------------ */
    /* Notifications                                                       */
    /* ------------------------------------------------------------------ */

    @NotNull
    public static Notification notification(String title, String content, NotificationType type,
                                            @Nullable Project project, NotificationAction... actions) {
        Notification notification = NotificationGroupManager.getInstance()
                .getNotificationGroup(NOTIFICATION_GROUP)
                .createNotification(title, content, type);
        for (NotificationAction action : actions) {
            if (action != null) notification.addAction(action);
        }
        notification.notify(project);
        return notification;
    }

    public static NotificationAction showFindingsAction(String title, String header, List<Types.WorkspaceFinding> findings) {
        return new NotificationAction("Show Findings") {
            @Override
            public void actionPerformed(@NotNull AnActionEvent e, @NotNull Notification notification) {
                Project project = e.getProject();
                showFindings(project, title, header, findings);
            }
        };
    }

    public static void showFindings(@Nullable Project project, String title, String header, List<Types.WorkspaceFinding> findings) {
        if (project == null || project.isDisposed()) return;
        ApplicationManager.getApplication().invokeLater(() -> {
            if (project.isDisposed()) return;
            new FindingsDialog(project, title, header, findings).show();
        });
    }

    public static boolean ensurePro(@Nullable Project project, String featureLabel) {
        if (isPro()) return true;
        String message = featureLabel + " is a SecretGuard Pro feature (" + Config.PRO_PRICE_LABEL + ").";
        String[] options = {"Get Pro \u2014 $19 (open Gumroad)", "Enter License Key...", "Cancel"};
        int choice = chooseDialog(project, message, "SecretGuard Pro",
                Messages.getQuestionIcon(), options, options[0]);
        if (choice == 0) {
            openGumroad();
        } else if (choice == 1) {
            LicenseUi.promptActivate(project, null);
        }
        return false;
    }

    public static void openGumroad() {
        BrowserUtil.browse(Config.GUMROAD_PRODUCT_URL);
    }

    /* ------------------------------------------------------------------ */
    /* Free: current file / open tabs / fix all                            */
    /* ------------------------------------------------------------------ */

    private static String relativePath(@Nullable Project project, @Nullable VirtualFile vf) {
        if (project == null || vf == null || !vf.isInLocalFileSystem()) return null;
        Path root = projectRoot(project);
        if (root == null) return null;
        try {
            Path fp = vf.toNioPath();
            if (fp.startsWith(root)) {
                return root.relativize(fp).toString().replace('\\', '/');
            }
        } catch (Exception ignored) {
            // non-local file
        }
        return null;
    }

    public static void scanCurrentFile(@NotNull Project project) {
        Editor editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
        if (editor == null) {
            notification("SecretGuard", "Open a file in the editor first.", NotificationType.WARNING, project);
            return;
        }
        Document doc = editor.getDocument();
        VirtualFile vf = FileDocumentManager.getInstance().getFile(doc);
        String name = vf != null ? vf.getName() : "untitled";
        Path root = projectRoot(project);
        String rel = relativePath(project, vf);
        if (root != null && rel != null) {
            Ignore.SecretIgnoreRules ignore = WorkspaceScanner.readSecretGuardIgnore(root);
            if (ignore.matcher.ignores(rel) || ignore.matcher.ignoresDirectory(rel)) {
                notification("SecretGuard", "Excluded by .secretguardignore: " + rel, NotificationType.INFORMATION, project);
                return;
            }
        }
        Types.ScanResult result = Scanner.scanText(doc.getText(), optionsFor(project, true));
        if (result.findings.isEmpty()) {
            notification("SecretGuard", "No secrets found in " + name + ".", NotificationType.INFORMATION, project);
            return;
        }
        int n = result.findings.size();
        String msg = n + " potential secret" + (n == 1 ? "" : "s") + " found in " + name
                + ". Use the inspection Quick Fix (Alt+Enter) or 'Fix All Issues in Current File' to redact "
                + (n == 1 ? "it" : "them") + ".";
        List<Types.WorkspaceFinding> list = new ArrayList<>();
        for (Types.SecretFinding f : result.findings) list.add(Types.WorkspaceFinding.of(f, name));
        String header = "SecretGuard \u2014 " + name + ": " + n + " potential secret" + (n == 1 ? "" : "s")
                + " (" + result.errors + " error" + (result.errors == 1 ? "" : "s") + ", "
                + result.warnings + " warning" + (result.warnings == 1 ? "" : "s") + ")";
        notification("SecretGuard \u2014 " + n + " potential secret" + (n == 1 ? "" : "s") + " in " + name,
                msg, NotificationType.WARNING, project, showFindingsAction("SecretGuard \u2014 " + name, header, list));
    }

    public static void scanOpenTabs(@NotNull Project project) {
        VirtualFile[] open = FileEditorManager.getInstance(project).getOpenFiles();
        Types.ScanOptions options = optionsFor(project, true);
        int tabs = 0;
        int total = 0;
        List<String> affected = new ArrayList<>();
        Path root = projectRoot(project);
        Ignore.SecretIgnoreRules ignore = root == null ? Ignore.EMPTY_IGNORE_RULES : WorkspaceScanner.readSecretGuardIgnore(root);
        for (VirtualFile vf : open) {
            if (vf == null || vf.isDirectory()) continue;
            String rel = relativePath(project, vf);
            if (rel != null && (ignore.matcher.ignores(rel) || ignore.matcher.ignoresDirectory(rel))) continue;
            String text;
            try {
                Document cached = FileDocumentManager.getInstance().getCachedDocument(vf);
                text = cached != null ? cached.getText() : VfsUtilCore.loadText(vf);
            } catch (Exception e) {
                continue;
            }
            tabs++;
            Types.ScanResult result = Scanner.scanText(text, options);
            if (!result.findings.isEmpty()) {
                total += result.findings.size();
                affected.add(vf.getName() + " (" + result.findings.size() + ")");
            }
        }
        if (tabs == 0) {
            notification("SecretGuard", "No open file tabs to scan.", NotificationType.INFORMATION, project);
        } else if (total == 0) {
            notification("SecretGuard", "Scanned " + tabs + " open tab" + (tabs == 1 ? "" : "s") + " \u2014 no secrets found.",
                    NotificationType.INFORMATION, project);
        } else {
            notification("SecretGuard \u2014 " + total + " potential secret" + (total == 1 ? "" : "s") + " in open tabs",
                    total + " potential secret" + (total == 1 ? "" : "s") + " found in " + affected.size() + " of " + tabs
                            + " open tab" + (tabs == 1 ? "" : "s") + " (" + String.join(", ", affected) + ").",
                    NotificationType.WARNING, project);
        }
    }

    public static void fixAllInFile(@NotNull Project project) {
        Editor editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
        if (editor == null) {
            notification("SecretGuard", "Open a file in the editor first.", NotificationType.WARNING, project);
            return;
        }
        Document doc = editor.getDocument();
        VirtualFile vf = FileDocumentManager.getInstance().getFile(doc);
        String name = vf != null ? vf.getName() : "untitled";
        String text = doc.getText();
        Types.ScanResult result = Scanner.scanText(text, optionsFor(project, true));
        if (result.findings.isEmpty()) {
            notification("SecretGuard", "No secrets to fix in the active file.", NotificationType.INFORMATION, project);
            return;
        }
        int n = result.findings.size();
        String[] labels = {"Replace all with [REDACTED]", "Replace all with process.env references"};
        int choice = chooseDialog(project,
                n + " secret" + (n == 1 ? "" : "s") + " in this file. Choose how to replace them:",
                "SecretGuard \u2014 Fix All Issues", Messages.getQuestionIcon(), labels, labels[0]);
        if (choice < 0) return;
        String style = choice == 0 ? Redactor.STYLE_REDACTED : Redactor.STYLE_ENV;
        String newText = Redactor.applyRedactions(text, result.findings, style, f -> f.suggestedEnv);
        WriteCommandAction.runWriteCommandAction(project, "SecretGuard: Fix All Issues", null, () -> {
            doc.setText(newText);
            PsiDocumentManager.getInstance(project).commitDocument(doc);
        });
        notification("SecretGuard", "Replaced " + n + " secret" + (n == 1 ? "" : "s") + " in " + name + ".",
                NotificationType.INFORMATION, project);
    }

    /* ------------------------------------------------------------------ */
    /* Pro: workspace / staged scans                                       */
    /* ------------------------------------------------------------------ */

    public static void scanWorkspace(@NotNull Project project) {
        if (!ensurePro(project, "Workspace-wide scan")) return;
        Path root = projectRoot(project);
        if (root == null) {
            notification("SecretGuard", "Open a workspace folder first.", NotificationType.WARNING, project);
            return;
        }
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            Types.WorkspaceScanResult result;
            try {
                result = WorkspaceScanner.scanWorkspace(root, optionsFor(project, true));
            } catch (ProcessCanceledException e) {
                return;
            } catch (Throwable t) {
                ApplicationManager.getApplication().invokeLater(() ->
                        notification("SecretGuard", "Workspace scan failed: " + t.getMessage(), NotificationType.ERROR, project));
                return;
            }
            ApplicationManager.getApplication().invokeLater(() -> {
                if (project.isDisposed()) return;
                if (result.totalFindings == 0) {
                    notification("SecretGuard", "Workspace scan complete \u2014 no secrets found in "
                            + result.filesScanned + " file" + (result.filesScanned == 1 ? "" : "s") + ".",
                            NotificationType.INFORMATION, project);
                    return;
                }
                long filesWithFindings = result.files.stream().filter(f -> !f.findings.isEmpty()).count();
                String header = "Workspace scan \u2014 " + result.totalFindings + " potential secret"
                        + (result.totalFindings == 1 ? "" : "s") + " in " + filesWithFindings + " of "
                        + result.filesScanned + " file" + (result.filesScanned == 1 ? "" : "s")
                        + " scanned (" + result.errors + " error" + (result.errors == 1 ? "" : "s") + ", "
                        + result.warnings + " warning" + (result.warnings == 1 ? "" : "s") + ")";
                NotificationAction exportAction = new NotificationAction("Export Audit Report") {
                    @Override
                    public void actionPerformed(@NotNull AnActionEvent e, @NotNull Notification notification) {
                        exportReport(project);
                    }
                };
                notification("SecretGuard \u2014 workspace scan",
                        "Workspace scan found " + result.totalFindings + " potential secret"
                                + (result.totalFindings == 1 ? "" : "s") + " in " + filesWithFindings + " of "
                                + result.filesScanned + " file" + (result.filesScanned == 1 ? "" : "s")
                                + " scanned. Review the findings or export an audit report.",
                        NotificationType.WARNING, project,
                        showFindingsAction("SecretGuard \u2014 Workspace Scan", header, result.findings), exportAction);
                new FindingsDialog(project, "SecretGuard \u2014 Workspace Scan", header, result.findings).show();
            });
        });
    }

    public static void scanStaged(@NotNull Project project) {
        if (!ensurePro(project, "Git staged-changes scan")) return;
        Path root = projectRoot(project);
        if (root == null) {
            notification("SecretGuard", "Open a workspace folder first.", NotificationType.WARNING, project);
            return;
        }
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            Types.StagedScanResult result = GitSupport.scanStagedChanges(root, optionsFor(project, true));
            boolean hookInstalled = GitSupport.isPreCommitHookInstalled(root);
            ApplicationManager.getApplication().invokeLater(() -> {
                if (project.isDisposed()) return;
                if (!result.isGitRepo) {
                    notification("SecretGuard", "This workspace is not a Git repository.", NotificationType.WARNING, project);
                    return;
                }
                if (result.filesScanned == 0) {
                    notification("SecretGuard", "No staged changes to scan.", NotificationType.INFORMATION, project);
                    return;
                }
                if (result.totalFindings == 0) {
                    notification("SecretGuard", "Staged scan passed \u2014 " + result.filesScanned + " staged file"
                            + (result.filesScanned == 1 ? "" : "s") + ", no secrets detected.",
                            NotificationType.INFORMATION, project);
                    return;
                }
                List<String> first = new ArrayList<>();
                for (int i = 0; i < Math.min(3, result.findings.size()); i++) {
                    Types.WorkspaceFinding f = result.findings.get(i);
                    first.add(f.path + ":" + f.line);
                }
                String where = String.join(", ", first) + (result.findings.size() > 3 ? ", \u2026" : "");
                String header = "Staged changes \u2014 " + result.totalFindings + " potential secret"
                        + (result.totalFindings == 1 ? "" : "s") + " in " + result.filesScanned + " staged file"
                        + (result.filesScanned == 1 ? "" : "s");
                NotificationAction installAction = hookInstalled ? null : new NotificationAction("Install Pre-commit Guard") {
                    @Override
                    public void actionPerformed(@NotNull AnActionEvent e, @NotNull Notification notification) {
                        installGitHook(project);
                    }
                };
                notification("SecretGuard \u2014 staged scan",
                        result.totalFindings + " potential secret" + (result.totalFindings == 1 ? "" : "s")
                                + " found in staged changes (" + where + "). Fix before committing.",
                        NotificationType.WARNING, project,
                        showFindingsAction("SecretGuard \u2014 Staged Changes", header, result.findings), installAction);
                new FindingsDialog(project, "SecretGuard \u2014 Staged Changes", header, result.findings).show();
            });
        });
    }

    /* ------------------------------------------------------------------ */
    /* Pro: pre-commit guard                                               */
    /* ------------------------------------------------------------------ */

    public static void installGitHook(@NotNull Project project) {
        if (!ensurePro(project, "Pre-commit secret guard")) return;
        Path root = projectRoot(project);
        if (root == null) {
            notification("SecretGuard", "Open a workspace folder first.", NotificationType.WARNING, project);
            return;
        }
        if (!GitSupport.isGitRepository(root)) {
            notification("SecretGuard", "This workspace is not a Git repository.", NotificationType.WARNING, project);
            return;
        }
        String javaExec = javaExecutable();
        String classpath = pluginClasspath();
        GitSupport.HookInstallResult result;
        try {
            result = GitSupport.installPreCommitHook(root, javaExec, classpath);
        } catch (RuntimeException ex) {
            notification("SecretGuard", ex.getMessage(), NotificationType.ERROR, project);
            return;
        }
        if ("existing-hook".equals(result.status)) {
            int answer = Messages.showYesNoDialog(project,
                    "A different pre-commit hook already exists at " + result.hookPath
                            + ". SecretGuard will not overwrite it without your permission.\n\nBack up the existing hook and replace it?",
                    "SecretGuard \u2014 Pre-commit Guard", Messages.getQuestionIcon());
            if (answer != Messages.YES) return;
            try {
                result = GitSupport.installPreCommitHook(root, javaExec, classpath, true, System.currentTimeMillis(), GitSupport.DEFAULT_GIT);
            } catch (RuntimeException ex) {
                notification("SecretGuard", ex.getMessage(), NotificationType.ERROR, project);
                return;
            }
        }
        if ("installed".equals(result.status)) {
            notification("SecretGuard", "Pre-commit guard installed (" + result.hookPath + "). Commits containing secrets will be blocked."
                    + (result.backupPath != null ? " The previous hook was backed up to " + result.backupPath + "." : ""),
                    NotificationType.INFORMATION, project);
        } else if ("already-installed".equals(result.status)) {
            notification("SecretGuard", "The pre-commit guard is already installed.", NotificationType.INFORMATION, project);
        } else if ("no-git".equals(result.status)) {
            notification("SecretGuard", "This workspace is not a Git repository.", NotificationType.WARNING, project);
        }
    }

    public static void removeGitHook(@NotNull Project project) {
        if (!ensurePro(project, "Pre-commit secret guard")) return;
        Path root = projectRoot(project);
        if (root == null) {
            notification("SecretGuard", "Open a workspace folder first.", NotificationType.WARNING, project);
            return;
        }
        GitSupport.HookRemoveResult result;
        try {
            result = GitSupport.removePreCommitHook(root);
        } catch (RuntimeException ex) {
            notification("SecretGuard", ex.getMessage(), NotificationType.ERROR, project);
            return;
        }
        switch (result.status) {
            case "removed" -> notification("SecretGuard", "Pre-commit guard removed (" + result.hookPath + ").", NotificationType.INFORMATION, project);
            case "not-installed" -> notification("SecretGuard", "No SecretGuard pre-commit guard is installed.", NotificationType.INFORMATION, project);
            case "foreign-hook" -> notification("SecretGuard", "The existing pre-commit hook was not installed by SecretGuard, so it was left untouched.", NotificationType.WARNING, project);
            default -> notification("SecretGuard", "This workspace is not a Git repository.", NotificationType.WARNING, project);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Pro: .secretguardignore                                             */
    /* ------------------------------------------------------------------ */

    public static void editIgnoreFile(@NotNull Project project) {
        if (!ensurePro(project, ".secretguardignore management")) return;
        Path root = projectRoot(project);
        if (root == null) {
            notification("SecretGuard", "Open a workspace folder first.", NotificationType.WARNING, project);
            return;
        }
        Path ignorePath = root.resolve(Config.IGNORE_FILE_NAME);
        boolean created = false;
        try {
            if (!Files.exists(ignorePath)) {
                Files.writeString(ignorePath, Config.DEFAULT_IGNORE_TEMPLATE, StandardCharsets.UTF_8);
                created = true;
            }
        } catch (IOException e) {
            notification("SecretGuard", "Could not write " + Config.IGNORE_FILE_NAME + ": " + e.getMessage(), NotificationType.ERROR, project);
            return;
        }
        openFileInEditor(project, ignorePath);
        notification("SecretGuard", created
                        ? "Created " + Config.IGNORE_FILE_NAME + ". Add gitignore-style paths or \"rule:<rule-id>\" lines to tune scanning."
                        : "Opened " + Config.IGNORE_FILE_NAME + ".",
                NotificationType.INFORMATION, project);
    }

    public static void openFileInEditor(@NotNull Project project, Path path) {
        LocalFileSystem fs = LocalFileSystem.getInstance();
        VirtualFile vf = fs.refreshAndFindFileByNioFile(path);
        if (vf == null) {
            vf = fs.refreshAndFindFileByNioFile(path.toAbsolutePath().normalize());
        }
        if (vf != null) {
            new OpenFileDescriptor(project, vf).navigate(true);
            FileEditorManager.getInstance(project).openFile(vf, true);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Pro: custom regex rules                                             */
    /* ------------------------------------------------------------------ */

    public static List<Types.CustomRule> currentCustomRules() {
        return CustomRules.fromJson(SecretGuardSettingsService.getInstance().copyState().customRulesJson);
    }

    public static void saveCustomRules(@NotNull Project project, List<Types.CustomRule> rules) {
        SecretGuardSettingsService.getInstance().setCustomRulesJson(CustomRules.toJson(rules));
        notification("SecretGuard", "Saved custom rules. " + rules.size() + " custom rule" + (rules.size() == 1 ? "" : "s") + " active.",
                NotificationType.INFORMATION, project);
    }

    public static void manageCustomRules(@NotNull Project project) {
        if (!ensurePro(project, "Custom regex rules")) return;
        List<Types.CustomRule> current = currentCustomRules();
        String[] options = {
                "Add Custom Rule...",
                "List Custom Rules (" + current.size() + ")",
                "Remove Custom Rule..."
        };
        int choice = chooseDialog(project,
                "Add, list or remove custom secret patterns (Pro). Custom rules match the whole matched text and appear as custom:<rule-name>.",
                "SecretGuard \u2014 Custom Regex Rules (Pro)", Messages.getQuestionIcon(), options, options[0]);
        if (choice < 0) return;
        if (choice == 0) {
            addCustomRuleFlow(project, current);
        } else if (choice == 1) {
            if (current.isEmpty()) {
                Messages.showInfoMessage(project, "No custom rules defined yet.", "SecretGuard \u2014 Custom Rules");
                return;
            }
            StringBuilder sb = new StringBuilder("SecretGuard custom rules (" + current.size() + "):\n\n");
            for (Types.CustomRule r : current) {
                sb.append("\u2022 ").append(r.name).append(" [").append(r.severity == null ? "warning" : r.severity)
                        .append("] \u2014 ").append(r.pattern).append('\n');
            }
            Messages.showInfoMessage(project, sb.toString(), "SecretGuard \u2014 Custom Rules");
        } else {
            if (current.isEmpty()) {
                Messages.showInfoMessage(project, "No custom rules to remove.", "SecretGuard \u2014 Custom Rules");
                return;
            }
            String[] names = current.stream().map(r -> r.name + " [" + r.severity + "]").toArray(String[]::new);
            int pick = chooseDialog(project, "Choose the custom rule to remove:", "SecretGuard \u2014 Remove Custom Rule",
                    Messages.getQuestionIcon(), names, names[0]);
            if (pick < 0 || pick >= current.size()) return;
            String removedName = current.get(pick).name;
            List<Types.CustomRule> next = new ArrayList<>();
            for (Types.CustomRule r : current) {
                if (!r.name.equals(removedName)) next.add(r);
            }
            SecretGuardSettingsService.getInstance().setCustomRulesJson(CustomRules.toJson(next));
            notification("SecretGuard", "Removed custom rule \"" + removedName + "\".", NotificationType.INFORMATION, project);
        }
    }

    private static void addCustomRuleFlow(@NotNull Project project, List<Types.CustomRule> existing) {
        String name = Messages.showInputDialog(project,
                "Rule name shown in diagnostics and reports (for example: Internal service token):",
                "SecretGuard \u2014 Add Custom Rule (1/3)", Messages.getQuestionIcon());
        if (name == null || name.trim().isEmpty()) return;

        InputValidator validator = new InputValidator() {
            @Override
            public boolean checkInput(String inputString) {
                return CustomRules.validateCustomPattern(inputString) == null;
            }

            @Override
            public boolean canClose(String inputString) {
                return CustomRules.validateCustomPattern(inputString) == null;
            }
        };
        String pattern = Messages.showInputDialog(project,
                "Regular expression without slashes (for example: corp_[A-Za-z0-9]{32}). Prefix with (?i) for case-insensitive matching:",
                "SecretGuard \u2014 Add Custom Rule (2/3)", Messages.getQuestionIcon(), "", validator);
        if (pattern == null || pattern.trim().isEmpty()) return;

        String[] severities = {"Error (red, blocks the pre-commit guard)", "Warning"};
        int sev = chooseDialog(project, "Choose the severity:", "SecretGuard \u2014 Add Custom Rule (3/3)",
                Messages.getQuestionIcon(), severities, severities[0]);
        String severity = sev == 0 ? "error" : "warning";

        List<Types.CustomRule> next = new ArrayList<>();
        for (Types.CustomRule r : existing) {
            if (!r.name.equalsIgnoreCase(name.trim())) next.add(r);
        }
        next.add(new Types.CustomRule(name.trim(), pattern.trim(), severity));
        SecretGuardSettingsService.getInstance().setCustomRulesJson(CustomRules.toJson(next));
        notification("SecretGuard", "Saved custom rule \"" + name.trim() + "\". " + next.size() + " custom rule"
                + (next.size() == 1 ? "" : "s") + " active.", NotificationType.INFORMATION, project);
    }

    /* ------------------------------------------------------------------ */
    /* Pro: audit report export                                            */
    /* ------------------------------------------------------------------ */

    public static void exportReport(@NotNull Project project) {
        if (!ensurePro(project, "Security audit report export")) return;
        Path root = projectRoot(project);
        if (root == null) {
            notification("SecretGuard", "Open a workspace folder first.", NotificationType.WARNING, project);
            return;
        }
        String[] formats = {"Markdown report (.md)", "JSON report (.json)"};
        int pick = chooseDialog(project, "Choose the report format:", "SecretGuard \u2014 Export Security Audit Report",
                Messages.getQuestionIcon(), formats, formats[0]);
        if (pick < 0) return;
        boolean json = pick == 1;
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            Types.WorkspaceScanResult result = WorkspaceScanner.scanWorkspace(root, optionsFor(project, false));
            Instant now = Instant.now();
            Reports.ReportMeta meta = new Reports.ReportMeta(root.getFileName() == null ? root.toString() : root.getFileName().toString(), now);
            String content = json ? Reports.buildJsonReport(result, meta) : Reports.buildMarkdownReport(result, meta);
            String ext = json ? "json" : "md";
            String stamp = Reports.timestampForFile(LocalDateTime.ofInstant(now, ZoneId.systemDefault()));
            Path outPath = root.resolve(Config.REPORT_FILE_PREFIX + "-" + stamp + "." + ext);
            try {
                Files.writeString(outPath, content, StandardCharsets.UTF_8);
            } catch (IOException e) {
                ApplicationManager.getApplication().invokeLater(() ->
                        notification("SecretGuard", "Could not write the report: " + e.getMessage(), NotificationType.ERROR, project));
                return;
            }
            ApplicationManager.getApplication().invokeLater(() -> {
                if (project.isDisposed()) return;
                openFileInEditor(project, outPath);
                notification("SecretGuard", "Security audit report saved to " + outPath.getFileName() + " (" + result.totalFindings
                                + " finding" + (result.totalFindings == 1 ? "" : "s") + ", " + result.filesScanned + " file"
                                + (result.filesScanned == 1 ? "" : "s") + " scanned).",
                        NotificationType.INFORMATION, project);
            });
        });
    }

    /* ------------------------------------------------------------------ */
    /* Pro: .env.example generator                                         */
    /* ------------------------------------------------------------------ */

    public static void generateEnvExample(@NotNull Project project) {
        if (!ensurePro(project, ".env.example generation")) return;
        Path root = projectRoot(project);
        if (root == null) {
            notification("SecretGuard", "Open a workspace folder first.", NotificationType.WARNING, project);
            return;
        }
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            Types.WorkspaceScanResult result = WorkspaceScanner.scanWorkspace(root, optionsFor(project, false));
            Path examplePath = root.resolve(Config.ENV_EXAMPLE_FILE_NAME);
            String existing = null;
            try {
                if (Files.exists(examplePath)) existing = Files.readString(examplePath, StandardCharsets.UTF_8);
            } catch (IOException ignored) {
                existing = null;
            }
            EnvExample.Result generated = EnvExample.generate(result, root, existing);
            boolean existed = existing != null;
            if (!generated.added.isEmpty() || !existed) {
                try {
                    Files.writeString(examplePath, generated.content, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    ApplicationManager.getApplication().invokeLater(() ->
                            notification("SecretGuard", "Could not write .env.example: " + e.getMessage(), NotificationType.ERROR, project));
                    return;
                }
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (project.isDisposed()) return;
                    openFileInEditor(project, examplePath);
                    String msg = createdOrUpdated(generated.added.size(), generated.allNames.size(), existed);
                    notification("SecretGuard", msg, NotificationType.INFORMATION, project);
                });
            } else {
                ApplicationManager.getApplication().invokeLater(() ->
                        notification("SecretGuard", ".env.example is already up to date (" + generated.allNames.size()
                                + " variable" + (generated.allNames.size() == 1 ? "" : "s") + ").", NotificationType.INFORMATION, project));
            }
        });
    }

    private static String createdOrUpdated(int added, int total, boolean existed) {
        String head = existed ? "Updated .env.example \u2014 added " + added + " variable" + (added == 1 ? "" : "s")
                : "Created .env.example with " + added + " variable" + (added == 1 ? "" : "s");
        return head + " (" + total + " total). Placeholder names only \u2014 no secret values are written.";
    }

    /* ------------------------------------------------------------------ */
    /* Quick menu                                                          */
    /* ------------------------------------------------------------------ */

    public static void showMenu(@NotNull Project project) {
        boolean pro = isPro();
        String lock = pro ? "\u2713 " : "\uD83D\uDD12 ";
        String[] options = {
                "Scan Current File",
                "Scan Open Tabs",
                "Fix All Issues in Current File",
                lock + "Scan Workspace (Pro)",
                lock + "Scan Git Staged Changes (Pro)",
                lock + "Install Pre-commit Guard (Pro)",
                lock + "Remove Pre-commit Guard (Pro)",
                lock + "Open/Create .secretguardignore (Pro)",
                lock + "Manage Custom Regex Rules (Pro)",
                lock + "Export Security Audit Report (Pro)",
                lock + "Generate .env.example (Pro)",
                "Activate Pro License...",
                "Verify License Now",
                "Deactivate Pro License",
                "Get Pro \u2014 $19 Lifetime...",
                "License Status",
                "Settings..."
        };
        String desc = LicenseLogic.describeLicenseState(SecretGuardLicenseService.getInstance().snapshot(), System.currentTimeMillis());
        int pick = chooseDialog(project, "SecretGuard " + Config.PRODUCT_VERSION + " \u2014 " + (pro ? "Pro" : "Free")
                        + "\n" + desc, "SecretGuard", Messages.getQuestionIcon(), options, options[0]);
        if (pick < 0) return;
        switch (pick) {
            case 0 -> scanCurrentFile(project);
            case 1 -> scanOpenTabs(project);
            case 2 -> fixAllInFile(project);
            case 3 -> scanWorkspace(project);
            case 4 -> scanStaged(project);
            case 5 -> installGitHook(project);
            case 6 -> removeGitHook(project);
            case 7 -> editIgnoreFile(project);
            case 8 -> manageCustomRules(project);
            case 9 -> exportReport(project);
            case 10 -> generateEnvExample(project);
            case 11 -> LicenseUi.promptActivate(project, null);
            case 12 -> LicenseUi.verifyNow(project, null);
            case 13 -> LicenseUi.deactivate(project, null);
            case 14 -> openUpgradeDialog(project);
            case 15 -> showLicenseStatus(project);
            case 16 -> com.intellij.openapi.options.ShowSettingsUtil.getInstance().showSettingsDialog(project, SecretGuardConfigurable.class);
            default -> { }
        }
    }

    public static void openUpgradeDialog(@Nullable Project project) {
        notification("SecretGuard Pro \u2014 " + Config.PRO_PRICE_LABEL,
                "Opening " + Config.GUMROAD_PRODUCT_URL + "\nAfter checkout, your Gumroad receipt contains a license key. Activate it with Tools \u2192 SecretGuard \u2192 Activate Pro License...",
                NotificationType.INFORMATION, project);
        openGumroad();
    }

    public static void showLicenseStatus(@Nullable Project project) {
        LicenseLogic.LicenseState state = SecretGuardLicenseService.getInstance().snapshot();
        String text = LicenseLogic.describeLicenseState(state, System.currentTimeMillis())
                + "\n\nPro: " + Config.PRO_PRICE_LABEL + " \u2014 " + Config.GUMROAD_PRODUCT_URL;
        Messages.showInfoMessage(project, text, "SecretGuard Pro \u2014 License Status");
    }

    /* ------------------------------------------------------------------ */
    /* Misc helpers                                                        */
    /* ------------------------------------------------------------------ */

    public static String upper(String s) {
        return s == null ? "" : s.toUpperCase(Locale.ROOT);
    }
}
