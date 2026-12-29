# Releasing

## One-time setup

Get an API key from [plugins.gradle.org](https://plugins.gradle.org/user/profile) under API Keys.
Add the secrets to their environments in Settings → Environments.

| Environment | Allowed refs | Secrets |
|---|---|---|
| `gradle-publish` | `main` branch, `v*` tags | `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET` |
| `release-please` | `main` branch | `RELEASE_PLEASE_TOKEN` |

## Normal release

Merge PRs to `main` using conventional commit prefixes (`feat:`, `fix:`, `deps:`, etc.).
After each merge, Release Please automatically opens or updates a `chore: release X.Y.Z` PR that bumps `gradle/version.gradle.kts` and updates `CHANGELOG.md`.
Edit the CHANGELOG entry in that PR to customise the release notes before merging.
Merging the release PR triggers the Release workflow, which publishes to the Gradle Plugin Portal, creates a git tag, and creates a GitHub Release with the built JARs attached.

## Version bump rules

| Prefix | Bump |
|---|---|
| `feat:` | minor |
| `fix:`, `perf:` | patch |
| `BREAKING CHANGE` in commit footer | major (minor while pre-1.0 — see note) |
| `deps:`, `chore:`, `ci:` | patch |

> [!NOTE]
> `release-please-config.json` sets `bump-minor-pre-major: true`, so while the released version is `0.x.y`, breaking changes bump the minor segment (e.g., `0.10.1` → `0.11.0`) rather than the major.
> Once the project releases `1.0.0`, breaking changes bump major.

## Manual re-trigger

If the Release workflow fails after a release PR is merged, open the failed run in the Actions tab and select Re-run failed jobs.
This attaches the JARs, publishes to the Gradle Plugin Portal, and publishes the draft GitHub Release.
GitHub permits a re-run for 30 days after the first run.

You can also use Run workflow and select a `vX.Y.Z` tag.
A manual run only publishes to the Gradle Plugin Portal; it does not change the GitHub Release.
A manual run from a branch fails before it publishes.
