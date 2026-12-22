# Verification record — SecretGuard JetBrains plugin 1.0.0

Date: 2026-12-22 (KST) · Project: `digital-products/jetbrains-secretguard/`

## Toolchain

| Item | Value |
| --- | --- |
| JDK | Temurin 17.0.21.1+2 (Gradle daemon/toolchain) |
| Gradle | 9.9.4 (wrapper generated: `./gradlew`) |
| IntelliJ Platform Gradle Plugin | `org.jetbrains.intellij.platform` 2.20.1 |
| Base IDE | Local IntelliJ IDEA Community 2024.1.7 — `IC-241.19416.15` (`/workspace/.local/opt/idea`, override with `-PidePath=...`) |
| IntelliJ Plugin Verifier | 1.411 |

## Commands and results

| Command | Result |
| --- | --- |
| `gradle test` | **BUILD SUCCESSFUL — 113 tests, 113 passed, 0 failed, 0 skipped** |
| `gradle buildPlugin` | **BUILD SUCCESSFUL** → `build/distributions/secretguard-jetbrains-1.0.0.zip` (162,742 bytes) |
| `gradle verifyPluginStructure` | **BUILD SUCCESSFUL** (plugin.xml id/name/vendor/description/change-notes/idea-version/extensions/actions and zip layout valid) |
| `gradle verifyPlugin` | **Compatible** against `IC-241.19416.15`; **0** deprecated API usages. Dynamic plugin eligible. |

Artifact SHA-256 (identical after a rebuild from the final commit, and identical to the GitHub release asset and the Marketplace upload):

`8e1113a5b8eca2a748b78702eab224bd175302690346f1007e26bd884f4999ff`

Zip layout:
```
secretguard-jetbrains/
└── lib/secretguard-jetbrains-1.0.0.jar   (87 entries: classes + META-INF/plugin.xml + META-INF/pluginIcon.svg)
```
Patched `plugin.xml` inside the jar: `<version>1.0.0</version>`, `<id>com.ohtoson.secretguard</id>`, `<idea-version since-build="241" />` (no `until-build` → open-ended), `<name>SecretGuard - Real-time API Key &amp; Secret Leak Blocker</name>`.

## JetBrains Marketplace-side verification (after upload)

The Marketplace scheduled its own Plugin Verifier runs and they finished within ~2 minutes of upload:

| IntelliJ IDEA | Verdict |
| --- | --- |
| 2024.1.7 | Success — Compatible |
| 2024.2.6 | Success — Compatible |
| 2024.3.7.1 | Success — Compatible |
| 2025.1.7.2 | Success — Compatible |
| 2025.2.6.6 | Success — Compatible |
| 2025.3.6.4 | Success — Compatible |
| 2026.1.5.3 | Success — Compatible |
| 2026.2.7 | Success — Compatible |
| 2026.3.2 | Warnings — Compatible. 1 usage of deprecated API |

## Test coverage (JUnit 5, 113 tests in 13 classes)

- `RulesTest` — 48 built-in rules with unique ids/names/descriptions/categories/severities; env-name hint for every rule (+ entropy); a positive sample for every rule detected with the expected rule id; exact secret range for capturing groups; benign samples produce zero findings; placeholder assignments ignored.
- `ScannerTest` — 1-based line/column, masked previews (raw secret never in the finding JSON), `maskSecret`, multiple findings/severities/byRule, overlap de-dup (OpenRouter over OpenAI prefix, DB URI over URL password, private key block over header, explicit rule over entropy), `disabledRuleIds`, entropy toggle + threshold, truncation at `maxBytes`, custom regex rules incl. `(?i)` prefix and invalid patterns, zero-length regex safety, suggested env names.
- `EntropyTest` — Shannon entropy known values, char classes, placeholder heuristics, UUID pattern, `findHighEntropyCandidates` (assigned literals, JSON/YAML forms, paths/URLs/UUIDs/placeholders rejected, custom threshold).
- `IgnoreTest` — path normalization, `rule:` line splitting, globs/`dir/`/anchors/`**`/`?`/`!` negation, `ignoresDirectory`, empty input.
- `RedactorTest` — identifier → UPPER_SNAKE_CASE, sanitize, `suggestEnvName` from JS/TS/env/JSON/typed assignments and rule-hint fallback, `[REDACTED]` and `process.env.NAME` replacement (quotes removed), multiple redactions from the end, per-finding env names.
- `CustomRulesTest` — parsing valid/malformed items, severity normalization, pattern validation (empty/too long/invalid/`(?i)`), ids (incl. Korean name → `custom:rule`), JSON round-trip.
- `WorkspaceTest` — workspace walk, `.secretguardignore` paths + `rule:` lines, default-skipped dirs, lockfiles, binary extension, NUL-byte binary, `maxFileBytes` + skipped reasons, line/column + error/warning counts, custom rules on/off, missing directory, binary-path detection, ignore read.
- `GitTest` — non-git folder, staged-only scan (not working tree), staged content used even after the working file is fixed, `.secretguardignore` + `.vscode/settings.json` custom rules (JSONC), clean repo, hook script contents, install/detect/remove hook + executable bit, foreign-hook protection + backup on force, refuse foreign hook removal, JSONC parser.
- `CliTest` — argument parsing, non-git skip (exit 0), clean staged pass (exit 0), blocked commit (exit 1, masked previews only, raw secret never printed, `--no-verify` hint), ignore + custom rules respected, **end-to-end**: installs the hook with the real java + plugin jar path, `git commit` with a staged Stripe key is blocked by the hook, then a fixed file commits successfully, then the hook is removed.
- `ReportTest` — Markdown report (headings, summary table, per-file tables, masked previews, no raw secrets, clean result variant), JSON report (parsed with MiniJson: fields, findings, no raw secrets), file-safe timestamp.
- `EnvExampleTest` — `.env` file name detection, placeholder names from workspace secrets (names only, no values, includes `.env` variable names), merge into existing `.env.example` without duplicating, unchanged when nothing missing, `export` line parsing.
- `LicenseLogicTest` — product config wired to `lBZzue4hhJ1LvcYE6du5rg==` / `https://gaiceson.gumroad.com/l/secretguard-pro`, key normalization, verify body, valid purchase → active, product mismatch, refunded/disputed/chargebacked revoked, subscription ended/failed/cancelled (past vs future `endsAt`), HTTP 404/400/429/500/0/JSON handling, 7-day offline grace, grace requires same key, revocation locks immediately, offline flag cleared after re-verify, 24 h re-verify schedule, status descriptions.
- `PluginDescriptorTest` — `META-INF/plugin.xml`: id, name (no em dash), vendor (Ohtoson + URL), description (>500 chars: Free/Pro/$19/REDACTED/process.env./.secretguardignore/pre-commit/.env.example/48 patterns/Gumroad/api.gumroad.com/No telemetry/MIT), change-notes, `since-build=241`, no `until-build`, `com.intellij.modules.platform`, notificationGroup `SecretGuard`, 2 applicationServices, applicationConfigurable, `localInspection` (shortName `SecretGuardSecrets`, groupName SecretGuard, enabledByDefault), all 18 action ids, `SecretGuard.ToolsGroup` (ToolsMenu) references all 18, EditorPopupMenu (`ScanCurrentFile`, `FixAllInFile`) / ProjectViewPopupMenu (`ScanWorkspace`), `pluginIcon.svg` 40×40; project docs (README, CHANGELOG, MIT LICENSE); source code only references allowed endpoints and has no telemetry references.

## Live external checks

- **Gumroad License API** (dummy key, 2026-12-22): `POST https://api.gumroad.com/v2/licenses/verify` with `product_id=lBZzue4hhJ1LvcYE6du5rg==`, `license_key=00000000-00000000-00000000-00000000`, `increment_uses_count=false` → **HTTP 404** `{"success":false,"message":"That license does not exist for the provided product."}` — expected for an invalid key; proves the product_id is live and wired to the license API. Public page `https://gaiceson.gumroad.com/l/secretguard-pro` → HTTP 200.
- **Pre-commit hook end-to-end on the sample project**: hook installed by `GitSupport.installPreCommitHook` (using the plugin's own jar path + Java), `git commit` blocked with exit code 1 and the real CLI output listing 7 masked findings (6 errors, 1 warning); the generated `.env.example` contained 8 placeholder variable names and no secret values. (`evidence/screenshots/secretguard-03-precommit-env-example.png` renders that real output.)

## Not verified in this environment

- **Live IDE GUI run**: the sandbox has no display server (headless Linux), so the plugin was not loaded into a running IntelliJ IDEA window. The real-time inspection, Quick Fix popups, settings page and dialogs are compiled against 2024.1.7 and pass the Plugin Verifier (local + JetBrains Marketplace runs), but were not exercised interactively.
  - The three Marketplace screenshots are therefore **rendered feature previews** (HTML/CSS → Chromium) whose text (rule names, ids, masked previews, env names, pre-commit output, `.env.example` content) comes from the real SecretGuard engine run on a sample project (`evidence/screenshots/`, generator `evidence/preview-src/make_previews.py`). They are labelled as rendered previews in the image footer and in the docs.
- **Live Gumroad license activation with a real purchase key**: covered by unit tests; the live API call above used a dummy key.
- **Windows pre-commit hook**: the hook is a POSIX `#!/bin/sh` script (Git for Windows runs hooks under its bundled sh) with forward-slash path conversion, but was only executed on Linux here.
