# Research: Windows Batch/CMD support for JetBrains IDEs

Collected on 2026-12-11 from the JetBrains Marketplace API, the VS Code Marketplace API,
GitHub and the Stack Exchange API. Download and install counts are as of that day.

## 1. JetBrains Marketplace today

| Plugin | Downloads | Last release | Since build | Model | Source |
|---|---:|---|---|---|---|
| CMD Support (5834) | 2,256,483 | 2015-03 (1.0.5) | 135 | Free | t3hnar/CmdSupport, Apache-2.0 |
| Batch Scripts Support (265) | 2,074,232 | 2021-12 (1.0.13) | 201 | Free | aefimov/idea-batch, MIT |
| BatchCraft: Batch & CMD (34804) | 17,732 | 2026-10 (1.0.2) | 243 | Paid, 7-day trial | closed |
| CmdSupport fork (25714) | 3,921 | 2026-10 (0.0.4) | 242 | Free | Cazayus/CmdSupport |
| Batch & CMD Scripts (36293) | 3,734 | 2026-12 (1.1.0) | 251 | Freemium | closed |
| Batchsmith: Batch & CMD (36485) | 2,442 | 2026-12 (1.3.1) | 253 | Freemium | closed |

The two plugins with 4.3M downloads between them are abandoned. JetBrains ships no Batch support.
Since October 2026 three closed-source commercial plugins have appeared. None is open source,
and all of them keep part of the core experience (inspections, run, rename, debugger) behind a paid tier
(BatchCraft is fully paid).

### What users complained about in the incumbents

From 36 Marketplace reviews and 107 GitHub issues of the two incumbents:

- **Broken on new IDEs**: exceptions on every IDE release (2018.3, 2019.1–2019.3, 2021.3), `ActionUpdateThread.OLD_EDT`
  deprecations (CmdSupport #40, #42, #46), "Doesn't work" reviews in 2024–2025.
- **Both plugins claim `.bat`**: "File pattern '*.bat' was reassigned..." balloon on every start (idea-batch reviews 2021, CmdSupport #37).
- **No comment toggling** (idea-batch #42 with 14 comments, #48, CmdSupport #27, #35).
- **Lexer breaks on `:` and `::`** ("typing :: breaks the editor", idea-batch #43, #24, review 2021).
- **False errors** after `if defined` (idea-batch #21, #39, CmdSupport #24), on commas in arguments (`-PA,B`).
- **Incomplete highlighting**: `%ERRORLEVEL%` (idea-batch #72), `setlocal`/`endlocal`, `if`/`else`, `%%F`, `echo.` (CmdSupport #25).
- **Garbled non-ASCII output** in the run console (idea-batch #54, IJPL-175291): the process handler uses the JVM default
  charset, which became UTF-8 with JDK 18+ (JEP 400) while `cmd.exe` writes in the OEM code page.
- **Run console**: no Ctrl+C (#12), no stdin input (CmdSupport #7), "run in IDE terminal" (CmdSupport #30), run as administrator (#26).
- **Colours**: dark blue unreadable on Darcula (#7), colours inherit from wrong defaults (#103), spellchecker flags commands (#105).
- **No PSI** (CmdSupport #3 "Implement PSI tree"): no navigation, rename or structure.

## 2. VS Code

- VS Code ships a built-in Batch TextMate grammar (highlighting, `rem` comments, brackets), nothing else.
- Top dedicated extensions: Batch Runner (627k installs, runs in the terminal), Rech Batch (58k, highlighting and
  outline), Blinter (6.6k, linter), snippets packs (7.5k and below). Code Runner (43M) runs `.bat` among many languages.
- No Batch language server with references or rename exists; the one GitHub "batch-language-server" has 0 stars.
- Running scripts in the integrated terminal is the most installed Batch feature on VS Code.

## 3. What happened in the last five years

- **Windows Terminal** became the default console host on Windows 11 22H2 (2022). It renders UTF-8 and VT sequences,
  so `chcp 65001` scripts and ANSI colours now display correctly there, but not in pipes captured by tools that assume
  the OEM code page.
- **UTF-8**: Notepad and most editors now save UTF-8 by default. `cmd.exe` still reads a script in the console code page
  (437/850 on most PCs), so non-ASCII paths break unless the script runs `chcp 65001`, and a UTF-8 BOM breaks the first line.
- **JDK 18+ default charset is UTF-8** (JEP 400). Run configurations that do not set the charset show garbled output.
- **WMIC** is deprecated; it is disabled by default in Windows 11 24H2 and removed in 25H2. Scripts using `wmic` for dates,
  processes or disks silently fail on new machines.
- **VBScript** is deprecated (2023) and becomes an optional feature, which breaks `cscript //nologo x.vbs` helpers.
- **BatBadBut (CVE-2024-24576 and related, 2024)**: Rust, Node.js, Python, Haskell and others could be tricked into
  command injection when they spawned `.bat`/`.cmd` files with untrusted arguments, because `cmd.exe` re-parses
  arguments. Inside scripts the same class of bug appears when user input (`set /p`, `%1`) is expanded with `%VAR%`
  in a command line, where `&`, `|` and `>` in the value become commands.
- **Sudo for Windows** (24H2) and Windows Terminal profiles changed how people elevate and launch scripts.
- **Blinter** (2025, AGPL-3.0, 195 rules, JSON and SARIF output) is the first maintained Batch linter. It cannot be
  bundled in an MIT plugin, but it can be run when the user has installed it.

## 4. Pain points by Stack Overflow demand

`batch-file` has 50,318 questions and `cmd` 24,367. The most viewed (views):

| Topic | Views |
|---|---:|
| Sleep/timeout in a script | 2.84M |
| Passing arguments (`%1`, `%*`) | 2.67M |
| Shutdown/restart | 2.58M |
| Comments (`rem` vs `::`) | 1.95M (+387k "which comment style") |
| Several commands on one line (`&`, `&&`) | 1.72M |
| `%~dp0` meaning | 1.46M (+463k `%~d0`, +509k script path) |
| Exit on error (errorlevel) | 372k |
| Command output into a variable (`for /f`) | 851k + 439k |
| Defining and using variables | 1.34M |
| Prompt for input (`set /p`) | 1.62M |
| Loop over files (`for`) | 903k + 469k |
| Running PowerShell from Batch | 1.33M |
| Auto-elevation | 416k |

Many of these are answered by documentation for `%~` modifiers, `for /f` options, `set /p` and `if errorlevel` in the editor.

## 5. Decision: native Kotlin PSI, not a language server

- A native lexer and parser run in **every** JetBrains IDE, including the free ones, with no Node.js or other runtime.
- PSI gives the platform features users asked for and LSP cannot give consistently: rename with preview, find usages,
  structure view, breadcrumbs, folding, spellchecker integration and inspections with quick fixes.
- Batch is small: one file of grammar rules is enough, and the parser can follow `cmd.exe` phases closely.

## 6. Feature set for 0.1.0

Free and open source (MIT), everything included, no paid tier.

**Editor**
- File types `.bat` and `.cmd`, error-tolerant lexer and parser that follow `cmd.exe` rules (keywords only at command start,
  `)` closes only an open block, `:` alone never breaks the file).
- Highlighting with its own colour page (light and dark): keywords, internal commands, labels, `%VAR%`, `!VAR!`,
  `%~dp0` modifiers, `%%i`, dynamic variables (`%ERRORLEVEL%`, `%CD%`...), `%VAR:~0,4%`, escapes, redirections, operators, comments.
- `Ctrl+/` with `rem`, brace matching, folding of blocks, structure view of labels, spellchecker that skips commands.

**Navigation and refactoring**
- Labels: go to definition, find usages, rename, `:eof` understood, completion after `goto` and `call :`.
- Variables: definitions from `set`, `set /a`, `set /p` and `for /f`; go to definition, find usages, rename (case-insensitive).
- `call other.bat` and `"%~dp0tool.cmd"` open the referenced script.
- Quick documentation for internal commands and options (`for /f`, `if`, `set /a`, `set /p`, `call`, `setlocal`, `%~` modifiers, `robocopy`...),
  written for this plugin, with a link to Microsoft Learn.

**Inspections with quick fixes**
- `goto`/`call` to a missing label; unused and duplicate labels.
- `!VAR!` without `setlocal EnableDelayedExpansion`.
- `%VAR%` read in the same parenthesised block that sets it (also `%ERRORLEVEL%`).
- Single `%i` loop variable in a script.
- `set NAME = value` with spaces around `=`.
- `::` comment inside a block.
- Another batch file or `npm`/`mvn`/`gradlew` started without `call` (the rest of the script never runs).
- LF line endings; non-ASCII text without `chcp 65001`; UTF-8 BOM.
- **New**: user input from `set /p` or arguments expanded with `%VAR%` in a command (command injection, the BatBadBut class).
- **New**: deprecated tools (`wmic`, VBScript through `cscript`/`wscript`) with the modern replacement.
- Undefined variable (weak warning, environment variables and dynamic variables known).

**Running**
- Run configuration with script, arguments, working directory and environment; gutter icon and context menu.
  Output decoded in the console code page (fixes the garbled output of the incumbents); option to run in the IDE terminal.
  Running needs Windows; on other systems the plugin explains it instead of failing.

**Novelties**
- Optional Blinter integration: if `blinter` is installed, its findings appear in the editor (not bundled: AGPL).
- "Show expanded line" intention: the command with known `%VAR%`, `%~dp0`-style and `!VAR!` values substituted.
- Live templates (`header`, `forf`, `forin`, `iferr`, `sub`, `args`, `elevate`) and File | New | Batch Script with CRLF.
- Real-world corpus of permissively licensed scripts parsed in CI with zero parse errors.
