package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RedactorTest {

    @Test
    void convertsIdentifiersToUpperSnakeCase() {
        assertEquals("API_KEY", Redactor.toEnvName("apiKey"));
        assertEquals("STRIPE_SECRET_KEY", Redactor.toEnvName("stripeSecretKey"));
        assertEquals("OPENAI_API_KEY", Redactor.toEnvName("openai_api_key"));
        assertEquals("SMTP_PASSWORD", Redactor.toEnvName("SMTP-Password"));
        assertEquals("SECRET_1PASSWORD", Redactor.toEnvName("1password"));
        assertEquals("SECRET_KEY", Redactor.toEnvName("***"));
    }

    @Test
    void sanitizesEnvNames() {
        assertEquals("my_key", Redactor.sanitizeEnvName("my key!"));
        assertEquals("SECRET_KEY", Redactor.sanitizeEnvName(""));
        assertEquals("SECRET_9lives", Redactor.sanitizeEnvName("9lives"));
    }

    @Test
    void suggestsNamesFromTheSurroundingAssignment() {
        String text = "const stripeSecretKey = \"" + Fixtures.stripe + "\";";
        assertEquals("STRIPE_SECRET_KEY", Redactor.suggestEnvName(text, Scanner.scanText(text).findings.get(0)));

        String env = "STRIPE_SECRET_KEY=" + Fixtures.stripe;
        assertEquals("STRIPE_SECRET_KEY", Redactor.suggestEnvName(env, Scanner.scanText(env).findings.get(0)));

        String json = "{\n  \"stripeSecretKey\": \"" + Fixtures.stripe + "\"\n}";
        assertEquals("STRIPE_SECRET_KEY", Redactor.suggestEnvName(json, Scanner.scanText(json).findings.get(0)));

        String typed = "const stripeSecretKey: string = \"" + Fixtures.stripe + "\";";
        assertEquals("STRIPE_SECRET_KEY", Redactor.suggestEnvName(typed, Scanner.scanText(typed).findings.get(0)));
    }

    @Test
    void fallsBackToRuleHintsForGenericIdentifiersOrBareValues() {
        String generic = "const value = \"" + Fixtures.openai + "\";";
        assertEquals("OPENAI_API_KEY", Redactor.suggestEnvName(generic, Scanner.scanText(generic).findings.get(0)));

        String bare = "{\"key\": \"" + Fixtures.stripe + "\"}";
        assertEquals("STRIPE_SECRET_KEY", Redactor.suggestEnvName(bare, Scanner.scanText(bare).findings.get(0)));

        String jwtText = "const token = \"" + Fixtures.jwt + "\";";
        assertEquals("JWT_SECRET", Redactor.suggestEnvName(jwtText, Scanner.scanText(jwtText).findings.get(0)));

        assertEquals("SECRET_KEY", Redactor.suggestEnvName("\"abc1234567890xyz\"", 1, "some-unknown-rule"));
    }

    @Test
    void replacesTheSecretRangeWithRedactedOrProcessEnvReference() {
        String text = "const key = \"" + Fixtures.openai + "\";";
        Types.SecretFinding finding = Scanner.scanText(text).findings.get(0);
        assertEquals("const key = \"[REDACTED]\";",
                Redactor.applyRedaction(text, finding.start, finding.end, "redacted", ""));
        assertEquals("const key = process.env.OPENAI_API_KEY;",
                Redactor.applyRedaction(text, finding.start, finding.end, "env", "OPENAI_API_KEY"));
        assertEquals("const key = process.env.bad_name;",
                Redactor.applyRedaction(text, finding.start, finding.end, "env", "bad name!"));
    }

    @Test
    void onlyReplacesTheSecretValueKeepingTheRestOfTheLineIntact() {
        String text = "const h = { Authorization: \"Bearer " + Fixtures.bearer + "\", other: 1 };";
        Types.SecretFinding finding = Scanner.scanText(text).findings.get(0);
        String fixed = Redactor.applyRedaction(text, finding.start, finding.end, "redacted", "");
        assertEquals("const h = { Authorization: \"Bearer [REDACTED]\", other: 1 };", fixed);
        assertFalse(fixed.contains(Fixtures.bearer));
    }

    @Test
    void appliesMultipleRedactionsFromTheEndWithoutShiftingOffsets() {
        String text = "const a = \"" + Fixtures.openai + "\";\nconst b = \"" + Fixtures.stripe + "\";\nconst c = 1;";
        List<Types.SecretFinding> findings = Scanner.scanText(text).findings;
        assertEquals(2, findings.size());
        String out = Redactor.applyRedactions(text, findings, "redacted");
        assertEquals("const a = \"[REDACTED]\";\nconst b = \"[REDACTED]\";\nconst c = 1;", out);
        assertFalse(out.contains(Fixtures.openai));
        assertFalse(out.contains(Fixtures.stripe));
    }

    @Test
    void usesPerFindingEnvNamesAndSuggestedEnv() {
        String text = "const a = \"" + Fixtures.openai + "\";\nconst b = \"" + Fixtures.stripe + "\";";
        List<Types.SecretFinding> findings = Scanner.scanText(text).findings;
        String out = Redactor.applyRedactions(text, findings, "env", f -> Redactor.suggestEnvName(text, f));
        assertEquals("const a = process.env.A;\nconst b = process.env.B;", out);

        String withSuggestions = "const value = \"" + Fixtures.openai + "\";";
        List<Types.SecretFinding> f2 = Scanner.scanText(withSuggestions).findings;
        String out2 = Redactor.applyRedactions(withSuggestions, f2, "env", f -> f.suggestedEnv);
        assertEquals("const value = process.env.OPENAI_API_KEY;", out2);
    }

    @Test
    void exposesTheRedactedTokenConstant() {
        assertEquals("[REDACTED]", Redactor.REDACTED_TOKEN);
    }
}
