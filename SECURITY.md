# Security policy

## Supported versions

Only the latest release published on the [JetBrains Marketplace](https://plugins.jetbrains.com/plugin/37277-batch--cmd-script-support-gmm-) receives security fixes.

## Reporting a vulnerability

Private vulnerability reporting is enabled for this repository. Report a vulnerability through
[**Security › Report a vulnerability**](https://github.com/JuanTorchia/gmm-batch-jetbrains/security/advisories/new).
Do not open a public issue, pull request or discussion for an undisclosed vulnerability.

Include the plugin version, the IDE and build, the operating system, and a minimal script or steps that reproduce the problem.
The maintainer aims to answer within 7 days. Once a fix is released, the advisory is published with credit to the reporter unless you ask otherwise.

## Scope

The plugin parses scripts locally and makes no network connections of its own. It runs a script only when you start a run configuration,
and runs [Blinter](https://github.com/BatchLang/Blinter) only when you have installed it yourself and kept the integration enabled
(**Settings › Languages & Frameworks › Batch/CMD**); Blinter receives a temporary copy of the open script.

Reports in scope include, for example: a crafted `.bat`/`.cmd` file that makes the IDE run a command when the file is only opened, indexed or inspected;
a quick fix that writes something other than what it shows; or a path or argument handling bug in the run configuration or the Blinter integration.

Findings of the *User input expanded unsafely* inspection in your own scripts are not vulnerabilities in the plugin; a missed or wrong finding is a regular bug report.
