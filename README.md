# SecretGuard — Real-time API Key & Secret Leak Blocker (JetBrains plugin)

SecretGuard watches your code as you type, paste and save in IntelliJ IDEA, PyCharm, WebStorm, PhpStorm, GoLand, Rider, CLion, DataGrip and other JetBrains IDEs (2024.1+) and flags API keys, tokens, passwords, private keys and other secrets **before they reach Git history**.

- JetBrains Marketplace: https://plugins.jetbrains.com/plugin/com.ohtoson.secretguard
- GitHub Releases (offline plugin `.zip`): https://github.com/gaiceson/secretguard-jetbrains/releases
- Pro checkout ($19 one-time lifetime license): https://gaiceson.gumroad.com/l/secretguard-pro

Ported one-to-one from the VS Code edition ([gaiceson/secretguard-vscode](https://github.com/gaiceson/secretguard-vscode)): same 48 detection rules, same Shannon-entropy detection, same `.secretguardignore` semantics, same pre-commit guard and the same Gumroad `SecretGuard Pro` license.

---

## Features

| Feature | Free | Pro ($19 one-time lifetime license) |
| --- | :---: | :---: |
| Real-time diagnostics in the editor + Problems panel (inspection runs as you edit/save) | ✅ | ✅ |
| 48 built-in secret patterns (AI providers, cloud, VCS, payments, SaaS, auth, private keys, DB URIs, generic assignments, `.env`-style) | ✅ | ✅ |
| Shannon-entropy detection for unknown high-entropy strings assigned with `=` or `:` | ✅ | ✅ |
| Quick Fix: **Replace with [REDACTED]** / **Replace with process.env.&lt;NAME&gt;** (Alt+Enter) | ✅ | ✅ |
| **Scan Current File**, **Scan Open Tabs**, **Fix All Issues in Current File** | ✅ | ✅ |
| **Scan Workspace (Pro)** — every text file, respects `.secretguardignore`, skips binaries/lock files/oversized files | — | ✅ |
| **Scan Git Staged Changes (Pro)** — exactly what is about to be committed (the Git index) | — | ✅ |
| **Pre-commit secret guard (Pro)** — install/remove a Git `pre-commit` hook that blocks commits containing secrets | — | ✅ |
| **`.secretguardignore` (Pro)** — gitignore-style paths + `rule:<rule-id>` lines that disable rules | — | ✅ |
| **Custom regex rules (Pro)** — name + regex + severity, with `(?i)` case-insensitive prefix | — | ✅ |
| **Export Security Audit Report (Pro)** — Markdown or JSON report with masked previews | — | ✅ |
| **Generate .env.example (Pro)** — placeholder variable names for detected secrets (never values) | — | ✅ |

### SecretGuard Pro — $19 one-time lifetime license

👉 **https://gaiceson.gumroad.com/l/secretguard-pro**

After checkout, your Gumroad receipt contains a license key. In the IDE run **Tools → SecretGuard → Activate Pro License...**, paste the key, and Pro unlocks immediately. The license is verified with the Gumroad License API at most once every 24 hours and cached locally with a **7-day offline grace** period. Refunds, disputes and chargebacks lock Pro immediately.

---

## Usage

**Tools → SecretGuard** submenu:

- Open Menu (quick picker with every command)
- Scan Current File (`Editor → right-click → SecretGuard: Scan Current File`)
- Scan Open Tabs
- Fix All Issues in Current File (`Editor → right-click`)
- Scan Workspace (Pro) (`Project view → right-click → SecretGuard: Scan Workspace (Pro)`)
- Scan Git Staged Changes (Pro)
- Install Pre-commit Guard (Pro) / Remove Pre-commit Guard (Pro)
- Open/Create .secretguardignore (Pro)
- Manage Custom Regex Rules (Pro)
- Export Security Audit Report (Pro)
- Generate .env.example (Pro)
- Activate Pro License... / Verify License Now / Deactivate Pro License / License Status
- Upgrade to SecretGuard Pro ($19 one-time lifetime license)...
- Settings... (Settings → Tools → SecretGuard)

### Quick Fixes (Free)

Put the caret on a highlighted secret and press **Alt+Enter**:

- `Replace with [REDACTED]` — permanently removes the secret value.
- `Replace with process.env.<NAME>` — the variable name comes from the surrounding assignment (for example `const stripeSecretKey = "…"` → `process.env.STRIPE_SECRET_KEY`, `STRIPE_SECRET_KEY=…` → `process.env.STRIPE_SECRET_KEY`) or from the rule that matched.

### `.secretguardignore`

Placed at the workspace root, `.secretguardignore` uses gitignore-style path patterns and `rule:` directives:

```gitignore
# Paths skipped by workspace scans, live diagnostics and the pre-commit guard
node_modules/
dist/
build/
*.lock

# Disable individual rules (ids are shown in parentheses in diagnostics/reports)
rule:generic-password-assignment
rule:high-entropy-string
```

### Custom regex rules (Pro)

Use **Tools → SecretGuard → Manage Custom Regex Rules (Pro)...** or edit the plugin settings. A rule has a `name`, a `pattern` (Java regular expression without slashes; prefix with `(?i)` for case-insensitive matching) and a `severity` (`error` or `warning`). Custom rules match the whole matched text and appear as `custom:<rule-name>`.

The pre-commit CLI also reads custom rules from `.vscode/settings.json` (`secretguard.customRules`) when present, so a project shared with the VS Code edition uses the same rules.

### Pre-commit secret guard (Pro)

- **Install Pre-commit Guard (Pro)** writes `.git/hooks/pre-commit`, a small POSIX shell script that runs the bundled Java CLI (`com.ohtoson.secretguard.cli.SecretGuardCli --staged`) with the IDE's own Java runtime. Commits containing secrets are blocked; fixes are suggested with masked previews.
- Existing hooks that were not created by SecretGuard are never overwritten without permission — you can back up and replace them explicitly.
- **Remove Pre-commit Guard (Pro)** removes only the SecretGuard hook.
- Emergency bypass: `git commit --no-verify`

### Generate .env.example (Pro)

Scans the workspace and writes (or merges into) `.env.example` at the workspace root: every variable name found in `.env` / `.env.*` files plus an environment name derived from every detected secret (for example `STRIPE_SECRET_KEY=`, `OPENAI_API_KEY=`). **Variable names only — no secret values are ever written.**

### Settings (Settings → Tools → SecretGuard)

| Setting | Default | Description |
| --- | --- | --- |
| Enable real-time secret detection | `true` | Toggle the SecretGuard inspection |
| High-entropy detection | `true` | Flag high-entropy strings assigned to variables/properties |
| Entropy threshold | `3.6` | Minimum Shannon entropy (bits per character, 2.0–6.0) |
| Max file size (KB) | `512` | Files larger than this are skipped (16–5120) |
| Custom regex rules | `[]` | **Pro** — managed with Manage Custom Regex Rules (Pro)... |

---

## Privacy & network use

- **No telemetry** — no analytics, no crash reporting, no remote code, no advertising identifiers.
- Everything is scanned locally on your machine.
- The only network request is Gumroad license verification (`https://api.gumroad.com/v2/licenses/verify`), made when you activate a key or when a due re-check runs (at most once per 24 hours).
- Diagnostics, dialogs and reports show **masked previews only** (typically the first and last few characters); raw secrets are never logged or written to reports.

## Limitations

- Detection is heuristic. Review every finding before rotating a credential, and expect occasional false positives from the generic assignment and entropy rules.
- Workspace scans cover local text files; binary files, lock files, `node_modules` and files over the configured limit are skipped.
- The pre-commit hook requires Git and uses the Java runtime of the installed JetBrains IDE (or `java` on `PATH` as a fallback).
- The pre-commit guard checks staged files; it does not rewrite Git history. Rotate any credential that has already been pushed.
- This environment has no GUI, so the plugin was verified by unit tests + the IntelliJ Plugin Verifier; interactive IDE screens have not been exercised here.

## Build from source

Requirements: JDK 17+ (JDK 17 or 21), internet access for Gradle dependencies, an IntelliJ IDEA installation (2024.1+) for the compile SDK.

```bash
# In build.gradle.kts the local IDE path defaults to /workspace/.local/opt/idea;
# change `local(idePath)` (or pass -PidePath=...) to your IntelliJ IDEA 2024.1+ install directory.
./gradlew test                 # JUnit 5 tests (core logic + plugin descriptor)
./gradlew buildPlugin          # -> build/distributions/secretguard-jetbrains-1.0.0.zip
./gradlew verifyPluginStructure
./gradlew verifyPlugin         # IntelliJ Plugin Verifier: Compatible with IC-241.19416.15
```

### Install the built zip manually

`Settings → Plugins → ⚙ → Install Plugin from Disk…` → pick `secretguard-jetbrains-1.0.0.zip`.

## Project layout

```
src/main/java/com/ohtoson/secretguard/
  core/                  # pure Java, no IDE imports (unit-tested)
    Config.java          # product / Gumroad / defaults
    Types.java           # data types
    Rules.java           # 48 built-in secret rules + env-name hints
    Entropy.java         # Shannon entropy + placeholder heuristics
    Scanner.java         # scanText, custom rules, overlap de-dup, masking
    Ignore.java          # .secretguardignore matcher
    Redactor.java        # [REDACTED] / process.env.NAME quick-fix helpers
    WorkspaceScanner.java# workspace-wide scan
    GitSupport.java      # staged scan + pre-commit hook install/remove + JSONC
    Reports.java         # Markdown / JSON audit report
    EnvExample.java      # .env.example generator
    LicenseLogic.java    # Gumroad verify + 7-day offline grace state machine
    MiniJson.java        # tiny JSON reader/writer
    CustomRules.java     # custom regex rule parsing/validation
  cli/SecretGuardCli.java# pre-commit CLI entry point (pure Java)
  SecretGuardInspection.java   # real-time diagnostics + Quick Fixes
  SecretGuardActions.java      # scan orchestration, notifications, dialogs
  SecretGuardSettingsService.java / SecretGuardLicenseService.java
  SecretGuardConfigurable.java # Settings -> Tools -> SecretGuard
  LicenseUi.java / FindingsDialog.java
  actions/                     # AnAction implementations
src/main/resources/META-INF/plugin.xml, pluginIcon.svg
src/test/java/...              # JUnit 5 tests
```

## License

MIT — see [LICENSE](LICENSE).
