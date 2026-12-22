package com.ohtoson.secretguard.actions;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;

/** Tools -> SecretGuard / editor popup: Fix All Issues in Current File */
public class FixAllInFileAction extends AnAction implements DumbAware {
    public FixAllInFileAction() {
        super("Fix All Issues in Current File", "Replace every detected secret in the active file with [REDACTED] or process.env references", AllIcons.Actions.Execute);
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
        com.ohtoson.secretguard.SecretGuardActions.fixAllInFile(e.getProject());
    }
}
