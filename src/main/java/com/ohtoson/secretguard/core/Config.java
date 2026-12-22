package com.ohtoson.secretguard.core;

/**
 * SecretGuard - Real-time API Key &amp; Secret Leak Blocker.
 * Central product / licensing / network / scanning configuration.
 */
public final class Config {
    private Config() {}

    public static final String PLUGIN_ID = "com.ohtoson.secretguard";
    public static final String PRODUCT_NAME = "SecretGuard";
    public static final String PRODUCT_VERSION = "1.0.0";
    public static final String VENDOR = "Ohtoson";
    public static final String AUTHOR_URL = "https://github.com/gaiceson";
    public static final String REPOSITORY_URL = "https://github.com/gaiceson/secretguard-jetbrains";

    /** Gumroad product (Pro, $19 one-time lifetime license) - shared with the VS Code edition. */
    public static final String GUMROAD_PRODUCT_PERMALINK = "secretguard-pro";
    public static final String GUMROAD_PRODUCT_URL = "https://gaiceson.gumroad.com/l/" + GUMROAD_PRODUCT_PERMALINK;
    public static final String GUMROAD_PRODUCT_ID = "lBZzue4hhJ1LvcYE6du5rg==";
    public static final String GUMROAD_VERIFY_URL = "https://api.gumroad.com/v2/licenses/verify";
    public static final String PRO_PRICE_LABEL = "$19 one-time lifetime license";

    /** 7-day offline grace cache for a previously verified Pro license. */
    public static final long OFFLINE_GRACE_MS = 7L * 24 * 60 * 60 * 1000;
    /** Re-check a stored license with Gumroad at most once every 24 hours. */
    public static final long REVERIFY_INTERVAL_MS = 24L * 60 * 60 * 1000;
    /** License HTTP request timeout. */
    public static final int LICENSE_REQUEST_TIMEOUT_MS = 15000;

    /** Diagnostics / scanning defaults. */
    public static final String DIAGNOSTIC_SOURCE = "SecretGuard";
    public static final String IGNORE_FILE_NAME = ".secretguardignore";
    public static final int DEFAULT_MAX_FILE_BYTES = 512 * 1024;
    public static final double DEFAULT_ENTROPY_THRESHOLD = 3.6;
    public static final int DEFAULT_ENTROPY_MIN_LENGTH = 20;
    public static final int DEFAULT_ENTROPY_MAX_LENGTH = 160;

    /** Git pre-commit guard. */
    public static final String HOOK_MARKER = "SecretGuard pre-commit guard";
    public static final String HOOK_FILE_NAME = "pre-commit";
    public static final String CLI_MAIN_CLASS = "com.ohtoson.secretguard.cli.SecretGuardCli";

    /** Workspace-walk defaults. */
    public static final String[] ALWAYS_SKIPPED_DIRS = {
            ".git", ".hg", ".svn", ".cache", ".next", ".nuxt", ".turbo", ".vscode-test", "node_modules"
    };

    public static final String[] DEFAULT_SKIPPED_FILE_NAMES = {
            "package-lock.json",
            "npm-shrinkwrap.json",
            "yarn.lock",
            "pnpm-lock.yaml",
            "bun.lockb",
            "composer.lock",
            "Cargo.lock",
            "poetry.lock",
            "Gemfile.lock",
            "flake.lock"
    };

    public static final String[] BINARY_EXTENSIONS = {
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".bmp", ".ico", ".psd",
            ".pdf", ".zip", ".gz", ".tgz", ".bz2", ".xz", ".7z", ".rar", ".vsix",
            ".exe", ".dll", ".so", ".dylib", ".class", ".jar", ".war", ".o", ".a", ".wasm",
            ".mp3", ".mp4", ".m4a", ".wav", ".ogg", ".flac", ".mov", ".avi", ".mkv", ".webm",
            ".woff", ".woff2", ".ttf", ".otf", ".eot",
            ".sqlite", ".db", ".bin", ".dat", ".pyc", ".pyo", ".node"
    };

    /** Report export. */
    public static final String REPORT_FILE_PREFIX = "SecretGuard-Report";
    public static final String ENV_EXAMPLE_FILE_NAME = ".env.example";

    /** Default template written when the user creates .secretguardignore. */
    public static final String DEFAULT_IGNORE_TEMPLATE =
            "# SecretGuard ignore file (gitignore-style patterns).\n"
            + "# Matching paths are skipped by workspace scans, live diagnostics and the pre-commit guard.\n"
            + "# Use \"rule:<rule-id>\" on its own line to disable a rule for this workspace\n"
            + "# (for example: rule:generic-password-assignment).\n"
            + "node_modules/\n"
            + "dist/\n"
            + "build/\n"
            + "coverage/\n"
            + "*.lock\n"
            + "package-lock.json\n"
            + "yarn.lock\n"
            + "pnpm-lock.yaml\n";
}
