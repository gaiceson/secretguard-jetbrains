package com.ohtoson.secretguard.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Workspace-wide scanning (Pro): walks a folder, respects `.secretguardignore`, skips
 * binaries / lock files / oversized files and runs the scanner on each text file.
 */
public final class WorkspaceScanner {
    private WorkspaceScanner() {}

    private static final Set<String> BINARY_EXTENSIONS = new HashSet<>(Arrays.asList(Config.BINARY_EXTENSIONS));
    private static final Set<String> SKIPPED_FILE_NAMES = new HashSet<>(Arrays.asList(Config.DEFAULT_SKIPPED_FILE_NAMES));
    private static final Set<String> SKIPPED_DIRS = new HashSet<>(Arrays.asList(Config.ALWAYS_SKIPPED_DIRS));

    public static boolean looksBinary(byte[] buffer) {
        int len = Math.min(buffer.length, 8000);
        for (int i = 0; i < len; i++) {
            if (buffer[i] == 0) return true;
        }
        return false;
    }

    /** Equivalent of Node's path.extname(relPath.toLowerCase()). */
    public static String extensionOf(String relPath) {
        String name = relPath == null ? "" : relPath;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        int dot = name.lastIndexOf('.');
        if (dot <= slash + 1) return ""; // no extension, or dotfile like ".env"
        return name.substring(dot).toLowerCase(java.util.Locale.ROOT);
    }

    public static boolean isBinaryPath(String relPath) {
        return BINARY_EXTENSIONS.contains(extensionOf(relPath));
    }

    public static String toPosixPath(String p) {
        return p == null ? "" : p.replace('\\', '/');
    }

    public static Ignore.SecretIgnoreRules readSecretGuardIgnore(Path root) {
        if (root == null) return Ignore.EMPTY_IGNORE_RULES;
        Path ignorePath = root.resolve(Config.IGNORE_FILE_NAME);
        try {
            if (!Files.isRegularFile(ignorePath)) return Ignore.EMPTY_IGNORE_RULES;
            return Ignore.parseSecretGuardIgnore(Files.readString(ignorePath, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return Ignore.EMPTY_IGNORE_RULES;
        }
    }

    public static Types.WorkspaceScanResult scanWorkspace(Path root) {
        return scanWorkspace(root, new Types.ScanOptions());
    }

    public static Types.WorkspaceScanResult scanWorkspace(Path root, Types.ScanOptions options) {
        if (options == null) options = new Types.ScanOptions();
        Path rootAbs = root.toAbsolutePath().normalize();
        Ignore.SecretIgnoreRules ignore = readSecretGuardIgnore(rootAbs);
        LinkedHashSet<String> disabled = new LinkedHashSet<>();
        if (options.disabledRuleIds != null) disabled.addAll(options.disabledRuleIds);
        disabled.addAll(ignore.disabledRuleIds);
        Types.ScanOptions scanOptions = options.copy();
        scanOptions.disabledRuleIds = new ArrayList<>(disabled);
        int maxBytes = options.maxBytes > 0 ? options.maxBytes : Config.DEFAULT_MAX_FILE_BYTES;

        Types.WorkspaceScanResult result = new Types.WorkspaceScanResult();
        result.root = rootAbs.toString();
        result.scannedAt = System.currentTimeMillis();

        if (Files.exists(rootAbs) && !Files.isDirectory(rootAbs)) {
            result.filesSkipped = 1;
            result.skippedReasons.put("not_a_directory", 1);
            return result;
        }

        walk(rootAbs, "", ignore, scanOptions, maxBytes, result);
        result.filesScanned = result.files.size();
        result.totalFindings = result.findings.size();
        return result;
    }

    private static void skip(Types.WorkspaceScanResult result, String reason) {
        result.filesSkipped++;
        result.skippedReasons.merge(reason, 1, Integer::sum);
    }

    private static void walk(Path dirAbs, String relDir, Ignore.SecretIgnoreRules ignore,
                             Types.ScanOptions scanOptions, int maxBytes, Types.WorkspaceScanResult result) {
        List<Path> entries = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dirAbs)) {
            for (Path p : stream) entries.add(p);
        } catch (IOException | RuntimeException e) {
            skip(result, "unreadable");
            return;
        }
        entries.sort(Comparator.comparing(p -> p.getFileName().toString()));

        for (Path abs : entries) {
            String name = abs.getFileName().toString();
            String rel = relDir.isEmpty() ? name : relDir + "/" + name;
            try {
                if (Files.isSymbolicLink(abs)) {
                    skip(result, "symlink");
                    continue;
                }
                if (Files.isDirectory(abs)) {
                    if (SKIPPED_DIRS.contains(name)) {
                        skip(result, "default_dir");
                        continue;
                    }
                    if (ignore.matcher.ignoresDirectory(rel) || ignore.matcher.ignores(rel)) {
                        skip(result, "ignored");
                        continue;
                    }
                    walk(abs, rel, ignore, scanOptions, maxBytes, result);
                    continue;
                }
                if (!Files.isRegularFile(abs, LinkOption.NOFOLLOW_LINKS)) {
                    skip(result, "other");
                    continue;
                }
                if (SKIPPED_FILE_NAMES.contains(name)) {
                    skip(result, "lockfile");
                    continue;
                }
                if (ignore.matcher.ignores(rel)) {
                    skip(result, "ignored");
                    continue;
                }
                if (isBinaryPath(rel)) {
                    skip(result, "binary");
                    continue;
                }
                long size;
                try {
                    size = Files.size(abs);
                } catch (IOException e) {
                    skip(result, "unreadable");
                    continue;
                }
                if (size > maxBytes) {
                    skip(result, "too_large");
                    continue;
                }
                byte[] buffer;
                try {
                    buffer = Files.readAllBytes(abs);
                } catch (IOException e) {
                    skip(result, "unreadable");
                    continue;
                }
                if (looksBinary(buffer)) {
                    skip(result, "binary");
                    continue;
                }
                String text = new String(buffer, StandardCharsets.UTF_8);
                if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
                Types.ScanResult scan = Scanner.scanText(text, scanOptions);

                Types.FileScanResult fileResult = new Types.FileScanResult();
                fileResult.path = rel;
                fileResult.bytes = buffer.length;
                fileResult.findings = scan.findings;
                fileResult.truncated = scan.truncated;
                result.files.add(fileResult);
                if (scan.truncated) result.truncatedFiles++;
                for (Types.SecretFinding finding : scan.findings) {
                    result.findings.add(Types.WorkspaceFinding.of(finding, rel));
                    result.byRule.merge(finding.ruleId, 1, Integer::sum);
                    if ("error".equals(finding.severity)) result.errors++;
                    else result.warnings++;
                }
            } catch (RuntimeException e) {
                skip(result, "unreadable");
            }
        }
    }

    /** Map of skipped-reason counts (kept mutable LinkedHashMap order). */
    public static Map<String, Integer> emptyReasons() {
        return new LinkedHashMap<>();
    }
}
