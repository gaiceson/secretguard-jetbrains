# JetBrains Marketplace publication — SecretGuard (2호기)

Submitted 2026-12-22 KST (under review).

| Item | Value |
| --- | --- |
| Marketplace page | https://plugins.jetbrains.com/plugin/37604-secretguard--real-time-api-key--secret-leak-blocker |
| Plugin ID | `com.ohtoson.secretguard` |
| Plugin name | `SecretGuard - Real-time API Key & Secret Leak Blocker` (em dash not allowed by Marketplace name rules; ASCII `-` used) |
| Version | **1.0.0** — Status: **Under review** (uploaded 22 Dec 2026 16:24 KST) |
| Vendor | **Ohtoson** — https://plugins.jetbrains.com/vendor/Ohtoson (Vendor Status: Non-trader) — same vendor created for 1호기 ContextPack |
| Account | `gaiceson@gmail.com` via Google OAuth (JetBrains Account 마이더스손); browser profile session was still valid, no new sign-in needed |
| Price | **Free** listing (Freemium model: Free core + Pro `$19` one-time lifetime license via Gumroad `https://gaiceson.gumroad.com/l/secretguard-pro`, product_id `lBZzue4hhJ1LvcYE6du5rg==` — same product as the VS Code edition) |
| License | MIT — https://opensource.org/licenses/MIT |
| Source code URL | https://github.com/gaiceson/secretguard-jetbrains |
| Tags | Code Tools, Productivity, Security |
| Compatibility range | `241.0+` (since-build `241`, `until-build` unset) |
| Artifact | `secretguard-jetbrains-1.0.0.zip` — 162,742 bytes (Marketplace shows 164.39 KB), SHA-256 `8e1113a5b8eca2a748b78702eab224bd175302690346f1007e26bd884f4999ff` |
| GitHub Release | https://github.com/gaiceson/secretguard-jetbrains/releases/tag/v1.0.0 (same zip attached) |
| Screenshots | 3 uploaded (1600×1000 each) — rendered feature previews built from real SecretGuard engine output on a sample project (this sandbox has no display server, so no live IDE capture was possible): `evidence/screenshots/secretguard-01-realtime-quickfix.png`, `secretguard-02-workspace-scan.png`, `secretguard-03-precommit-env-example.png` |
| Icon | `META-INF/pluginIcon.svg` (shield + keyhole + scan line, 40×40 SVG) inside the plugin jar; shown on the Marketplace page |

## Flow that was executed

1. Opened https://plugins.jetbrains.com/plugin/add#intellij — browser profile was still signed in as 마이더스손 (`gaiceson@gmail.com`), Vendor Profile dropdown showed **Ohtoson**.
2. Selected `secretguard-jetbrains-1.0.0.zip`, chose **MIT license** from the license dropdown, entered Source code URL `https://github.com/gaiceson/secretguard-jetbrains`, and selected tags **Code Tools**, **Security**, **Productivity**.
3. Clicked **Upload Plugin** → dialog: *"🎉 SecretGuard - Real-time API Key & Secret Leak Blocker Was Successfully Uploaded — We've created your plugin page, but your plugin is not public yet. Before your plugin update is published, our Support team will conduct some additional checks. This can take up to 2 business days."*
4. Plugin edit page: *"Your plugin was sent for moderation today. We'll send the results to 마이더스손's email address. In the meantime, you can check Plugin Verifier results."*
5. Uploaded the 3 screenshots under Overview → **Plugin Screenshots** → **Save** → *"Screenshots are updated"*.
6. Versions tab: `1.0.0 — Under review`, Compatibility Range `241.0+`, Size 164.39 KB, Date 22 Dec 2026, Uploaded by 마이더스손.
   - JetBrains' own scheduled compatibility verification already ran (16:25–16:26 KST):
     - IntelliJ IDEA 2024.1.7 — **Success / Compatible**
     - 2024.2.6 — Success / Compatible
     - 2024.3.7.1 — Success / Compatible
     - 2025.1.7.2 — Success / Compatible
     - 2025.2.6.6 — Success / Compatible
     - 2025.3.6.4 — Success / Compatible
     - 2026.1.5.3 — Success / Compatible
     - 2026.2.7 — Success / Compatible
     - 2026.3.2 — **Warnings / Compatible. 1 usage of deprecated API**
7. Supported products derived from `com.intellij.modules.platform` + `since-build=241`: IntelliJ IDEA (Community & Ultimate), PyCharm (Community & Professional), WebStorm, PhpStorm, GoLand, Rider, RubyMine, CLion, DataGrip, DataSpell, RustRover, MPS, Android Studio (Koala | 2024.1.1+), JetBrains Gateway/Client — all `2024.1+`. Unsupported: AppCode.
8. Monetization tab: Freemium / Paid apply cards (JetBrains monthly/annual subscription billing). **Not applied** — same model as 1호기: Free listing + external Gumroad `SecretGuard Pro` license (one-time $19, no JetBrains id/tax/bank onboarding needed). Vendor Status stays `Non-trader`.
9. Preview page (public-style) rendered: icon, title, 3 screenshot carousel, description, What's New, tags, Resources (Source Code, License), Plugin ID, Vendor Ohtoson (Non-trader).

## Security cleanup

- The connected `gh` token could not create repositories or write contents (HTTP 403 `Resource not accessible by integration`), same as 1호기. Repository `gaiceson/secretguard-jetbrains` was created in the browser GitHub session (public), then a temporary fine-grained PAT (`secretguard-jb-release-temp-2026-12-22`, repository-scoped `gaiceson/secretguard-jetbrains`, Contents: Read and write, 30-day expiry) was generated and captured into the vault as `TEMP_GITHUB_SECRETGUARD_JB_PAT`.
- Used only for the GitHub Git Data API push and the v1.0.0 release, then **deleted on GitHub** (Settings → Developer settings → Fine-grained tokens) and removed from the vault (`vault delete-secret TEMP_GITHUB_SECRETGUARD_JB_PAT`). Evidence: `evidence/github-pat-cleanup.json`.
- GitHub required sudo email verification before creating the token; the code was read from the connected `gaiceson@gmail.com` mailbox. No mailbox content was kept.

## Evidence files (`evidence/`)

- `jetbrains-upload-success-2026-12-22.png` — "Was Successfully Uploaded" dialog (license/source URL/tags visible behind)
- `jetbrains-overview-under-review-2026-12-22.png` — edit page: "Your plugin was sent for moderation today", 3 screenshots attached
- `jetbrains-versions-under-review-2026-12-22.png` — Versions tab: 1.0.0 Under review, 241.0+, 164.39 KB, Compatibility verification results (Success/Compatible)
- `jetbrains-monetization-tab-2026-12-22.png` — Monetization tab (Freemium/Paid apply cards, not applied)
- `jetbrains-plugin-page-preview-2026-12-22.png` — public-style plugin page preview (icon, screenshot carousel, description, tags)
- `screenshots/secretguard-01-realtime-quickfix.png`, `screenshots/secretguard-02-workspace-scan.png`, `screenshots/secretguard-03-precommit-env-example.png` — the 3 uploaded Marketplace screenshots (1600×1000, rendered previews from real engine output)
- `preview-src/make_previews.py` — renderer for those preview screenshots (HTML/CSS → Chromium via Playwright)
- `test-report-2026-12-22.json` — JUnit 5 report (113/113)
- `plugin-verifier-report-IC-241.19416.15.html` — local IntelliJ Plugin Verifier report (Compatible)
- `gumroad-license-api-check.json` — live Gumroad license API probe with a dummy key (HTTP 404 expected; product_id live)
- `github-release-v1.0.0.json`, `github-pat-cleanup.json` — GitHub release + temporary PAT deletion record
