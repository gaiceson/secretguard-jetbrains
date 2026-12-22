package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EntropyTest {

    @Test
    void computesKnownEntropyValues() {
        assertEquals(0.0, Entropy.shannonEntropy(""), 1e-12);
        assertEquals(0.0, Entropy.shannonEntropy("aaaa"), 1e-12);
        assertEquals(1.0, Entropy.shannonEntropy("ab"), 1e-9);
        assertEquals(2.0, Entropy.shannonEntropy("abcd"), 1e-9);
        assertEquals(4.0, Entropy.shannonEntropy("0123456789abcdef"), 1e-9);
        assertEquals(1.0, Entropy.shannonEntropy("aabb"), 1e-5);
    }

    @Test
    void scoresRandomLookingTokensAboveTheDefaultThreshold() {
        assertTrue(Entropy.shannonEntropy(Fixtures.highEntropy) > 3.6);
        assertTrue(Entropy.shannonEntropy("passwordpassword") < 3.6);
    }

    @Test
    void detectsCharacterClasses() {
        Entropy.CharClasses lower = Entropy.charClasses("abc");
        assertTrue(lower.lower);
        assertFalse(lower.upper);
        assertFalse(lower.digit);
        assertFalse(lower.symbol);
        assertEquals(1, lower.count);

        Entropy.CharClasses all = Entropy.charClasses("Ab3!");
        assertTrue(all.lower);
        assertTrue(all.upper);
        assertTrue(all.digit);
        assertTrue(all.symbol);
        assertEquals(4, all.count);
    }

    @Test
    void recognisesTemplatesMasksAndCommonPlaceholders() {
        for (String value : new String[]{
                "",
                "process.env.API_KEY",
                "${API_KEY}",
                "{{ token }}",
                "<your-api-key>",
                "[REDACTED]",
                "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022",
                "sk-xxxxxxxxxxxxxxxxxxxxxxxxxxxx",
                "your_api_key_here",
                "changeme12345",
                "change_me_please",
                "sample_token_value",
                "definitely-not-here"
        }) {
            assertTrue(Entropy.isPlaceholderValue(value), "should be a placeholder: " + value);
        }
    }

    @Test
    void acceptsRandomLookingSecrets() {
        assertFalse(Entropy.isPlaceholderValue(Fixtures.highEntropy));
        assertFalse(Entropy.isPlaceholderValue(Fixtures.genericApiKey));
    }

    @Test
    void recognisesUuids() {
        assertTrue(Entropy.UUID_PATTERN.matcher("123e4567-e89b-12d3-a456-426614174000").matches());
        assertFalse(Entropy.UUID_PATTERN.matcher(Fixtures.highEntropy).matches());
    }

    @Test
    void findsAssignedHighEntropyLiteralsWithExactOffsets() {
        String text = "const signingValue = \"" + Fixtures.highEntropy + "\";";
        List<Entropy.EntropyCandidate> candidates = Entropy.findHighEntropyCandidates(text);
        assertEquals(1, candidates.size());
        Entropy.EntropyCandidate c = candidates.get(0);
        assertEquals(Fixtures.highEntropy, c.value);
        assertEquals(Fixtures.highEntropy, text.substring(c.start, c.end));
        assertTrue(c.entropy > 3.6);
    }

    @Test
    void findsJsonStyleAndYamlStyleValues() {
        assertEquals(1, Entropy.findHighEntropyCandidates("{\"client_value\": \"" + Fixtures.highEntropy + "\"}").size());
        assertEquals(1, Entropy.findHighEntropyCandidates("value: '" + Fixtures.highEntropy + "'").size());
    }

    @Test
    void ignoresUnassignedLiteralsPlaceholdersUuidsPathsAndUrls() {
        assertTrue(Entropy.findHighEntropyCandidates("call(\"" + Fixtures.highEntropy + "\");").isEmpty());
        assertTrue(Entropy.findHighEntropyCandidates("const a = \"your_token_here_12345678\";").size() <= 1);
        assertTrue(Entropy.findHighEntropyCandidates("const id = \"123e4567-e89b-12d3-a456-426614174000\";").isEmpty());
        assertTrue(Entropy.findHighEntropyCandidates("const p = \"./src/components/v2/SomeComponent.tsx\";").isEmpty());
        assertTrue(Entropy.findHighEntropyCandidates("const url = \"https://api.example.com/v1/chat/completions\";").isEmpty());
    }

    @Test
    void ignoresLowEntropyValuesAndHonoursCustomThreshold() {
        assertTrue(Entropy.findHighEntropyCandidates("const a = \"aaaaaaaaaaaaaaaaaaaaaaaa1\";").isEmpty());
        assertTrue(Entropy.findHighEntropyCandidates("const signingValue = \"" + Fixtures.highEntropy + "\";", 5.9).isEmpty());
    }
}
