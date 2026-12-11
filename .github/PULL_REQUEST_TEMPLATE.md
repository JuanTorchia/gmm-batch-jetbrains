## Summary

<!-- What changes for users, and why. Link the issue: "Fixes #123". -->

## Changes

<!-- The main code changes, in a few bullets. -->

## Corpus and examples

<!-- If test/corpus/expected-findings.txt or examples/expected.txt changed, list each added or removed finding and why it is correct.
     Write "No change" otherwise. -->

## Checklist

- [ ] `./gradlew test` passes locally (unit tests, examples and real-world corpus).
- [ ] New behaviour is covered by tests; inspections have `assertProblem`, `assertClean` and quick-fix tests.
- [ ] Every new or removed corpus finding was reviewed one by one.
- [ ] README, inspection description and `CHANGELOG.md` (under *Unreleased*) are updated when user-facing behaviour changes.
- [ ] Samples and tests contain no secrets, internal hostnames or private paths.
- [ ] Commit messages are in English and in the imperative mood.
