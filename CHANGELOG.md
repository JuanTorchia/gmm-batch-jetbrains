# Changelog

All notable changes are listed here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and versions follow [Semantic Versioning](https://semver.org/).

## Unreleased

- Run the Plugin Verifier against IntelliJ IDEA 2026.3.1 (263.8311.190).

## 0.1.0 — 2026-12-11

- Native Kotlin lexer and parser for `.bat` and `.cmd` that follow `cmd.exe` rules, with highlighting and a colour settings page.
- Labels and variables: go to definition, find usages, rename; `call` opens referenced scripts.
- Completion, quick documentation, `rem` comment toggling, folding, Structure view and brace matching.
- 15 inspections with quick fixes, including delayed-expansion bugs, missing `call`, LF line endings, code pages, `set /p` injection and deprecated tools.
- Run configuration with code-page-aware output and terminal emulation; gutter Run button.
- Live templates, File | New | Batch Script, optional Blinter integration and the expanded-line preview.
- Real-world corpus of 255 scripts from 34 projects, parsed in CI with zero parse errors.
