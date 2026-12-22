package com.ohtoson.secretguard.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Shared data types for SecretGuard core logic (pure Java, no IDE imports). */
public final class Types {
    private Types() {}

    public static final String SEVERITY_ERROR = "error";
    public static final String SEVERITY_WARNING = "warning";
    public static final String CONFIDENCE_HIGH = "high";
    public static final String CONFIDENCE_MEDIUM = "medium";

    /** Optional extra test that can reject false positives for a matched value. */
    public interface Validator {
        boolean validate(String secret, String fullMatch);
    }

    /** User-defined regex rule (Pro). */
    public static final class CustomRule {
        public String name = "";
        public String pattern = "";
        public String severity = SEVERITY_WARNING;

        public CustomRule() {}

        public CustomRule(String name, String pattern, String severity) {
            this.name = name == null ? "" : name;
            this.pattern = pattern == null ? "" : pattern;
            this.severity = SEVERITY_ERROR.equals(severity) ? SEVERITY_ERROR : SEVERITY_WARNING;
        }
    }

    /** A built-in (or compiled custom) detection rule. */
    public static final class SecretRule {
        public String id = "";
        public String name = "";
        public String category = "";
        public String description = "";
        public Pattern pattern;
        public String severity = SEVERITY_WARNING;
        public String confidence = CONFIDENCE_MEDIUM;
        /** Capturing group index that holds the exact secret value (default 0 = whole match). */
        public int secretGroup = 0;
        public Validator validate;
    }

    public static class SecretFinding {
        public String ruleId = "";
        public String ruleName = "";
        public String category = "";
        public String severity = SEVERITY_WARNING;
        public String confidence = CONFIDENCE_MEDIUM;
        public String description = "";
        /** Offset of the secret value inside the scanned text. */
        public int start;
        public int end;
        /** 1-based line of the start of the secret value. */
        public int line;
        /** 1-based column of the start of the secret value. */
        public int column;
        /** 1-based line of the end of the secret value. */
        public int endLine;
        /** 1-based column (exclusive) of the end of the secret value. */
        public int endColumn;
        /** Masked preview such as "sk-p\u20264f9a" - never the raw secret. */
        public String preview = "";
        /** Length in characters of the secret value. */
        public int length;
        /** Shannon entropy of the secret value (bits per character). */
        public double entropy;
        /** Suggested environment variable name derived from the surrounding assignment (e.g. STRIPE_SECRET_KEY). */
        public String suggestedEnv = "";
    }

    public static final class WorkspaceFinding extends SecretFinding {
        public String path = "";

        public static WorkspaceFinding of(SecretFinding f, String path) {
            WorkspaceFinding w = new WorkspaceFinding();
            w.ruleId = f.ruleId;
            w.ruleName = f.ruleName;
            w.category = f.category;
            w.severity = f.severity;
            w.confidence = f.confidence;
            w.description = f.description;
            w.start = f.start;
            w.end = f.end;
            w.line = f.line;
            w.column = f.column;
            w.endLine = f.endLine;
            w.endColumn = f.endColumn;
            w.preview = f.preview;
            w.length = f.length;
            w.entropy = f.entropy;
            w.suggestedEnv = f.suggestedEnv;
            w.path = path;
            return w;
        }
    }

    public static final class ScanOptions {
        public List<CustomRule> customRules = new ArrayList<>();
        /** Rule ids disabled through `rule:<id>` lines in `.secretguardignore`. */
        public List<String> disabledRuleIds = new ArrayList<>();
        public boolean enableEntropy = true;
        public double entropyThreshold = Config.DEFAULT_ENTROPY_THRESHOLD;
        /** Files / text larger than this many bytes (chars) are skipped or truncated. */
        public int maxBytes = Config.DEFAULT_MAX_FILE_BYTES;

        public ScanOptions copy() {
            ScanOptions o = new ScanOptions();
            o.customRules = customRules == null ? new ArrayList<>() : new ArrayList<>(customRules);
            o.disabledRuleIds = disabledRuleIds == null ? new ArrayList<>() : new ArrayList<>(disabledRuleIds);
            o.enableEntropy = enableEntropy;
            o.entropyThreshold = entropyThreshold;
            o.maxBytes = maxBytes;
            return o;
        }
    }

    public static final class ScanResult {
        public List<SecretFinding> findings = new ArrayList<>();
        public int scannedBytes;
        public boolean truncated;
        public Map<String, Integer> byRule = new LinkedHashMap<>();
        public int errors;
        public int warnings;
    }

    public static final class FileScanResult {
        /** Relative POSIX path from the workspace root. */
        public String path = "";
        public int bytes;
        public List<SecretFinding> findings = new ArrayList<>();
        public boolean truncated;
    }

    public static final class WorkspaceScanResult {
        public String root = "";
        public long scannedAt;
        public int filesScanned;
        public int filesSkipped;
        public Map<String, Integer> skippedReasons = new LinkedHashMap<>();
        public List<FileScanResult> files = new ArrayList<>();
        public List<WorkspaceFinding> findings = new ArrayList<>();
        public int totalFindings;
        public int errors;
        public int warnings;
        public Map<String, Integer> byRule = new LinkedHashMap<>();
        public int truncatedFiles;
    }

    public static final class StagedScanResult {
        public String root = "";
        public boolean isGitRepo;
        public long scannedAt;
        public int filesScanned;
        public List<FileScanResult> files = new ArrayList<>();
        public List<WorkspaceFinding> findings = new ArrayList<>();
        public int totalFindings;
        public int errors;
        public int warnings;
        public Map<String, Integer> byRule = new LinkedHashMap<>();
    }
}
