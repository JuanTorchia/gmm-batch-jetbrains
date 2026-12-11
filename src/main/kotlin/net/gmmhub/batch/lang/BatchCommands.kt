package net.gmmhub.batch.lang

/** Reference data for cmd.exe commands. The wording is original; each entry links to Microsoft Learn. */
object BatchCommands {
    const val MODIFIERS = "fdpnxsatz"

    data class Doc(val name: String, val syntax: String, val summary: String, val details: List<Pair<String, String>> = emptyList(), val page: String = name)

    val INTERNAL = listOf(
        Doc("assoc", "assoc [.ext[=[fileType]]]", "Shows or changes which file type an extension is associated with."),
        Doc("break", "break", "Does nothing on Windows; kept for compatibility with MS-DOS."),
        Doc("call", "call [drive:][path]file [args]<br/>call :label [args]",
            "Runs another batch file and returns to the next line, or runs a subroutine that starts at <code>:label</code> and returns at <code>goto :eof</code> or <code>exit /b</code>.",
            listOf(
                "Without call" to "Starting another <code>.bat</code>/<code>.cmd</code> file (including <code>npm</code>, <code>mvn</code>, <code>gradlew</code>) without <code>call</code> never returns: the lines after it are not run.",
                "%%VAR%% trick" to "<code>call echo %%VAR%%</code> expands a variable a second time; delayed expansion with <code>!VAR!</code> is clearer.",
                "Arguments" to "Inside the subroutine <code>%1</code>…<code>%9</code> and <code>%*</code> are the arguments given to <code>call</code>.",
            )),
        Doc("cd", "cd [/d] [drive:][path]", "Shows or changes the current directory. Add <code>/d</code> to change the drive as well, e.g. <code>cd /d \"%~dp0\"</code>.", page = "cd"),
        Doc("chdir", "chdir [/d] [drive:][path]", "Same as <code>cd</code>.", page = "chdir"),
        Doc("cls", "cls", "Clears the console window."),
        Doc("color", "color [attr]", "Sets the console foreground and background colours with two hex digits, e.g. <code>color 0a</code>."),
        Doc("copy", "copy [/y|/-y] [/b|/a] source [+ source2…] [destination]", "Copies files. <code>/y</code> overwrites without asking, <code>/b</code> copies as binary. For folders and retries use <code>robocopy</code>."),
        Doc("date", "date [/t | date]", "Shows or sets the date. <code>date /t</code> prints it without asking; its format depends on the regional settings."),
        Doc("del", "del [/p] [/f] [/s] [/q] [/a[:attrs]] names", "Deletes files. <code>/q</code> does not ask, <code>/s</code> includes subfolders, <code>/f</code> deletes read-only files."),
        Doc("erase", "erase [/p] [/f] [/s] [/q] names", "Same as <code>del</code>."),
        Doc("dir", "dir [path] [/a[:attrs]] [/b] [/s] [/o[:order]]", "Lists files and folders. <code>/b</code> prints bare names (useful in <code>for /f</code>), <code>/s</code> recurses, <code>/a-d</code> lists files only."),
        Doc("echo", "echo [on | off]<br/>echo text<br/>echo.", "Prints text, or turns command echoing on or off. <code>echo(</code> or <code>echo.</code> prints an empty line safely.",
            listOf(
                "Special characters" to "Escape <code>&amp; | &lt; &gt; ^</code> with <code>^</code>; inside a block also escape <code>)</code> as <code>^)</code>.",
                "@echo off" to "Usually the first line of a script; <code>@</code> hides the line itself.",
            )),
        Doc("endlocal", "endlocal", "Ends the local environment started by <code>setlocal</code>; variables return to their previous values. A value can leave the scope with <code>endlocal &amp; set \"VAR=%VAR%\"</code>."),
        Doc("exit", "exit [/b] [exitCode]", "Leaves the script. <code>exit /b [code]</code> ends only the script or the subroutine and sets <code>ERRORLEVEL</code>; plain <code>exit</code> closes the whole <code>cmd.exe</code>."),
        Doc("for", "for %%v in (set) do command<br/>for /d | /r [path] | /l | /f [\"options\"] %%v in (…) do command",
            "Runs a command for each item: files, folders (<code>/d</code>), a folder tree (<code>/r</code>), a number range (<code>/l</code>: start,step,end) or lines of a file, a string or a command's output (<code>/f</code>).",
            listOf(
                "%% in scripts" to "In a batch file loop variables are written <code>%%i</code>; <code>%i</code> works only at the prompt.",
                "/f options" to "<code>tokens=1,2*</code> picks fields, <code>delims=,;</code> sets separators (<code>delims=</code> keeps whole lines), <code>skip=n</code> skips header lines, <code>eol=;</code> ignores comment lines, <code>usebackq</code> lets you quote file names and run commands in back quotes.",
                "Command output" to "<code>for /f \"delims=\" %%a in ('git rev-parse HEAD') do set \"SHA=%%a\"</code> captures one line of output.",
                "Modifiers" to "<code>%%~fi</code> full path, <code>%%~dpi</code> drive and folder, <code>%%~nxi</code> name and extension, <code>%%~zi</code> size, <code>%%~ti</code> date.",
                "Variables in the body" to "<code>%VAR%</code> is expanded once when the whole loop is read; use <code>!VAR!</code> with delayed expansion to see values set in the loop.",
            )),
        Doc("ftype", "ftype [fileType[=[command]]]", "Shows or changes the command used to open a file type."),
        Doc("goto", "goto [:]label<br/>goto :eof", "Jumps to a label. <code>goto :eof</code> ends the script or the current <code>call</code> subroutine; no <code>:eof</code> label is needed.",
            listOf("Inside blocks" to "A <code>goto</code> inside a parenthesised block or loop leaves the block and stops the loop.")),
        Doc("if", "if [/i] [not] string1==string2 command<br/>if [not] exist path command<br/>if [not] defined VAR command<br/>if [not] errorlevel n command<br/>if a equ|neq|lss|leq|gtr|geq b command",
            "Runs a command when a condition holds; <code>else</code> follows a closing parenthesis on the same line: <code>) else (</code>.",
            listOf(
                "Quote both sides" to "<code>if \"%NAME%\"==\"x\"</code> keeps working when <code>NAME</code> is empty or has spaces.",
                "errorlevel n" to "<code>if errorlevel 1</code> is true when the exit code is 1 <b>or higher</b>; use <code>if %ERRORLEVEL% neq 0</code> or <code>if errorlevel 1</code> deliberately.",
                "/i" to "Compares strings without case.",
                "Numbers" to "<code>equ neq lss leq gtr geq</code> compare numerically when both sides are numbers.",
            )),
        Doc("md", "md [drive:]path", "Creates a folder, including missing parent folders when command extensions are on."),
        Doc("mkdir", "mkdir [drive:]path", "Same as <code>md</code>."),
        Doc("mklink", "mklink [/d | /h | /j] link target", "Creates a symbolic link (<code>/d</code> for folders), a hard link (<code>/h</code>) or a junction (<code>/j</code>)."),
        Doc("move", "move [/y | /-y] source destination", "Moves or renames files and folders."),
        Doc("path", "path [[drive:]path[;…]]", "Shows or sets the search path for executables (the <code>PATH</code> variable)."),
        Doc("pause", "pause", "Waits for a key press and prints \"Press any key to continue\". Use <code>pause &gt;nul</code> to hide the message."),
        Doc("popd", "popd", "Returns to the folder saved by the last <code>pushd</code>."),
        Doc("prompt", "prompt [text]", "Changes the command prompt text."),
        Doc("pushd", "pushd [path]", "Saves the current folder and changes to <code>path</code>; maps a network drive for UNC paths. <code>pushd \"%~dp0\"</code> runs from the script's folder."),
        Doc("rd", "rd [/s] [/q] path", "Removes a folder; <code>/s</code> removes its contents too, <code>/q</code> does not ask."),
        Doc("rmdir", "rmdir [/s] [/q] path", "Same as <code>rd</code>."),
        Doc("rem", "rem [comment]", "A comment line. <code>::</code> also works outside parenthesised blocks; inside a block prefer <code>rem</code>."),
        Doc("ren", "ren [drive:][path]name newName", "Renames files; the new name cannot include a path."),
        Doc("rename", "rename [drive:][path]name newName", "Same as <code>ren</code>."),
        Doc("set", "set [VAR=[value]]<br/>set \"VAR=value\"<br/>set /a expression<br/>set /p VAR=[prompt]",
            "Shows, sets or removes environment variables.",
            listOf(
                "Spaces" to "<code>set NAME = value</code> creates a variable called <code>\"NAME \"</code> with the value <code>\" value\"</code>. Write <code>set \"NAME=value\"</code>.",
                "set /a" to "Integer arithmetic (32-bit): <code>+ - * / %% ( ) &lt;&lt; &gt;&gt; &amp; | ^ ! ~</code> and assignments such as <code>+=</code>. Variable names need no <code>%</code>. Quote expressions that use <code>&amp; | ^ &lt; &gt;</code>.",
                "set /p" to "Reads a line from the user (or from a redirected file) into the variable. The value is untrusted: expand it with <code>!VAR!</code> inside quotes, not with <code>%VAR%</code>.",
                "Substrings" to "<code>%VAR:~start,length%</code> and replacement <code>%VAR:old=new%</code>.",
                "Remove" to "<code>set VAR=</code> removes the variable.",
            )),
        Doc("setlocal", "setlocal [enableextensions | disableextensions] [enabledelayedexpansion | disabledelayedexpansion]",
            "Starts a local environment: changes to variables are undone by <code>endlocal</code> or when the script ends.",
            listOf(
                "EnableDelayedExpansion" to "Makes <code>!VAR!</code> expand when a command runs instead of when the line or block is read; needed to see values set inside loops and blocks.",
                "Exclamation marks" to "With delayed expansion on, <code>!</code> in data (file names, <code>%%a</code> values) is removed; toggle it only around the code that needs it.",
            )),
        Doc("shift", "shift [/n]", "Shifts the arguments: <code>%2</code> becomes <code>%1</code> and so on. <code>shift /2</code> keeps <code>%0</code> and <code>%1</code>."),
        Doc("start", "start [\"title\"] [/d path] [/wait] [/b] [/min] command [args]",
            "Starts a program or opens a document in a new window. The first quoted argument is the window title: write <code>start \"\" \"C:\\path with spaces\\app.exe\"</code>."),
        Doc("time", "time [/t | time]", "Shows or sets the time. <code>time /t</code> prints it without asking."),
        Doc("title", "title [text]", "Sets the console window title."),
        Doc("type", "type [drive:][path]file", "Prints the contents of a text file."),
        Doc("ver", "ver", "Prints the Windows version."),
        Doc("verify", "verify [on | off]", "Kept for compatibility; has no effect on modern file systems."),
        Doc("vol", "vol [drive:]", "Shows the volume label and serial number."),
        Doc("mode", "mode con: cols=c lines=n", "Configures devices; commonly used to resize the console window."),
    )

    val EXTERNAL = listOf(
        Doc("robocopy", "robocopy source destination [files…] [options]", "Robust file and folder copy with retries, mirroring and logging.",
            listOf(
                "/mir" to "Mirrors a tree: also <b>deletes</b> files in the destination that are not in the source.",
                "/e /s" to "<code>/e</code> copies subfolders including empty ones, <code>/s</code> skips empty ones.",
                "/r:n /w:n" to "Retries and wait seconds; the defaults (1,000,000 retries of 30 s) can look like a hang.",
                "/xd /xf" to "Exclude folders or files.",
                "Exit codes" to "0–7 mean success (1 = files copied); 8 or more is an error. Use <code>if %ERRORLEVEL% geq 8</code>, not <code>neq 0</code>.",
            )),
        Doc("xcopy", "xcopy source [destination] [/s] [/e] [/i] [/y] [/h]", "Copies files and folder trees. <code>robocopy</code> is more reliable for large copies."),
        Doc("choice", "choice [/c keys] [/n] [/t seconds /d default] [/m text]", "Asks the user to pick one key; the position of the chosen key is returned in <code>ERRORLEVEL</code>. Check the highest choice first with <code>if errorlevel</code>."),
        Doc("timeout", "timeout /t seconds [/nobreak]", "Waits the given seconds (or until a key is pressed). Fails with redirected input; use <code>ping -n 6 127.0.0.1 &gt;nul</code> there."),
        Doc("findstr", "findstr [/i] [/r] [/c:\"text\"] [/v] [/n] strings [files]", "Searches text with simple regular expressions. Sets <code>ERRORLEVEL</code> 0 when found, 1 when not."),
        Doc("find", "find [/i] [/v] [/c] \"text\" [files]", "Searches for a literal string in files or piped input."),
        Doc("where", "where [/r dir] pattern", "Finds executables on the PATH; useful as <code>where /q git || echo Git is missing</code>."),
        Doc("chcp", "chcp [codePage]", "Shows or changes the console code page. <code>chcp 65001 &gt;nul</code> switches to UTF-8 so non-ASCII text in a UTF-8 script is read correctly."),
        Doc("wmic", "wmic …", "Windows Management Instrumentation command line. <b>Deprecated</b>: disabled by default on Windows 11 24H2 and removed in 25H2. Use PowerShell <code>Get-CimInstance</code> instead."),
        Doc("powershell", "powershell [-NoProfile] [-ExecutionPolicy Bypass] -Command \"…\" | -File script.ps1", "Runs Windows PowerShell 5.1. <code>pwsh</code> runs PowerShell 7 when installed."),
        Doc("net", "net session | user | use | start | stop …", "Manages users, shares and services. <code>net session &gt;nul 2&gt;&amp;1</code> is a common check for administrator rights."),
        Doc("sc", "sc query | start | stop | config service …", "Controls Windows services."),
        Doc("taskkill", "taskkill [/f] [/t] /im name | /pid id", "Ends processes; <code>/t</code> ends child processes too, <code>/f</code> forces it."),
        Doc("tasklist", "tasklist [/fi \"filter\"] [/fo csv] [/nh]", "Lists running processes."),
        Doc("reg", "reg query | add | delete | export | import …", "Reads and writes the registry."),
        Doc("icacls", "icacls path [/grant | /deny | /remove user:perm] [/t]", "Shows and changes file permissions. Replaces the deprecated <code>cacls</code>."),
        Doc("schtasks", "schtasks /create | /run | /delete | /query …", "Manages scheduled tasks."),
        Doc("forfiles", "forfiles [/p path] [/m mask] [/s] [/d -days] /c \"cmd /c …\"", "Runs a command for files matching criteria; <code>/d -30</code> selects files older than 30 days."),
        Doc("certutil", "certutil -hashfile file SHA256", "Certificate utility; often used to compute file hashes."),
        Doc("cmd", "cmd [/c | /k] [/v:on] [/e:on] command", "Starts a new command interpreter. <code>/c</code> runs a command and exits, <code>/v:on</code> enables delayed expansion."),
        Doc("cscript", "cscript //nologo script.vbs", "Runs Windows Script Host scripts. <b>VBScript is deprecated</b> and becomes an optional feature; prefer PowerShell."),
        Doc("wscript", "wscript script.vbs", "Runs Windows Script Host scripts with a GUI host. <b>VBScript is deprecated</b>."),
    )

    val MODIFIER_DOCS = listOf(
        "%~1" to "removes surrounding quotes",
        "%~f1" to "full path",
        "%~d1" to "drive letter",
        "%~p1" to "path without drive",
        "%~n1" to "file name without extension",
        "%~x1" to "extension",
        "%~s1" to "short 8.3 names",
        "%~a1" to "attributes",
        "%~t1" to "date and time",
        "%~z1" to "size",
        "%~\$PATH:1" to "first match on PATH",
        "%~dp0" to "the folder of the running script, with a trailing backslash",
    )

    val DYNAMIC_VARIABLES = mapOf(
        "errorlevel" to "Exit code of the last command that set it. Read it with <code>%ERRORLEVEL%</code> outside blocks, <code>!ERRORLEVEL!</code> inside blocks.",
        "cd" to "The current directory.",
        "date" to "The current date in the regional format.",
        "time" to "The current time in the regional format.",
        "random" to "A random number from 0 to 32767.",
        "cmdcmdline" to "The command line that started cmd.exe.",
        "cmdextversion" to "The version of command extensions.",
        "highestnumanodenumber" to "The highest NUMA node number on this computer.",
        "__cd__" to "The current directory with a trailing backslash.",
    )

    val WELL_KNOWN_ENVIRONMENT = setOf(
        "allusersprofile", "appdata", "commonprogramfiles", "commonprogramfiles(x86)", "commonprogramw6432", "computername",
        "comspec", "driverdata", "homedrive", "homepath", "localappdata", "logonserver", "number_of_processors", "os", "path",
        "pathext", "processor_architecture", "processor_architew6432", "processor_identifier", "processor_level",
        "processor_revision", "programdata", "programfiles", "programfiles(x86)", "programw6432", "prompt", "psmodulepath",
        "public", "sessionname", "systemdrive", "systemroot", "temp", "tmp", "userdomain", "userdomain_roamingprofile",
        "username", "userprofile", "windir", "onedrive", "java_home", "pythonpath", "nodejs", "ci", "github_workspace",
    )

    val BUILTIN_NAMES: Set<String> = INTERNAL.map { it.name }.toSet() + setOf("dpath", "keys", "goto", "if", "for", "call", "set", "echo")

    private val ALL = (INTERNAL + EXTERNAL).associateBy { it.name }

    fun find(name: String): Doc? = ALL[name.lowercase().removeSuffix(".exe").trimEnd('.', '\\')]

    fun url(doc: Doc) = "https://learn.microsoft.com/windows-server/administration/windows-commands/${doc.page}"

    /** Commands that are batch files on Windows: starting them without `call` never returns. */
    val BATCH_WRAPPERS = setOf(
        "npm", "npx", "pnpm", "yarn", "mvn", "mvnw", "gradle", "gradlew", "ant", "ng", "tsc", "code", "az", "gcloud",
        "conda", "activate", "deactivate", "flutter", "firebase", "nx", "lerna", "vue", "react-native", "ionic", "cordova",
        "sfdx", "sf", "nest", "jest", "eslint", "prettier", "webpack", "vite", "corepack", "vcvarsall", "vcvars64", "vcvars32",
    )
}
