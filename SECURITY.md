# Security policy

Report vulnerabilities privately through [GitHub Security Advisories](https://github.com/JuanTorchia/gmm-batch-jetbrains/security/advisories/new). Do not open a public issue for an undisclosed vulnerability.

The latest release is supported. The plugin parses scripts locally and makes no network connections. It runs a script only when you start a run configuration, and runs [Blinter](https://github.com/BatchLang/Blinter) only when you have installed it yourself and kept the integration enabled (Settings | Languages & Frameworks | Batch/CMD); Blinter receives a temporary copy of the open script.
