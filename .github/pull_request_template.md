## Linked issue

<!-- Closes #123. Write "None" if there is no issue. -->

## Problem

<!-- What is wrong or missing, and who is affected? Describe the problem, not the code change. -->

## Fix

<!-- How does this change solve it? Mention anything reviewers should look at closely. -->

## Type of change

- [ ] fix
- [ ] feat
- [ ] refactor
- [ ] chore / build / ci
- [ ] docs

## Risk and areas affected

<!-- Tick what applies and say what to watch for. Write "Low risk" if none apply. -->

- [ ] Room schema (needs a `Migration`, a version bump and the exported schema)
- [ ] Navigation (routes, graphs, back stack, task completion results)
- [ ] Advice request payload (`RecommendationBuilder`)
- [ ] Settings, language or locale
- [ ] Other:

## Screenshots / screen recording

<!-- For UI changes: before and after, and dark theme if it differs. Write "Not a UI change" otherwise. -->

## Testing

<!-- What did you run or check? -->

- [ ] `./gradlew :app:compileDebugKotlin`
- [ ] `./gradlew testDebugUnitTest`
- [ ] `./gradlew detekt` and `./gradlew lintDebug`

**Not verified:** <!-- Say what you did not check, or write "Nothing". -->

## Checklist

- [ ] New user-facing strings are added to every language (`values`, `values-sw-rTZ`, `values-rw-rRW`)
- [ ] No hard-coded colours or sizes; theme tokens and shared components are used
- [ ] New screens are Compose, with a ViewModel exposing `StateFlow<UiState>`
- [ ] Unit tests added or updated for changed behaviour
