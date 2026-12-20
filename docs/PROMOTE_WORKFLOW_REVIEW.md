# Review: `.github/workflows/promote-to-production.yml`

*IITA Internal Use.*

Reviewed 2026-12-03 against `develop`, together with `publish-to-play-store.yml` (which it follows) and the API route it calls.
Nothing was run in CI; the points below come from reading the files. Two things were checked in the API repo:
`PUT /v1/admin/app/version` exists (`routes/api/admin.php`, middleware `auth.token:write`), and `GET /v1/app/version` is public.

## What it does

Manual run (`workflow_dispatch`, `environment: production`, `dry_run` defaults to true):

1. Reads the release state of every track (`gpc releases status`).
2. Refuses if the version code has a halted production release or an unknown state; skips promotion if it is
   already `inProgress` or `completed` in production; otherwise requires it to be on beta.
3. Promotes beta to production at the chosen rollout percentage (`--dry-run` when `dry_run`).
4. Unless `dry_run`: raises `latest` in the AKILIMO API, then makes the GitHub Release final and "latest".

It never uploads a bundle, which is the right shape: production gets the exact build tested on beta.

## Findings, most important first

### 1. `latest` is raised at the start of a staged rollout (behaviour bug)
Step "Raise latest version in the AKILIMO API" runs as soon as the promote step succeeds, whatever `rollout` is.
With `rollout: 10`, 90% of users cannot get the update from Play yet, but the app now sees `latest` above its own
version and shows "Update available". They tap it and Play says there is no update. The forced-update work (PR #587/#98)
makes this visible to every user.
**Fix:** raise `latest` only when `rollout == '100'` (add `if: ${{ !inputs.dry_run && inputs.rollout == '100' }}`), and
raise it when the rollout is later completed (see finding 5). Never touch `min_supported` from this workflow.

### 2. `version` and `version_code` are not tied together
They are two free inputs. Nothing checks that the GitHub Release tag `version` is the build with `version_code`. A typo
(a tag from one build, a code from another) would promote one build, publish the other number as `latest` in the API, and
make a different release "latest" on GitHub.
**Fix:** before promoting, check the pair. For example read the release's AAB/APK (`aapt2 dump badging` on the asset) or
the release notes/body that `publish-to-play-store.yml` writes, and fail if the code differs. At minimum validate that `version_code` is
a positive integer and that the tag exists and is a pre-release.

### 3. What `--from beta` promotes may not be `version_code`
The check only proves that `version_code` appears somewhere in the beta track's releases. `gpc releases promote --from beta`
then promotes the beta track's current release. If a newer beta was uploaded after the build you meant to promote, the
check can still pass (an older release or a second code is listed) while a different build goes to production.
**Fix:** require that the code you are promoting is the only, or the newest, code on beta, or promote by explicit version
code if `gpc` supports it. Fail otherwise.

### 4. Beta uploads and promotion can race
`publish-to-play-store.yml` uses concurrency group `publish-playstore-beta`; this workflow uses `promote-production`. They can run at
the same time, so a beta upload can land between the state check (step 2) and the promotion (step 3).
**Fix:** put both workflows in one group (for example `play-release`) with `cancel-in-progress: false`.

### 5. No way to finish or stop a staged rollout from here
Only the start of a rollout is automated. Increasing the percentage, completing it or halting it must be done in Play
Console or with `gpc` by hand, and then `latest` has to be raised by hand too (finding 1).
**Fix:** add a second dispatch input or workflow for `increase`/`halt`/`complete`, with the API `latest` bump on
`complete` only, and note the manual steps in `docs/DEVELOPMENT.md`.

### 6. Third-party actions are pinned by tag, and one receives the Play service account
`yasserstudio/gpc-action@v1.1.8`, `fjogeleit/http-request-action@v2.0.1` and `softprops/action-gh-release@v3.0.4` are
referenced by tag. The first gets `GOOGLE_SERVICE_ACCOUNT` (publish rights for the app) and installs `gpc 1.2.0`.
A moved tag would run new code with that key.
**Fix:** pin all three to full commit SHAs (keep the tag in a comment) and let Dependabot update them. Keep
`environment: production` so the secret is only released after approval.

### 7. The API call has no retry and builds JSON by string
`customHeaders` and `data` are hand-built JSON strings with secrets and inputs interpolated. Today that is safe
(`version_code` is a number, `rollout` a fixed choice, GitHub masks the secret), but a key containing a quote would break
the request. A transient API failure fails the whole run after production was already changed, which leaves production
promoted and `latest` and the GitHub Release not updated.
**Fix:** make the order safe to re-run (it already is, because already-in-production skips promotion and the later steps
still run). State that in the header comment, and consider moving the API call into its own job with `needs: promote`
so a re-run can repeat only that job.

### 8. No notification on success or failure
`publish-to-play-store.yml` sends a webhook (Telegram) on success and failure. `promote-to-production.yml` sends nothing, so a production promotion
can fail or finish unnoticed.
**Fix:** reuse the `distributhor/workflow-webhook` step from `publish-to-play-store.yml` with `"track": "production"`.

### 9. Smaller points
- Line 1 is blank. Cosmetic.
- The comment above the API step says "only after promotion succeeds", and the step has no explicit `if: success()`.
  That is correct (a skipped promote counts as success), but say so.
- `jq -ce '.data.releases'` and the `.[] | select(.track == ...)` filters assume the GPC JSON shape. The header says
  "documented"; keep a fixture of a real `releases status --output json` and a test for the two `jq` programs so a `gpc`
  upgrade does not silently change the result (an empty `production_status` would then look like "not in production").
- `dry_run` still reads production state with the real service account. That is fine, but the notice should say that
  the API and GitHub steps were skipped, not only the promotion.
- An unknown or `draft` production status fails the run. That is the safe choice; keep it.

## Suggested order of work

1. Finding 1 (only raise `latest` at 100%). Small change, removes a user-visible bug.
2. Findings 2 and 3 (validate the build before promoting).
3. Finding 4 (shared concurrency group).
4. Findings 6 and 8 (pin by SHA, add notifications).
5. Findings 5 and 7 (rollout control, safe re-run).

## Not verified

No run was made, so the real `gpc` JSON shape, whether `releases promote` accepts a version code, and the behaviour of
`fjogeleit/http-request-action` on a non-2xx answer are unchecked. Treat findings 3 and 7 as needing a quick check
against a dry run before changing anything.
