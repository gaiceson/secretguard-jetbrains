package com.ohtoson.secretguard;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.LocalQuickFix;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.PsiFile;
import com.ohtoson.secretguard.core.Config;
import com.ohtoson.secretguard.core.Ignore;
import com.ohtoson.secretguard.core.Redactor;
import com.ohtoson.secretguard.core.Scanner;
import com.ohtoson.secretguard.core.Types;
import com.ohtoson.secretguard.core.WorkspaceScanner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/**
 * Real-time secret detection (Free): a local inspection that scans the whole file text
 * with the same engine as the VS Code SecretGuard extension and registers problems with
 * Quick Fixes ("Replace with [REDACTED]" / "Replace with process.env.NAME").
 */
public class SecretGuardInspection extends LocalInspectionTool {

    @Override
    public boolean runForWholeFile() {
        return true;
    }

    @Override
    public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
        return new PsiElementVisitor() {
            @Override
            public void visitFile(@NotNull PsiFile file) {
                inspectFile(holder, file);
            }
        };
    }

    private void inspectFile(ProblemsHolder holder, PsiFile file) {
        SecretGuardSettingsService.State settings = SecretGuardSettingsService.getInstance().copyState();
        if (!settings.enabled) return;
        Project project = file.getProject();
        int maxBytes = SecretGuardSettingsService.clampMaxKb(settings.maxFileSizeKB) * 1024;

        VirtualFile vf = file.getVirtualFile();
        if (vf != null) {
            if (vf.getFileType().isBinary()) return;
            if (vf.getLength() > maxBytes) return;
            String path = vf.getPath();
            if (WorkspaceScanner.isBinaryPath(path)) return;
            Path root = SecretGuardActions.projectRoot(project);
            if (root != null && vf.isInLocalFileSystem()) {
                try {
                    Path fp = vf.toNioPath();
                    if (fp.startsWith(root)) {
                        String rel = root.relativize(fp).toString().replace('\\', '/');
                        Ignore.SecretIgnoreRules ignore = WorkspaceScanner.readSecretGuardIgnore(root);
                        if (ignore.matcher.ignores(rel) || ignore.matcher.ignoresDirectory(rel)) return;
                    }
                } catch (RuntimeException ignored) {
                    // non-local file
                }
            }
        }

        CharSequence cs = file.getViewProvider().getContents();
        if (cs.length() == 0 || cs.length() > maxBytes) return;
        String text = cs.toString();

        Types.ScanOptions options = SecretGuardActions.optionsFor(project, true);
        options.maxBytes = maxBytes;
        Types.ScanResult result = Scanner.scanText(text, options);
        int fileLength = text.length();
        for (Types.SecretFinding finding : result.findings) {
            if (finding.start < 0 || finding.end > fileLength || finding.end <= finding.start) continue;
            TextRange range = new TextRange(finding.start, finding.end);
            String message = finding.description + " Masked: " + finding.preview
                    + ". Rule: " + finding.ruleName + " (" + finding.ruleId + "). Use a Quick Fix to redact it.";
            ProblemHighlightType type = Types.SEVERITY_ERROR.equals(finding.severity)
                    ? ProblemHighlightType.GENERIC_ERROR
                    : ProblemHighlightType.GENERIC_ERROR_OR_WARNING;
            LocalQuickFix redact = new RedactQuickFix();
            LocalQuickFix env = new EnvQuickFix(finding.suggestedEnv);
            holder.registerProblem(file, message, type, range, redact, env);
        }
    }

    /** Quick Fix: replace the detected secret value with [REDACTED]. */
    public static class RedactQuickFix implements LocalQuickFix {
        public RedactQuickFix() {}

        @Override
        public @NotNull String getFamilyName() {
            return "Replace with " + Redactor.REDACTED_TOKEN;
        }

        @Override
        public boolean availableInBatchMode() {
            return true;
        }

        @Override
        public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
            PsiElement element = descriptor.getPsiElement();
            PsiFile psiFile = element == null ? null : element.getContainingFile();
            if (psiFile == null) return;
            Document doc = PsiDocumentManager.getInstance(project).getDocument(psiFile);
            if (doc == null) return;
            TextRange range = descriptor.getTextRangeInElement();
            if (range == null || range.isEmpty()) return;
            int start = range.getStartOffset();
            int end = range.getEndOffset();
            if (start < 0 || end > doc.getTextLength()) return;
            WriteCommandAction.runWriteCommandAction(project, "SecretGuard: Replace with " + Redactor.REDACTED_TOKEN, null, () -> {
                doc.replaceString(start, end, Redactor.REDACTED_TOKEN);
                PsiDocumentManager.getInstance(project).commitDocument(doc);
            });
        }
    }

    /** Quick Fix: replace the secret (and its surrounding quotes) with a process.env reference. */
    public static class EnvQuickFix implements LocalQuickFix {
        private final String envName;

        public EnvQuickFix(@Nullable String envName) {
            this.envName = envName == null || envName.isEmpty() ? "SECRET_KEY" : envName;
        }

        @Override
        public @NotNull String getFamilyName() {
            return "Replace with process.env." + envName;
        }

        @Override
        public boolean availableInBatchMode() {
            return true;
        }

        @Override
        public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
            PsiElement element = descriptor.getPsiElement();
            PsiFile psiFile = element == null ? null : element.getContainingFile();
            if (psiFile == null) return;
            Document doc = PsiDocumentManager.getInstance(project).getDocument(psiFile);
            if (doc == null) return;
            TextRange range = descriptor.getTextRangeInElement();
            if (range == null || range.isEmpty()) return;
            int start = range.getStartOffset();
            int end = range.getEndOffset();
            CharSequence cs = doc.getCharsSequence();
            if (start < 0 || end > cs.length() || end <= start) return;
            char before = start > 0 ? cs.charAt(start - 1) : '\0';
            char after = end < cs.length() ? cs.charAt(end) : '\0';
            int replaceStart = start;
            int replaceEnd = end;
            if ((before == '"' || before == '\'' || before == '`') && before == after) {
                replaceStart = start - 1;
                replaceEnd = end + 1;
            }
            final int rs = replaceStart;
            final int re = replaceEnd;
            final String replacement = "process.env." + Redactor.sanitizeEnvName(envName);
            WriteCommandAction.runWriteCommandAction(project, "SecretGuard: Replace with " + replacement, null, () -> {
                doc.replaceString(rs, re, replacement);
                PsiDocumentManager.getInstance(project).commitDocument(doc);
            });
        }
    }
}
