package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IgnoreTest {

    @Test
    void normalizesRelativePaths() {
        assertEquals("src/config.ts", Ignore.normalizeRelativePath(".\\src\\config.ts"));
        assertEquals("src/app.ts", Ignore.normalizeRelativePath("./src//app.ts"));
        assertEquals("leading/slash", Ignore.normalizeRelativePath("/leading/slash"));
    }

    @Test
    void splitsRuleLinesOutOfPathPatterns() {
        Ignore.SecretIgnoreRules parsed = Ignore.parseSecretGuardIgnore(String.join("\n",
                "# comment",
                "",
                "node_modules/",
                "dist/**",
                "rule:generic-password-assignment",
                "rule: high-entropy-string, generic-api-key-assignment",
                "*.log"));
        assertEquals(3, parsed.patternCount);
        assertEquals(List.of("generic-password-assignment", "high-entropy-string", "generic-api-key-assignment"),
                parsed.disabledRuleIds);
        assertTrue(parsed.matcher.ignores("node_modules/pkg/index.js"));
        assertTrue(parsed.matcher.ignores("dist/bundle.js"));
        assertFalse(parsed.matcher.ignores("src/app.ts"));
        assertTrue(parsed.matcher.ignores("debug.log"));
    }

    @Test
    void returnsEmptyRulesForEmptyInput() {
        Ignore.SecretIgnoreRules parsed = Ignore.parseSecretGuardIgnore("");
        assertEquals(0, parsed.patternCount);
        assertTrue(parsed.disabledRuleIds.isEmpty());
        assertFalse(parsed.matcher.ignores("anything.ts"));
        assertEquals(0, Ignore.parseSecretGuardIgnore(null).patternCount);
    }

    @Test
    void matchesDirectoriesGlobsAnchorsAndNegations() {
        Ignore.IgnoreMatcher matcher = Ignore.IgnoreMatcher.fromLines(String.join("\n",
                "build/", "*.min.js", "/root-only.txt", "src/**/*.test.ts", "*.log", "!keep.log", "logs/"));
        assertTrue(matcher.ignores("build"));
        assertTrue(matcher.ignores("build/output.js"));
        assertTrue(matcher.ignores("sub/build/output.js"));
        assertTrue(matcher.ignores("app.min.js"));
        assertTrue(matcher.ignores("nested/app.min.js"));
        assertTrue(matcher.ignores("root-only.txt"));
        assertFalse(matcher.ignores("nested/root-only.txt"));
        assertTrue(matcher.ignores("src/a/b/thing.test.ts"));
        assertTrue(matcher.ignores("src/thing.test.ts"));
        assertTrue(matcher.ignores("debug.log"));
        assertFalse(matcher.ignores("keep.log"));
        assertTrue(matcher.ignores("logs/app.txt"));
    }

    @Test
    void ignoresDirectoryReportsOnlyTheDirectoryPathItself() {
        Ignore.IgnoreMatcher matcher = Ignore.IgnoreMatcher.fromLines("node_modules/\n*.log\nrule:jwt");
        assertTrue(matcher.ignoresDirectory("node_modules"));
        assertFalse(matcher.ignoresDirectory("node_modules/pkg"));
    }

    @Test
    void parsesCommentsAndBlankLinesOut() {
        assertEquals(1, Ignore.parseIgnoreLines("# c\n\n  \n*.env").size());
    }
}
