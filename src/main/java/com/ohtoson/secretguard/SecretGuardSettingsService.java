package com.ohtoson.secretguard;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.ohtoson.secretguard.core.Config;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Application-level SecretGuard settings (persisted in secretguard-settings.xml).
 * Mirrors the VS Code `secretguard.*` configuration settings.
 */
@State(name = "SecretGuardSettings", storages = @Storage("secretguard-settings.xml"))
public final class SecretGuardSettingsService implements PersistentStateComponent<SecretGuardSettingsService.State> {

    public static class State {
        public boolean enabled = true;
        public boolean entropyDetection = true;
        public double entropyThreshold = Config.DEFAULT_ENTROPY_THRESHOLD;
        public int maxFileSizeKB = 512;
        /** JSON array of custom rules: [{"name","pattern","severity"}]. */
        public String customRulesJson = "[]";
    }

    private State state = new State();

    public static SecretGuardSettingsService getInstance() {
        return ApplicationManager.getApplication().getService(SecretGuardSettingsService.class);
    }

    @Override
    public @Nullable State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State state) {
        this.state = state;
        if (this.state.customRulesJson == null) this.state.customRulesJson = "[]";
        this.state.entropyThreshold = clampThreshold(this.state.entropyThreshold);
        this.state.maxFileSizeKB = clampMaxKb(this.state.maxFileSizeKB);
    }

    public static double clampThreshold(double value) {
        if (Double.isNaN(value)) return Config.DEFAULT_ENTROPY_THRESHOLD;
        return Math.min(6.0, Math.max(2.0, value));
    }

    public static int clampMaxKb(int kb) {
        if (kb < 16) return 16;
        return Math.min(kb, 5120);
    }

    public synchronized State copyState() {
        State s = new State();
        s.enabled = state.enabled;
        s.entropyDetection = state.entropyDetection;
        s.entropyThreshold = clampThreshold(state.entropyThreshold);
        s.maxFileSizeKB = clampMaxKb(state.maxFileSizeKB);
        s.customRulesJson = state.customRulesJson == null ? "[]" : state.customRulesJson;
        return s;
    }

    public synchronized void replaceState(State newState) {
        this.state = newState;
    }

    public synchronized void setCustomRulesJson(String json) {
        state.customRulesJson = json == null ? "[]" : json;
    }
}
