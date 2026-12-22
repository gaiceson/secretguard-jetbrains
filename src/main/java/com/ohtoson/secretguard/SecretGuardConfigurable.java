package com.ohtoson.secretguard;

import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.options.ConfigurationException;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import com.ohtoson.secretguard.core.Config;
import com.ohtoson.secretguard.core.LicenseLogic;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.Nullable;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.Objects;

/** Settings -> Tools -> SecretGuard. */
public class SecretGuardConfigurable implements Configurable {
    private JBCheckBox enabledCheck;
    private JBCheckBox entropyCheck;
    private JBTextField thresholdField;
    private JBTextField maxKbField;
    private JBLabel customRulesLabel;
    private JBLabel licenseLabel;
    private JPanel panel;

    @Override
    public @Nls(capitalization = Nls.Capitalization.Title) String getDisplayName() {
        return "SecretGuard";
    }

    @Override
    public @Nullable JComponent createComponent() {
        if (panel == null) buildUi();
        reset();
        return panel;
    }

    private void buildUi() {
        enabledCheck = new JBCheckBox("Enable real-time secret detection (inspection) in the editor");
        entropyCheck = new JBCheckBox("Also flag high-entropy strings assigned to variables or properties (Shannon entropy)");
        thresholdField = new JBTextField();
        thresholdField.setPreferredSize(new Dimension(120, thresholdField.getPreferredSize().height));
        maxKbField = new JBTextField();
        maxKbField.setPreferredSize(new Dimension(120, maxKbField.getPreferredSize().height));
        customRulesLabel = new JBLabel(" ");
        licenseLabel = new JBLabel(" ");

        JButton manageRules = new JButton("Manage Custom Regex Rules (Pro)...");
        manageRules.addActionListener(a -> {
            // Settings dialogs are not modal projects; the custom-rule flow uses dialogs only.
            SecretGuardActions.manageCustomRules(null);
            refreshLabels();
        });

        JButton activate = new JButton("Activate Pro License...");
        activate.addActionListener(a -> LicenseUi.promptActivate(null, this::refreshLabels));
        JButton verify = new JButton("Verify Now");
        verify.addActionListener(a -> LicenseUi.verifyNow(null, this::refreshLabels));
        JButton deactivate = new JButton("Deactivate");
        deactivate.addActionListener(a -> LicenseUi.deactivate(null, this::refreshLabels));
        JButton buy = new JButton("Buy Pro (" + Config.PRO_PRICE_LABEL + ")");
        buy.addActionListener(a -> SecretGuardActions.openGumroad());

        JPanel buttonRow = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(6), 0));
        buttonRow.add(activate);
        buttonRow.add(verify);
        buttonRow.add(deactivate);
        buttonRow.add(buy);

        panel = FormBuilder.createFormBuilder()
                .addComponent(enabledCheck)
                .addComponent(entropyCheck)
                .addLabeledComponent("Entropy threshold (bits per character, 2.0\u20136.0):", thresholdField)
                .addLabeledComponent("Max file size (KB, 16\u20135120):", maxKbField)
                .addSeparator()
                .addComponent(customRulesLabel)
                .addComponent(manageRules)
                .addSeparator()
                .addComponent(new JBLabel("SecretGuard Pro \u2014 " + Config.PRO_PRICE_LABEL))
                .addComponent(licenseLabel)
                .addComponent(buttonRow)
                .addComponent(new JBLabel("Checkout: " + Config.GUMROAD_PRODUCT_URL))
                .addComponent(new JBLabel("No telemetry. The only network call is Gumroad license verification (with a 7-day offline grace)."))
                .getPanel();
        panel.setBorder(JBUI.Borders.empty(10));
    }

    private void refreshLabels() {
        if (licenseLabel != null) {
            SecretGuardLicenseService service = SecretGuardLicenseService.getInstance();
            LicenseLogic.LicenseState state = service.snapshot();
            String text = LicenseLogic.describeLicenseState(state, System.currentTimeMillis());
            if (service.isVerifying()) text += " (checking with Gumroad...)";
            licenseLabel.setText("Status: " + text);
        }
        if (customRulesLabel != null) {
            int count = SecretGuardActions.currentCustomRules().size();
            customRulesLabel.setText("Custom regex rules (Pro): " + count + " rule" + (count == 1 ? "" : "s") + " defined.");
        }
    }

    @Override
    public boolean isModified() {
        if (panel == null) return false;
        SecretGuardSettingsService.State cur = SecretGuardSettingsService.getInstance().copyState();
        if (enabledCheck.isSelected() != cur.enabled) return true;
        if (entropyCheck.isSelected() != cur.entropyDetection) return true;
        double threshold;
        try {
            threshold = Double.parseDouble(thresholdField.getText().trim());
        } catch (NumberFormatException e) {
            return true;
        }
        if (Math.abs(threshold - cur.entropyThreshold) > 1e-9) return true;
        int kb;
        try {
            kb = Integer.parseInt(maxKbField.getText().trim());
        } catch (NumberFormatException e) {
            return true;
        }
        return kb != cur.maxFileSizeKB;
    }

    @Override
    public void apply() throws ConfigurationException {
        double threshold;
        try {
            threshold = Double.parseDouble(thresholdField.getText().trim());
        } catch (NumberFormatException e) {
            throw new ConfigurationException("Entropy threshold must be a number between 2.0 and 6.0 (bits per character).");
        }
        if (threshold < 2.0 || threshold > 6.0) {
            throw new ConfigurationException("Entropy threshold must be between 2.0 and 6.0 (bits per character).");
        }
        int kb;
        try {
            kb = Integer.parseInt(maxKbField.getText().trim());
        } catch (NumberFormatException e) {
            throw new ConfigurationException("Max file size must be a whole number of kilobytes (16\u20135120).");
        }
        if (kb < 16 || kb > 5120) {
            throw new ConfigurationException("Max file size must be between 16 and 5120 KB.");
        }
        SecretGuardSettingsService.State next = SecretGuardSettingsService.getInstance().copyState();
        next.enabled = enabledCheck.isSelected();
        next.entropyDetection = entropyCheck.isSelected();
        next.entropyThreshold = threshold;
        next.maxFileSizeKB = kb;
        SecretGuardSettingsService.getInstance().replaceState(next);
    }

    @Override
    public void reset() {
        if (panel == null) return;
        SecretGuardSettingsService.State cur = SecretGuardSettingsService.getInstance().copyState();
        enabledCheck.setSelected(cur.enabled);
        entropyCheck.setSelected(cur.entropyDetection);
        thresholdField.setText(String.valueOf(cur.entropyThreshold));
        maxKbField.setText(String.valueOf(cur.maxFileSizeKB));
        refreshLabels();
    }

    @Override
    public void disposeUIResources() {
        panel = null;
        enabledCheck = null;
        entropyCheck = null;
        thresholdField = null;
        maxKbField = null;
        customRulesLabel = null;
        licenseLabel = null;
    }

    static boolean sameText(String a, String b) {
        return Objects.equals(a == null ? "" : a.trim(), b == null ? "" : b.trim());
    }
}
