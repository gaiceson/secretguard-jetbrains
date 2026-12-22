package com.ohtoson.secretguard;

import com.intellij.notification.NotificationType;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.ohtoson.secretguard.core.Config;
import com.ohtoson.secretguard.core.LicenseLogic;
import org.jetbrains.annotations.Nullable;

/** Shared license activation / verification / deactivation dialogs. */
public final class LicenseUi {
    private LicenseUi() {}

    public static void promptActivate(@Nullable Project project, @Nullable Runnable after) {
        SecretGuardLicenseService service = SecretGuardLicenseService.getInstance();
        if (service.isVerifying()) {
            Messages.showInfoMessage(project, "A license check is already in progress. Try again in a moment.", "SecretGuard Pro");
            return;
        }
        String key = Messages.showInputDialog(project,
                "Paste your Gumroad license key from your SecretGuard Pro receipt (" + Config.GUMROAD_PRODUCT_URL + "):",
                "Activate SecretGuard Pro", Messages.getQuestionIcon());
        if (key == null || key.trim().isEmpty()) return;
        if (service.isVerifying()) {
            Messages.showInfoMessage(project, "A license check is already in progress. Try again in a moment.", "SecretGuard Pro");
            return;
        }
        service.verifyAsync(key, state -> {
            if (LicenseLogic.isLicenseActive(state, System.currentTimeMillis())) {
                String who = state.email == null || state.email.isEmpty() ? "" : " (" + state.email + ")";
                Messages.showInfoMessage(project,
                        "SecretGuard Pro activated" + who + ".\nUnlimited files, secret masking, Claude XML / JSON output and prompt wrappers are now unlocked.",
                        "SecretGuard Pro");
            } else {
                String msg = state.message == null || state.message.isEmpty() ? LicenseLogic.messageFor(state.reason) : state.message;
                Messages.showWarningDialog(project, msg, "SecretGuard Pro — not activated");
            }
            if (after != null) after.run();
        });
    }

    public static void verifyNow(@Nullable Project project, @Nullable Runnable after) {
        SecretGuardLicenseService service = SecretGuardLicenseService.getInstance();
        if (!service.hasKey()) {
            Messages.showInfoMessage(project, "No license key is saved yet. Use \"Activate Pro License...\" with the key from your Gumroad receipt.", "SecretGuard Pro");
            return;
        }
        if (service.isVerifying()) {
            Messages.showInfoMessage(project, "A license check is already in progress. Try again in a moment.", "SecretGuard Pro");
            return;
        }
        String key = service.snapshot().key;
        service.verifyAsync(key, state -> {
            boolean active = LicenseLogic.isLicenseActive(state, System.currentTimeMillis());
            String description = LicenseLogic.describeLicenseState(state, System.currentTimeMillis());
            if (project == null || project.isDisposed()) {
                if (after != null) after.run();
                return;
            }
            if (active) {
                Messages.showInfoMessage(project, description, "SecretGuard Pro — License Status");
            } else {
                Messages.showWarningDialog(project, description, "SecretGuard Pro — License Status");
            }
            if (after != null) after.run();
        });
    }

    public static void deactivate(@Nullable Project project, @Nullable Runnable after) {
        SecretGuardLicenseService service = SecretGuardLicenseService.getInstance();
        if (!service.hasKey()) return;
        int answer = Messages.showYesNoDialog(project,
                "Remove the saved license key from this IDE? You can re-activate it later with the same key.",
                "Deactivate SecretGuard Pro", Messages.getQuestionIcon());
        if (answer != Messages.YES) return;
        service.clear();
        SecretGuardActions.notification("SecretGuard Pro — deactivated",
                "The saved license key was removed. SecretGuard is back on the Free tier.", NotificationType.INFORMATION, project);
        if (after != null) after.run();
    }
}
