package com.ohtoson.secretguard.actions;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;

/** Tools -> SecretGuard / editor popup: Scan Git Staged Changes (Pro) */
public class ScanStagedAction extends AnAction implements DumbAware {
    public ScanStagedAction() {
        super("Scan Git Staged Changes (Pro)", "Scan exactly what is about to be committed (the Git index)", AllIcons.Actions.Execute);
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
        com.ohtoson.secretguard.SecretGuardActions.scanStaged(e.getProject());
    }
}
