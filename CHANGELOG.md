# Changelog

## 1.0.0 — 2026-12-22

Initial release on JetBrains Marketplace.

- **Free**
  - Real-time secret detection (local inspection) in the editor and Problems panel, with 48 built-in patterns covering AI providers, cloud, version control, payments, messaging/SaaS, auth tokens, private keys, database URIs, generic assignments and `.env`-style secret assignments.
  - Shannon-entropy detection for unknown high-entropy strings assigned with `=` or `:`.
  - Quick Fixes: `Replace with [REDACTED]` and `Replace with process.env.<NAME>` (derived from the surrounding assignment or the rule that matched).
  - Scan Current File, Scan Open Tabs, Fix All Issues in Current File.
  - Settings page (Settings → Tools → SecretGuard) and license activation/verification UI.
- **Pro** ($19 one-time lifetime license via Gumroad, `https://gaiceson.gumroad.com/l/secretguard-pro`)
  - Scan Workspace — every text file, respecting `.secretguardignore`, skipping binaries, lock files and oversized files.
  - Scan Git Staged Changes — checks exactly what is about to be committed.
  - Pre-commit secret guard — installs/removes a Git `pre-commit` hook that blocks commits containing secrets (backups existing hooks only with permission).
  - `.secretguardignore` — gitignore-style paths plus `rule:<rule-id>` lines.
  - Custom regex rules — name + regex + severity, with `(?i)` prefix support.
  - Export Security Audit Report (Markdown / JSON).
  - Generate .env.example — placeholder variable names only, no secret values.
  - License verified via Gumroad License API, re-checked at most once every 24 h, 7-day offline grace; refunds/disputes/chargebacks lock immediately.
- Compatible with IntelliJ IDEA, PyCharm, WebStorm, PhpStorm, GoLand, Rider, RubyMine, CLion, DataGrip 2024.1+ (Community and Ultimate), `since-build=241`, open-ended `until-build`.
- No telemetry; the only network call is Gumroad license verification.
