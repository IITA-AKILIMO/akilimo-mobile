# AKILIMO App: Mitigation Plan for Nov 2026 Tester Feedback (Nigeria and Tanzania)

*IITA Internal Use*

Source: "AKILIMO App Testing and User Feedback Report" (Nov 2026), 8 findings, 10 screenshots.
Code references below come from a read of the repo. Items marked "Likely" still need reproduction.

## Summary

| Pri | # | Finding | Cause / status | Size |
|---|---|---|---|---|
| P0 | 6 | No recommendations: HTTP 503, "service unreachable" | Compute service outage (systemd refused restart). Queue fallback already added (PRs #117, #614). **Open:** fix restart policy, alerts | S-M (service fix, verify fallback) |
| P0 | 4 | Nigeria: app stops at "typical cassava yield" | Likely fixed 30 Nov (PRs #599, #600). **Open:** upgrade test from a pre-fix build | S |
| P1 | 5 | Foreign-country starch factories listed | **Fixed** on branch `fix/starch-factories-by-country` (commit `c79f0eed`), not merged. Confirm API sends short country codes (NG, TZ) | Done |
| P1 | 3a | Urea and NPK 15:15:15 missing | Country fertilizer catalogue (API data and/or seed) | S-M |
| P1 | 3b | "4 of 4 steps done" while steps incomplete | **Fixed** for all steps whose answer can be checked: fertilisers, investment, yield, cassava market, maize performance, dates, maize and sweet potato markets, manual tillage. Tractor access and weed control keep the stored flag (uncommitted for the last four) | Done |
| P1 | 8 | English and Kiswahili mixed | Missing or untranslated strings in `values-sw-rTZ`; server-supplied labels | M |
| P2 | 7 | Language selection not at start | **Fixed** (uncommitted): language is now the first page of the first-run wizard | Done |
| P2 | 1 | Onboarding too long | Partly **fixed** (uncommitted): recommendation language hidden on first run, one-line reason under each page. Required fields kept as they are (decided); disclaimer length still open | S-M |
| P2 | 2 | Guest access unclear | Guest use confirmed in app and API. **Fixed** (uncommitted): start-up dialog is now guest-first. Still English only (see #8) | Done |

## P0 (release blockers)

### 6. Recommendation generation fails (503)
**Root cause (confirmed by the service owner):** the compute service was down during testing because systemd refused to restart it. The 503 was an outage, not an app or payload defect. A queue fallback for users was added in response (PRs #117 and #614).

1. **Fix the service restart (backend).** Find why systemd refused the restart (likely the start-limit: `StartLimitBurst`/`StartLimitIntervalSec`, a failed dependency or a crash loop). Fix the root cause, set `Restart=on-failure` with sensible `RestartSec` and start limits, and test by killing the process.
2. **Confirm the fallback reaches testers.** **Confirmed by the user: the testers' build did not have the queue fallback.** So the testers saw the raw 503 with no fallback, which explains their report; retest with a build that includes #614 (and this branch). Still to do: verify the queued-compute build (#614) is in the build testers use. Test with the service stopped: inputs are kept, the request is queued, the user is told plainly that results will arrive later, and the result is delivered when the service returns (`GetRecommendationViewModel`, `GetRecommendationScreen`).
3. **Monitoring.** Add an uptime check and alert on the compute endpoint, so the team sees an outage before testers do. Alert on the queue backlog too.
4. **Re-run the original failed journeys** in NG and TZ against the recovered service.
5. **Exit criteria.** A recommendation is generated for every use case in both NG and TZ, with and without a simulated outage. Agronomists then validate outputs (the report notes accuracy was never assessed).

### 4. Yield question halts progress (Nigeria)
**Most likely cause (found in code):** older builds saved an `R.drawable` ID in `cassava_yields.image_res`. Drawable IDs change on every build, so after an app update the screen loaded a wrong or missing resource and crashed with `Resources.NotFoundException` as soon as the yield list rendered. The fix (`CassavaYieldScreen` now maps `sortOrder` to a drawable and never reads `imageRes`) landed on 2026-11-30 in commits `7d794715` / `4ff6a16e` (PRs #600, #599). Testers used an older build, which fits.

**Hardening done (uncommitted):** `CassavaYieldViewModel.seedYields` had no error handling, so a failed first-run seed write would have crashed the app on this screen. It now reports to Sentry and falls back to the empty state. New tests cover a missing profile, an empty table (seed request in the farmer's area unit), seeding, and a failing seed.

To close: confirm the fix is in the build you ship (`git tag --contains` shows 34.0.0 and 35.0.0), then test upgrading from a pre-fix build with existing yield rows to the fixed build on a Nigeria profile.

Other hypotheses, if the upgrade test does not reproduce it (`CassavaYieldScreen`, `CassavaYieldViewModel`):
- `loadData` returns silently when the user profile is missing, leaving an empty list and a dead-end screen.
- The first-run seed path (`seedRequest` → `seedYields` → `saveAll`) may loop or fail if `saveAll` throws. There is no try/catch, so an exception would crash the app.
- `saveSelection` falls back to `error("No profile for current user")`, which is only caught and shown as a snackbar.
- Nigeria-specific: check the area unit (`EnumAreaUnit`) and the `amountLabelRes` mapping for NG users.

Steps:
1. Get the supporting video and Sentry events for the test dates (the code already calls `Sentry.captureException`).
2. Reproduce with a Nigeria profile on a fresh install, then on an upgraded install (old `CassavaYield.imageRes` rows are noted in the code comment).
3. Fix, then add a ViewModel unit test for the failing path (empty profile, empty table, seed failure).
4. Exit criteria: select, save and continue to the next step with no interruption, on fresh and upgraded installs.

## P1 (correctness)

### 5. Starch factories not filtered by country
- **Status: fixed** in `CassavaMarketViewModel` (reads `observeByCountry(user.enumCountry.name)`), with a unit test for a Tanzania farmer. Branch `fix/starch-factories-by-country`, not yet merged. Still to check: the API's `country_code` values match the enum names.
- **Cause, confirmed in code.** `StarchFactoryWorker` fetches every factory with no country filter and stores all of them. `CassavaMarketViewModel` then collects `factoryRepo.observeAll()` (line ~106), so every country's factories are shown. `observeByCountry` already exists in the repo and DAO (`country_code`, active only, sorted).
- Fix: use `observeByCountry(user.enumCountry.code)` and re-collect when the profile country changes.
- Check that `StarchFactory.countryCode` values are stored in the same format the query expects (for example "NG" vs "Nigeria").
- Test: ViewModel test with NG and TZ factories. Change country and confirm the list changes.

### 3a. Missing fertilisers (Urea, NPK 15:15:15)
- The list is `fertilizerRepo.observeByCountry(country)`, so the data is missing or mis-tagged for the country. This is not a UI issue.
- App side checked: `getFertilizers` fetches everything unfiltered and the screen filters by country, so the app is not dropping them. Also check the CIM/CIS flows, which filter by availability flags.
- Steps: compare the API fertiliser catalogue for NG and TZ against the agronomy team's list. Fix the data at source (API and seed), and check the app's refresh worker picks up changes (`DataRefresher`).
- Needs from agronomy: the approved fertiliser list per country.
- **Likely cause found (API repo, `database/seeders/data/price_catalogue.csv`):** the API lists only fertilisers with an **active** price in the country (`onlyWithActivePrice`). In Nigeria, **Urea** (row 1, N50,000 per 50 kg, IFDC, 2 Jun 2026, medium confidence) and **NPK 15:15:15** (row 5, N46,900, Indorama price list, undated, low confidence) are both `draft`, so they are hidden. Tanzania Urea is `active`. The app is not at fault.
- **Decision needed (owner/agronomy):** review and activate these two NG prices (Default prices admin or the CSV and a migration). NPK 17:17:17 NG is already active but uses the 15:15:15 price as a proxy, which is odd while 15:15:15 itself is hidden. Also confirm with the testers which country they saw this in. Not changed.
- **Done in the API repo (uncommitted, not run):** migration `2026_12_04_000001_activate_ng_urea_and_npk_15_15_15_prices` sets NG `urea` and NG `NPK151515` to active with a history entry (no reviewer recorded), and the seed CSV rows are set to `active` for fresh databases. Only rows still in draft change; rollback returns them to draft. It skips the admin's reviewer step, so someone should still check the two figures against a supplier (NPK 15:15:15 is low confidence, undated source). Deploy needs `php artisan migrate`.

### 3b. Progress shows complete when it is not
- **Status: fixed.** New `StepStatusResolver` (used by `UseCaseScreen` through `AdviceCompletionViewModel`) counts a step as COMPLETED only when its stored flag is set **and** its answer is still saved. Otherwise it shows IN_PROGRESS. It re-checks every time the screen is shown again. Covered: fertilisers (all three flows), investment amount, cassava yield, cassava market outlet, maize performance, planting and harvest dates, maize and sweet potato market outlets (matched by market type), manual tillage cost. Unit tests added.
- **Not covered by design:** tractor access ("no" is a valid answer and the cost row is shared with other steps) and weed control (its answer is a method stored elsewhere). Both keep the stored flag. `TILLAGE_OPERATIONS` is not used by any screen.
- **Cause, as found:** the status is one global row per step, set by Save and cleared only on country change, account reset or Settings reset.
- `FertilizerViewModel.getStepStatus()` marks COMPLETED if any fertiliser is selected. Completion is also set unconditionally by `completeTask()` on navigate-back (`NavExtensions`), and `UseCaseScreen` simply counts rows with status COMPLETED, so a screen that is left without valid input can still show "done". Nothing re-checks completion when data is later cleared.
- Audit every use-case screen for the rule "complete only when the required input is saved". Handle cleared and edited inputs by reverting to IN_PROGRESS.
- Check the header count in `UseCaseScreen`, which counts COMPLETED rows. Stale `AdviceCompletion` rows from earlier sessions or other use cases may inflate it.
- Test: unit tests per task for incomplete, complete, then cleared.

### 8. Mixed English and Kiswahili
- **Confirmed in code.** A key-by-key comparison of `values/` against `values-sw-rTZ/` shows large gaps: no Kiswahili file at all for `strings_account`, `strings_hub`, `strings_components`, `strings_notifications` and `strings_update`; `strings_onboarding` is missing 39 of 67 keys; `strings_usecases` 81 of 243; `strings.xml` 19 of 34. Missing keys fall back to English, which is exactly the mixed journey testers saw. (Some keys may be non-translatable; confirm per key.)
- **Done (uncommitted):** 289 of 299 missing Kiswahili strings written (new `strings_account`, `strings_components`, `strings_hub`, `strings_notifications`, `strings_update`; additions to `strings`, `strings_onboarding`, `strings_usecases`). Placeholders checked against English. **Kept in English on purpose (legal wording awaiting owner approval):** `account_consent_*`, `account_delete_body`, `saved_advice_delete_body`, `saved_advice_delete_all_body`, `settings_about_body`, `important_instructions_short`. These are machine-quality drafts: a native Kiswahili speaker must review them before release.
- **CI check done (uncommitted):** `scripts/check_translations.py` runs in `unit-test.yml` ("Check translations"). It fails the build when a Kiswahili string is missing or its placeholders differ from English; the legal keys are listed in `scripts/translation_allowlist.txt`. Kinyarwanda is enforced the same way.
- **Kinyarwanda done (uncommitted):** the 293 missing `rw` strings are written (same files as Kiswahili, plus `strings_feedback`). Drafts: a native Kinyarwanda speaker must review them. The same legal keys stay English.
- **Still open:** native-speaker review of sw and rw; hard-coded strings in Kotlin.
- Steps: translate the missing keys, review existing translations, and find hard-coded strings in Kotlin.
- Server-supplied text (fertiliser names, factory names, error messages) is a separate source. Decide which fields the API must localise.
- Add a CI check (lint `MissingTranslation` as error, plus a script) so gaps fail the build.

## P2 (accessibility)

### 7. Language selection first
- **Status: fixed (uncommitted).** The first-run wizard (`LegalWizardScreen`) now starts with a language page (English, Kiswahili, Kinyarwanda, each in its own language, title shown in all three). The choice is saved and applied at once (`LanguageChoiceViewModel`, `AppLanguage.apply`), so the disclaimer and terms already show in it. The pre-selected language is the one the phone is using. Settings still lets the farmer change it later.
- **Depends on #8:** the new page only helps if the pages after it are translated. Many onboarding, account and hub strings still have no Kiswahili.
- **Not covered:** a farmer who already accepted the legal pages and restarts mid-onboarding does not see the language page again.
- Add a language step before `LegalWizardRoute` content in the first-run flow, using the existing BCP-47 write to `AppSettingsDataStore` before `AppCompatDelegate.setApplicationLocales()`.
- Keep a visible way to change language later (Settings).

### 1. Simplify onboarding
- **Checked:** onboarding is already a five-page wizard, and email and phone are already marked optional. First name, last name, gender and interest are required, though advice does not use them.
- **Done (uncommitted):** (1) the "recommendation language" question is hidden on first run. It defaults to the language picked on the first page (Kiswahili, otherwise English, since advice is only offered in those two) and can still be changed in Profile. (2) Each page now has one plain sentence saying why it asks.
- **Done, optional fields (uncommitted):** email and phone are no longer asked in first-run onboarding; they stay in Profile (Hub > Profile), where a farmer can add them at any time. The review page lists them only when filled in. Settings itself holds no personal details, so Profile is the place for them.
- **Done, pickers (uncommitted):** gender is now a segmented bar and interest a list of tappable option cards, instead of dropdowns, so every choice is visible and takes one tap. The recommendation language (Profile) is a segmented bar too. The label sits above each, like the text fields.
- **Done, disclaimer and terms (uncommitted):** both pages now show a short text and an underlined link. The disclaimer link opens the existing full text in a dialog; the terms link opens the published terms page (the same one Settings uses). The short disclaimer wording is a DRAFT in English only: the owner must approve it and it needs Kiswahili and Kinyarwanda (#8). Until then those languages show the English summary, with the translated full text one tap away.
- **Decided (user, 5 Dec 2026): last name, gender and interest stay mandatory.** No code change; the checklist tests that an empty answer is refused.
- **Still open:** shorter disclaimer wording (legal text, so the owner approves it); Kiswahili and Kinyarwanda for the new sentences (#8).
- Shorten the disclaimer and show it in steps. Link to full terms instead of showing them inline.
- Label required and optional profile fields. Move optional ones after first recommendation or into Profile.
- Add icons and audio or illustration support for low-literacy users (later phase, needs design input).

### 2. Guest access
- **Checked:** guests are fully supported. The API compute route is open to everyone (`farmer.optional` middleware), and the app sends a token only when someone is signed in, so a guest gets recommendations. Signing in only adds saved advice.
- **Status: fixed (uncommitted).** The start-up dialog had five actions (sign in as the main button, create account, remind tomorrow, remind in a week, not now), which read as a barrier. It is now guest-first: "Continue without an account" is the main button (keeps the offer away for a week), with "Sign in" and "Create account" as secondary, and the message says every part of the app works without an account.
- **Still open:** these account strings have no Kiswahili (tracked under #8). Alternative sign-in for users without email needs a product and API decision. The guest journey still needs a device run in EN and SW.
- Make "Continue without signing in" the primary action. State plainly what signing in adds (saved advice).
- Verify the full recommendation flow works as a guest. Evaluate phone-number or other sign-in options for users without email (needs product and API decision).

## Sequencing

1. **Week 1:** P0 triage (backend 503 and yield crash reproduction), plus the quick fix for #5.
2. **Week 2:** #4 fix, #3a data fix, #3b rules, #8 translation audit and CI check.
3. **Week 3:** #7, #1, #2. Full end-to-end regression in EN and SW, NG and TZ, guest and signed-in.
4. **Then:** agronomy validation of outputs, followed by farmer and extension-agent retest.

## Verification matrix (before re-testing with users)

| Journey | NG | TZ |
|---|---|---|
| Fresh install, onboarding in own words | ✔ | ✔ |
| Guest: every use case to recommendation | ✔ | ✔ |
| Signed-in: same | ✔ | ✔ |
| English and Kiswahili, no mixed strings | ✔ | ✔ |
| Failed request: inputs kept, retry works (airplane mode, forced 503) | ✔ | ✔ |
| Factories and fertilisers match country | ✔ | ✔ |
| Progress count matches real completion | ✔ | ✔ |

## Open questions / dependencies

- Why exactly did systemd refuse to restart the compute service, and is that fixed? (The outage itself is confirmed.)
- Which app build did testers use: did it include the queue fallback?
- Supporting video and exact app version and build used by testers.
- Agronomy-approved fertiliser list per country.
- Decision on alternative sign-in for users without email.
