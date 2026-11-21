# Changelog

All notable changes to this project are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses [Semantic Versioning](https://semver.org/).

## [1.2.0] - 2026-11-21

### Added
- `./lc examples [no] [--force]`: fills tests that are still `addExamples()` with the examples from
  the problem's LeetCode page (`scripts/Examples.java`, fetched on your machine, nothing is committed).
- `./lc new` fills the new test with LeetCode's examples. `LC_NO_EXAMPLES=1` skips that.
- `Structures` test helpers: `cycle`, `find`, `adjacency`, `unordered`.
- Root `pom.xml` aggregator and `playground/pom.xml`, so opening the repo root in an IDE imports
  both the leetcode project and the playground (with `interviewkit.common` on its classpath).
- `.gitattributes` keeps `lc` and `*.sh` on LF endings in Windows checkouts.

### Changed
- `./lc test <no>` compiles only that problem (plus `common/`, `support/` and what it uses), so an
  unfinished solution elsewhere no longer breaks its build.
- `./lc list` is sorted by problem number.
- `./lc update` also updates the poms and `.gitattributes`. If you added dependencies to
  `leetcode/pom.xml`, check `git diff` after updating.
- VS Code: run/debug proceeds even when another file has build errors.

### Removed
- README reference to a Live Run task that was never shipped.

## [1.1.1] - 2026-11-17

### Changed
- JUnit 5.11 → 6.1, AssertJ 3.27.7, Surefire 3.6.1.
- CI: actions/checkout v7, actions/setup-java v6.

## [1.1.0] - 2026-11-17

### Removed
- Spring Boot playground and the `./lc spring` command.
- `notes/behavioral.md`. The kit now focuses on solving LeetCode-style problems locally.

## [1.0.0] - 2026-11-17

### Added
- Blind 75 stubs organized by pattern, with the real LeetCode method signatures.
- Tests where unsolved problems are reported as skipped instead of failing.
- `lc` CLI: `list`, `progress`, `random`, `open`, `test`, `new`, `fav`, `try`, `spring`, `update`.
- `scripts/seed.sh` to generate stubs from any problem list in TSV format.
- `ListNode`, `TreeNode` and `Node` with builders, plus `Grids` test helpers.
- Notes templates: mistake log, favorites, pattern cheat sheet, STAR stories.
- Scratch playground and a Spring Boot playground (web, JPA, H2, validation, actuator).
- Maven wrapper, so only a JDK is needed.

[1.2.0]: https://github.com/npcBerk/java-interview-kit/releases/tag/v1.2.0
[1.1.1]: https://github.com/npcBerk/java-interview-kit/releases/tag/v1.1.1
[1.1.0]: https://github.com/npcBerk/java-interview-kit/releases/tag/v1.1.0
[1.0.0]: https://github.com/npcBerk/java-interview-kit/releases/tag/v1.0.0
