package com.ohtoson.secretguard;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.ohtoson.secretguard.core.LicenseLogic;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Application-level Pro license state (Gumroad license key, verified at most once every 24 h,
 * with a 7-day offline grace period). Persisted in secretguard-license.xml.
 */
@State(name = "SecretGuardLicenseState", storages = @Storage("secretguard-license.xml"))
public final class SecretGuardLicenseService implements PersistentStateComponent<SecretGuardLicenseService.State> {

    public static class State {
        public String key = "";
        public String status = "free";
        public long lastVerifiedAt = 0;
        public long lastAttemptAt = 0;
        public String email = "";
        public String purchaseId = "";
        public String productName = "";
        public String reason = "missing_key";
        public String message = "";
        public boolean offline = false;
    }

    private State state = new State();
    private volatile boolean verifying = false;

    public static SecretGuardLicenseService getInstance() {
        return ApplicationManager.getApplication().getService(SecretGuardLicenseService.class);
    }

    @Override
    public @Nullable State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State state) {
        this.state = state;
        if (this.state.status == null) this.state.status = "free";
        if (this.state.key == null) this.state.key = "";
    }

    public synchronized LicenseLogic.LicenseState snapshot() {
        LicenseLogic.LicenseState s = new LicenseLogic.LicenseState();
        s.key = state.key == null ? "" : state.key;
        s.status = state.status == null ? "free" : state.status;
        s.lastVerifiedAt = state.lastVerifiedAt;
        s.lastAttemptAt = state.lastAttemptAt;
        s.email = state.email == null ? "" : state.email;
        s.purchaseId = state.purchaseId == null ? "" : state.purchaseId;
        s.productName = state.productName == null ? "" : state.productName;
        s.reason = state.reason == null ? "missing_key" : state.reason;
        s.message = state.message == null ? "" : state.message;
        s.offline = state.offline;
        return s;
    }

    private synchronized void store(LicenseLogic.LicenseState s) {
        state.key = s.key;
        state.status = s.status;
        state.lastVerifiedAt = s.lastVerifiedAt;
        state.lastAttemptAt = s.lastAttemptAt;
        state.email = s.email;
        state.purchaseId = s.purchaseId;
        state.productName = s.productName;
        state.reason = s.reason;
        state.message = s.message;
        state.offline = s.offline;
    }

    public boolean isPro() {
        return LicenseLogic.isLicenseActive(snapshot(), System.currentTimeMillis());
    }

    public boolean hasKey() {
        return !LicenseLogic.normalizeLicenseKey(snapshot().key).isEmpty();
    }

    public boolean isVerifying() {
        return verifying;
    }

    /**
     * Verifies the given license key with Gumroad in a background thread, applies the result
     * (including the 7-day offline grace cache on network/server errors) and calls {@code onDone}
     * on the EDT with the new state.
     */
    public void verifyAsync(@Nullable String key, @Nullable Consumer<LicenseLogic.LicenseState> onDone) {
        final String normalized = LicenseLogic.normalizeLicenseKey(key);
        if (verifying) return;
        verifying = true;
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            LicenseLogic.VerificationResult result;
            try {
                result = LicenseLogic.verifyGumroadLicense(normalized, System.currentTimeMillis());
            } catch (Throwable t) {
                result = new LicenseLogic.VerificationResult();
                result.outcome = "network_error";
                result.reason = "network_error";
                result.message = LicenseLogic.messageFor("network_error");
                result.checkedAt = System.currentTimeMillis();
            }
            final LicenseLogic.LicenseState updated;
            synchronized (SecretGuardLicenseService.this) {
                updated = LicenseLogic.applyLicenseVerification(snapshot(), normalized, result, System.currentTimeMillis());
                store(updated);
            }
            verifying = false;
            if (onDone != null) {
                ApplicationManager.getApplication().invokeLater(() -> onDone.accept(updated));
            }
        });
    }

    /** Silently re-verifies the stored key when the 24-hour re-check interval has elapsed. */
    public void refreshIfDue() {
        LicenseLogic.LicenseState snap = snapshot();
        if (!LicenseLogic.shouldReverify(snap, System.currentTimeMillis())) return;
        if (verifying) return;
        verifyAsync(snap.key, null);
    }

    public synchronized void clear() {
        state = new State();
    }
}
