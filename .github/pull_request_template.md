## Problem

<!-- What is wrong or missing, and who is affected? Describe the problem, not the code change. Link the issue if there is one. -->

## Fix

<!-- How does this change solve it? Mention anything reviewers should look at closely. -->

## Testing

<!-- What did you run or check? Say what you did not verify. -->

- [ ] `./gradlew :app:compileDebugKotlin`
- [ ] `./gradlew testDebugUnitTest`

## Release (only for the `develop` → `main` pull request)

Merging it starts a release. Use a merge commit (or a squash with a conventional title).

- [ ] CI checks are green
- [ ] Version and changelog look right
