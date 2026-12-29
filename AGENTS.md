# Plugin repo notes

## Java version

The plugin and all examples compile against Java 17 (toolchain) and the test harness targets Java 17+.
When writing tests or examples, use modern Java features by default: text blocks (`"""`), `var`, records, switch expressions, etc.

## Gradle compatibility matrix

The CI matrix tests the latest patch of each supported Gradle minor version.
The list is `gradleVersions` in `build-logic/src/main/kotlin/TestMatrix.kt`.
When you change the list or bump the wrapper, keep the list and the Gradle badges in `README.md` in agreement.

The Jenkins lines are `jenkinsLtsEntries` in the same file.
When you change them, update the Jenkins badges and the LTS table in `README.md`.

## Pull request titles and releases

Release Please reads the squash commit, which takes the pull request title.
The type controls the changelog, so select it by the effect on plugin users:

- Use `fix:` or `feat:` for a change in plugin behavior.
- Use `test:` for test matrix changes and `chore:` for agent instructions. The changelog hides these types.
- Do not put a behavior change in a dependency update pull request. The fix for issue 301 merged under `deps:`, so the 0.12.2 changelog does not mention it.
