package com.ohtoson.secretguard.actions;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.ohtoson.secretguard.LicenseUi;
import com.ohtoson.secretguard.SecretGuardActions;
import com.ohtoson.secretguard.SecretGuardConfigurable;
import com.ohtoson.secretguard.SecretGuardLicenseService;
import com.ohtoson.secretguard.core.Config;
import org.jetbrains.annotations.NotNull;

/** License + settings actions registered under Tools -> SecretGuard. */
public final class LicenseActions {
    private LicenseActions() {}

    public static class ActivateLicenseAction extends AnAction implements DumbAware {
        public ActivateLicenseAction() {
            super("Activate Pro License...", "Enter your Gumroad license key to unlock SecretGuard Pro", null);
        }

        @Override public @NotNull ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.BGT; }

        @Override public void actionPerformed(@NotNull AnActionEvent e) {
            LicenseUi.promptActivate(e.getProject(), null);
        }
    }

    public static class VerifyLicenseAction extends AnAction implements DumbAware {
        public VerifyLicenseAction() {
            super("Verify License Now", "Re-check the saved license key with Gumroad", null);
        }

        @Override public @NotNull ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.BGT; }

        @Override public void actionPerformed(@NotNull AnActionEvent e) {
            LicenseUi.verifyNow(e.getProject(), null);
        }
    }

    public static class DeactivateLicenseAction extends AnAction implements DumbAware {
        public DeactivateLicenseAction() {
            super("Deactivate Pro License", "Remove the saved license key from this IDE", null);
        }

        @Override public @NotNull ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.BGT; }

        @Override public void update(@NotNull AnActionEvent e) {
            e.getPresentation().setEnabledAndVisible(SecretGuardLicenseService.getInstance().hasKey());
        }

        @Override public void actionPerformed(@NotNull AnActionEvent e) {
            LicenseUi.deactivate(e.getProject(), null);
        }
    }

    public static class UpgradeAction extends AnAction implements DumbAware {
        public UpgradeAction() {
            super("Upgrade to SecretGuard Pro (" + Config.PRO_PRICE_LABEL + ")...", "Open the SecretGuard Pro checkout page on Gumroad", null);
        }

        @Override public @NotNull ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.BGT; }

        @Override public void actionPerformed(@NotNull AnActionEvent e) {
            SecretGuardActions.openUpgradeDialog(e.getProject());
        }
    }

    public static class OpenSettingsAction extends AnAction implements DumbAware {
        public OpenSettingsAction() {
            super("Settings...", "Open the SecretGuard settings page", null);
        }

        @Override public @NotNull ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.BGT; }

        @Override public void actionPerformed(@NotNull AnActionEvent e) {
            Project project = e.getProject();
            ShowSettingsUtil.getInstance().showSettingsDialog(project, SecretGuardConfigurable.class);
        }
    }

    public static class LicenseStatusAction extends AnAction implements DumbAware {
        public LicenseStatusAction() {
            super("License Status", "Show the current SecretGuard Pro license status", null);
        }

        @Override public @NotNull ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.BGT; }

        @Override public void actionPerformed(@NotNull AnActionEvent e) {
            SecretGuardActions.showLicenseStatus(e.getProject());
        }
    }
}
