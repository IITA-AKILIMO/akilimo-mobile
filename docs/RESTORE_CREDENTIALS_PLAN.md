# Restore Credentials: keep the farmer signed in on a new phone

*IITA Internal Use*

Status: plan, not started. Owner: to be assigned.

## Problem

AKILIMO farmer accounts are optional (`AccountApi`, `v1/account/*`). A signed-in farmer's advice history is stored
on the server, but the session lives only on the phone:

- `AccountSessionStore` keeps the Bearer token encrypted with a Keystore key (`TokenCipher`). The key does not
  transfer between devices, and `data_extraction_rules.xml` excludes shared prefs, files and databases from cloud
  backup and device transfer. A new phone therefore starts signed out.
- The API token lasts 30 days. Even on the same phone the farmer re-enters an email and password every month.
- Typing credentials on a basic phone is the hardest step in the app for many farmers.

Goal: after moving to a new Android phone (or reinstalling), the farmer is signed in automatically on first launch
and their saved advice is back, with no typing.

## Approach

Use Android's Restore Credentials API (`androidx.credentials`, Credential Manager), which stores a small credential
that Google backs up end-to-end encrypted and returns to the app on a new device.

1. **Issue.** After a successful sign-in (email, password or social), the app asks the API for a *restore token*:
   a long-lived, single-purpose, revocable token. The app saves it with
   `CredentialManager.createCredential(CreateRestoreCredentialRequest)`.
2. **Restore.** On first launch with no session, the app calls
   `getCredential(GetRestoreCredentialOption)`. If a credential comes back, it exchanges it at the API for a normal
   30-day session and loads the advice history.
3. **Rotate.** Each successful restore returns a new restore token, which the app saves again. The used token is
   invalidated.
4. **Revoke.** Signing out, deleting the account or a password reset revokes the farmer's restore tokens and calls
   `clearCredentialState(ClearCredentialStateRequest.TYPE_CLEAR_RESTORE_CREDENTIAL)`.

The restore token is not the Bearer token: it can only be exchanged for a session, never used on data endpoints.

## API (akilimo-api)

- `POST v1/account/restore-token` (auth: Bearer, `farmer`, `farmer.consented`): returns `{token, expires_at}`.
- `POST v1/account/restore` (open, `throttle:auth`): body `{token}`; returns the same `AuthResponse` as login plus a
  rotated restore token. A used, expired or revoked token returns 401 with no detail.
- Storage: table `account_restore_tokens` (`id`, `account_id`, `token_hash`, `device_label`, `created_at`,
  `last_used_at`, `expires_at`, `revoked_at`). Store only a hash (SHA-256 of a 256-bit random token).
- Lifetime: 180 days, sliding on use. Cap active tokens per account (for example 5) and drop the oldest.
- Revocation: logout (that token), password reset and account deletion (all tokens).
- Tests: issue, restore, rotation (old token rejected), expiry, revocation, throttling, consent gate.
- Update the OpenAPI spec and the API docs.

## App (akilimo-mobile)

- Dependencies: `androidx.credentials` 1.5 or later in `libs.versions.toml`; no sign-in UI libraries are needed.
- `RestoreCredentialManager` (Hilt singleton in `data/account/`), with a seam for tests:
  - `save(restoreToken)`, `restore(): String?`, `clear()`.
  - Handles `CreateRestoreCredentialException` and `GetRestoreCredentialException` by returning "nothing to
    restore". A farmer is never blocked or shown an error because restore failed.
- `AccountApi`: add `restoreToken()` and `restore(body)`.
- `AccountSessionStore` / account repository:
  - after sign-in: fetch a restore token and save it;
  - at start-up with no session: try `restore()`, exchange, store the session, then pull the advice history;
  - on sign-out: clear the credential.
- Backup rules: set `android:allowBackup="true"` with `data_extraction_rules.xml` unchanged. The credential is not
  part of app data backup, so the exclusions stay as they are.
- Minimum behaviour on unsupported devices (below Android 9, no Play services): silently skip, farmer signs in as
  today.
- Unit tests: manager with a fake `CredentialManager`; repository paths for success, empty, exception, rejected
  token; sign-out clears.
- Manual test: two devices or emulator + factory reset with the same Google account; see Test plan.

## Privacy and consent

- Update the privacy text and the consent line shown at sign-in: the app keeps a restore credential in the
  farmer's Google backup so they stay signed in on a new phone; signing out removes it.
- No new personal data is collected. The restore token carries no PII.
- Review with the privacy owner before release. Data Safety form: no change expected, confirm.

## Rollout

1. API endpoints on staging, then production (backward compatible; old app versions ignore them).
2. App behind a remote flag, default off, enabled for the beta track first (see the beta-first release flow).
3. Watch GlitchTip for `GetRestoreCredentialException` types and the restore success rate for one beta soak (7 days),
   then enable for production.

## Test plan

- New phone, same Google account: install, first launch signs in without typing and the advice history appears.
- Sign out on the old phone, then restore on a new one: no session (token revoked).
- Password reset: all restore tokens rejected.
- Offline at first launch: no crash, signed-out state, restore retried on the next launch.
- Android 8 or device without Play services: app starts signed out, no error.
- Replay a used restore token: 401.

## Risks and open questions

- Restore only works with a Google account and Play services; farmers without them still sign in manually.
- Credential Manager behaviour on very old Play services versions: test on the oldest supported device.
- Token theft from Google backup is mitigated by hashing, rotation, a per-token device label and revocation.
- Open: should the restore token be bound to the app signing certificate hash (extra check at `restore`)?
- Open: restore lifetime (180 days proposed).

## Work items

Tracked as GitHub issues in `IITA-AKILIMO/akilimo-api` (API) and `IITA-AKILIMO/akilimo-mobile` (app). Do the API
issues first.
