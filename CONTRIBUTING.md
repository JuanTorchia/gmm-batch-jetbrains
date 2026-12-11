# Contributing

Use JDK 21 and Python 3.

```sh
./gradlew test buildPlugin verifyPlugin --no-daemon
```

`test` downloads the pinned real-world corpus listed in `test/corpus/sources.json` (SHA-256 checked) and asserts that every script parses without errors and that the inspection findings match the reviewed list in `test/corpus/expected-findings.txt`. When a change alters findings, review each new or removed line, then refresh the list:

```sh
BATCH_UPDATE_CORPUS_FINDINGS=1 ./gradlew test --tests '*BatchCorpusTest*' --no-daemon
```

The scripts in `examples/` are documented in the README; their findings must match `examples/expected.txt` (`BATCH_UPDATE_EXAMPLES=1` refreshes it). Corpus files are added only from permissively licensed repositories, pinned by commit, with their license recorded.

Open a pull request with tests for behaviour changes and use imperative commit messages.
