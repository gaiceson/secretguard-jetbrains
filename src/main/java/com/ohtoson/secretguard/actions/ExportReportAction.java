package com.ohtoson.secretguard.actions;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;

/** Tools -> SecretGuard / editor popup: Export Security Audit Report (Pro) */
public class ExportReportAction extends AnAction implements DumbAware {
    public ExportReportAction() {
        super("Export Security Audit Report (Pro)", "Export a Markdown or JSON security audit report", AllIcons.Actions.Execute);
    }

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        e.getPresentation().setEnabledAndVisible(project != null);
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;
        com.ohtoson.secretguard.SecretGuardActions.exportReport(e.getProject());
    }
}
