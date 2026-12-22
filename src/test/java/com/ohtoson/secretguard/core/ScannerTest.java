package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScannerTest {

    @Test
    void reportsOneBasedLineAndColumnOfTheSecretValue() {
        String text = "// header\nconst a = 1;\nconst key = \"" + Fixtures.openai + "\";\n";
        Types.ScanResult result = Scanner.scanText(text);
        assertEquals(1, result.findings.size());
        Types.SecretFinding finding = result.findings.get(0);
        assertEquals("openai-api-key", finding.ruleId);
        assertEquals(3, finding.line);
        assertEquals("const key = \"".length() + 1, finding.column);
        assertEquals(3, finding.endLine);
        assertEquals(finding.column + Fixtures.openai.length(), finding.endColumn);
        assertEquals(Fixtures.openai, text.substring(finding.start, finding.end));
    }

    @Test
    void masksThePreviewAndNeverEmbedsTheRawSecret() {
        Types.ScanResult result = Scanner.scanText("const key = \"" + Fixtures.openai + "\";");
        Types.SecretFinding finding = result.findings.get(0);
        assertEquals(Fixtures.openai.substring(0, 4) + "\u2026" + Fixtures.openai.substring(Fixtures.openai.length() - 4), finding.preview);
        String json = MiniJson.stringify(toMap(finding));
        assertFalse(json.contains(Fixtures.openai));
    }

    private static java.util.Map<String, Object> toMap(Types.SecretFinding f) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("ruleId", f.ruleId);
        m.put("preview", f.preview);
        m.put("description", f.description);
        m.put("ruleName", f.ruleName);
        return m;
    }

    @Test
    void maskSecretHandlesShortMediumAndLongValues() {
        assertEquals("abcd\u2026mnop", Scanner.maskSecret("abcdefghijklmnop"));
        assertEquals("ab\u2026gh", Scanner.maskSecret("abcdefgh"));
        assertEquals("\u2022\u2022\u2022", Scanner.maskSecret("abc"));
        assertEquals("", Scanner.maskSecret(""));
    }

    @Test
    void countsMultipleFindingsSeveritiesAndByRule() {
        String text = String.join("\n",
                "const a = \"" + Fixtures.stripe + "\";",
                "const b = \"" + Fixtures.githubPat + "\";",
                "const c = \"" + Fixtures.googleAi + "\";",
                "const password = \"" + Fixtures.genericPassword + "\";");
        Types.ScanOptions options = new Types.ScanOptions();
        options.enableEntropy = false;
        Types.ScanResult result = Scanner.scanText(text, options);
        assertEquals(4, result.findings.size());
        assertEquals(3, result.errors);
        assertEquals(1, result.warnings);
        assertEquals(1, result.byRule.get("stripe-secret-key"));
        assertEquals(1, result.byRule.get("github-classic-pat"));
        assertEquals(1, result.byRule.get("generic-password-assignment"));
    }

    private static List<String> ids(Types.ScanResult r) {
        return r.findings.stream().map(f -> f.ruleId).toList();
    }

    @Test
    void prefersOpenrouterOverGenericOpenaiPrefix() {
        Types.ScanResult result = Scanner.scanText("const key = \"" + Fixtures.openrouter + "\";");
        assertEquals(List.of("openrouter-api-key"), ids(result));
    }

    @Test
    void prefersDbConnectionStringOverUrlEmbeddedPassword() {
        Types.ScanResult result = Scanner.scanText("DATABASE_URL=postgres://appuser:" + Fixtures.dbPassword + "@db.example.com:5432/app");
        assertEquals(List.of("db-connection-string"), ids(result));
    }

    @Test
    void prefersPrivateKeyBlockOverPrivateKeyHeader() {
        Types.ScanResult result = Scanner.scanText(Fixtures.privateKey);
        assertEquals(List.of("private-key-block"), ids(result));
        assertEquals(1, result.findings.get(0).line);
        assertEquals(3, result.findings.get(0).endLine);
    }

    @Test
    void prefersExplicitRuleOverEntropyForTheSameString() {
        Types.ScanResult entropyOnly = Scanner.scanText("const x = \"" + Fixtures.highEntropy + "\";");
        assertEquals(List.of("high-entropy-string"), ids(entropyOnly));

        Types.ScanResult explicit = Scanner.scanText("const token = \"" + Fixtures.stripe + "\";");
        assertEquals(List.of("stripe-secret-key"), ids(explicit));
    }

    @Test
    void respectsDisabledRuleIdsFromIgnoreFile() {
        String text = "const key = \"" + Fixtures.openai + "\";\nconst s = \"" + Fixtures.stripe + "\";";
        Types.ScanOptions options = new Types.ScanOptions();
        options.disabledRuleIds = List.of("openai-api-key");
        options.enableEntropy = false;
        Types.ScanResult result = Scanner.scanText(text, options);
        assertEquals(List.of("stripe-secret-key"), ids(result));
    }

    @Test
    void canDisableTheEntropyRule() {
        String text = "const signingValue = \"" + Fixtures.highEntropy + "\";";
        assertEquals(List.of(Scanner.ENTROPY_RULE_ID), ids(Scanner.scanText(text)));

        Types.ScanOptions off = new Types.ScanOptions();
        off.enableEntropy = false;
        assertTrue(Scanner.scanText(text, off).findings.isEmpty());

        Types.ScanOptions disabled = new Types.ScanOptions();
        disabled.disabledRuleIds = List.of(Scanner.ENTROPY_RULE_ID);
        assertTrue(Scanner.scanText(text, disabled).findings.isEmpty());
    }

    @Test
    void honoursRaisedEntropyThreshold() {
        String text = "const signingValue = \"" + Fixtures.highEntropy + "\";";
        Types.ScanOptions options = new Types.ScanOptions();
        options.entropyThreshold = 5.9;
        assertTrue(Scanner.scanText(text, options).findings.isEmpty());
    }

    @Test
    void truncatesTextOverMaxBytesAndMarksResultTruncated() {
        String text = "const a = 1;\n" + "x".repeat(40) + "\nconst key = \"" + Fixtures.openai + "\";";
        Types.ScanOptions options = new Types.ScanOptions();
        options.maxBytes = 60;
        Types.ScanResult result = Scanner.scanText(text, options);
        assertTrue(result.truncated);
        assertEquals(60, result.scannedBytes);
        assertTrue(result.findings.isEmpty());
    }

    @Test
    void runsCustomRegexRulesAndSupportsCaseInsensitivePrefix() {
        Types.ScanOptions options = new Types.ScanOptions();
        options.customRules = List.of(
                new Types.CustomRule("Internal token", "(?i)corp_[A-Za-z0-9]{24}", "error"),
                new Types.CustomRule("Broken", "([unclosed", "warning"));
        Types.ScanResult result = Scanner.scanText("const t = \"CORP_AbCdEfGhIjKlMnOpQrStUvWx\";", options);
        assertEquals(1, result.findings.size());
        assertEquals("custom:internal-token", result.findings.get(0).ruleId);
        assertEquals("error", result.findings.get(0).severity);
        assertEquals("Internal token", result.findings.get(0).ruleName);
    }

    @Test
    void compileCustomRulesSkipsBlankAndInvalidEntries() {
        List<Types.SecretRule> compiled = Scanner.compileCustomRules(List.of(
                new Types.CustomRule("", "", "warning"),
                new Types.CustomRule("Broken", "(", "warning"),
                new Types.CustomRule("Dup", "one", "warning"),
                new Types.CustomRule("Dup", "two", "warning")));
        assertEquals(2, compiled.size());
        assertEquals("custom:dup", compiled.get(0).id);
        assertEquals("custom:dup-2", compiled.get(1).id);
    }

    @Test
    void doesNotLoopForeverOnZeroLengthRegexMatches() {
        Types.ScanOptions options = new Types.ScanOptions();
        options.customRules = List.of(new Types.CustomRule("Empty", "x*", "warning"));
        Types.ScanResult result = Scanner.scanText("abc", options);
        assertNotNull(result.findings);
    }

    @Test
    void computesSuggestedEnvNameOnFindings() {
        Types.ScanResult r1 = Scanner.scanText("const stripeSecretKey = \"" + Fixtures.stripe + "\";");
        assertEquals("STRIPE_SECRET_KEY", r1.findings.get(0).suggestedEnv);
        Types.ScanResult r2 = Scanner.scanText("const value = \"" + Fixtures.openai + "\";");
        assertEquals("OPENAI_API_KEY", r2.findings.get(0).suggestedEnv);
    }
}
