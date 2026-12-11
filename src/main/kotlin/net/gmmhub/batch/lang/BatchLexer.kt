package net.gmmhub.batch.lang

import com.intellij.lexer.LexerBase
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import net.gmmhub.batch.lang.BatchTokens as T

/**
 * Lexer that follows how cmd.exe reads a script: keywords only where a command starts, a closing parenthesis only
 * closes a block that is open, and a half-typed line never breaks the rest of the file. The whole range is scanned
 * at once; restart points (state 0) are line starts outside blocks.
 */
class BatchLexer : LexerBase() {
    private var buffer: CharSequence = ""
    private var endOffset = 0
    private var tokens = BatchScanner.Result.EMPTY
    private var index = 0

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        this.buffer = buffer
        this.endOffset = endOffset
        this.tokens = BatchScanner(buffer, startOffset, endOffset).scan()
        this.index = 0
    }

    override fun getState(): Int = if (index < tokens.size) tokens.states[index] else 0
    override fun getTokenType(): IElementType? = if (index < tokens.size) tokens.types[index] else null
    override fun getTokenStart(): Int = if (index < tokens.size) tokens.starts[index] else endOffset
    override fun getTokenEnd(): Int = if (index < tokens.size) tokens.ends[index] else endOffset
    override fun advance() { index++ }
    override fun getBufferSequence(): CharSequence = buffer
    override fun getBufferEnd(): Int = endOffset
}

internal class BatchScanner(private val buf: CharSequence, private val start: Int, private val end: Int) {
    class Result(val types: List<IElementType>, val starts: IntArray, val ends: IntArray, val states: IntArray) {
        val size get() = types.size
        companion object { val EMPTY = Result(emptyList(), IntArray(0), IntArray(0), IntArray(0)) }
    }

    private val types = ArrayList<IElementType>()
    private val starts = ArrayList<Int>()
    private val ends = ArrayList<Int>()
    private val states = ArrayList<Int>()
    private var pos = start
    private var depth = 0
    private var afterNewline = true
    private var inForList = false

    fun scan(): Result {
        while (pos < end) {
            val before = pos
            scanLine()
            if (pos == before) add(T.WORD, 1)
        }
        return Result(types, starts.toIntArray(), ends.toIntArray(), states.toIntArray())
    }

    private fun add(type: IElementType, length: Int) {
        val tokenEnd = minOf(pos + length, end)
        if (tokenEnd <= pos) return
        types += type
        starts += pos
        ends += tokenEnd
        states += if (afterNewline && depth == 0 && !inForList) 0 else 1
        afterNewline = type == T.NEWLINE
        pos = tokenEnd
    }

    private fun ch(at: Int = pos): Char = if (at < end) buf[at] else '\u0000'
    private fun atEnd(at: Int = pos) = at >= end
    private fun isNewline(at: Int = pos) = at < end && (buf[at] == '\n' || buf[at] == '\r')
    private fun isBlank(c: Char) = c == ' ' || c == '\t' || c == '\u000B' || c == '\u000C' || c == ' '

    private fun newlineLength(at: Int = pos): Int = when {
        at >= end -> 0
        buf[at] == '\r' && at + 1 < end && buf[at + 1] == '\n' -> 2
        buf[at] == '\r' || buf[at] == '\n' -> 1
        else -> 0
    }

    private fun skipBlanks(commandStart: Boolean = false) {
        var p = pos
        while (p < end) {
            val c = buf[p]
            if (isBlank(c) || (commandStart && (c == ',' || c == ';' || c == '='))) p++ else break
        }
        if (p > pos) add(TokenType.WHITE_SPACE, p - pos)
    }

    private fun lineEnd(from: Int = pos): Int {
        var p = from
        while (p < end && buf[p] != '\n' && buf[p] != '\r') p++
        return p
    }

    /** True at a command terminator: newline, end, `&`, `|`, or `)` closing an open block. */
    private fun atTerminator(): Boolean {
        if (atEnd() || isNewline()) return true
        val c = ch()
        return c == '&' || c == '|' || (c == ')' && depth > 0)
    }

    /** Lowercase plain word at [at] made of letters, digits and a few punctuation characters. */
    private fun plainWord(at: Int = pos): String {
        var p = at
        while (p < end) {
            val c = buf[p]
            if (c.isLetterOrDigit() || c == '_' || c == '-' || c == '.') p++ else break
        }
        return buf.subSequence(at, p).toString().lowercase()
    }

    private fun keywordAt(word: String, delimiters: String = " \t\r\n/(;,=\"&|<>"): Boolean {
        if (end - pos < word.length) return false
        for (i in word.indices) if (buf[pos + i].lowercaseChar() != word[i]) return false
        val next = pos + word.length
        return next >= end || delimiters.indexOf(buf[next]) >= 0 || (depth > 0 && buf[next] == ')')
    }

    private fun scanLine() {
        skipBlanks(commandStart = true)
        if (atEnd()) return
        if (isNewline()) { add(T.NEWLINE, newlineLength()); return }
        if (ch() == ':') scanLabelLine() else scanCommandList()
        if (isNewline()) add(T.NEWLINE, newlineLength())
    }

    private fun scanLabelLine() {
        if (ch(pos + 1) == ':') { add(T.COLON_COMMENT, lineEnd() - pos); return }
        var p = pos + 1
        while (p < end && !isBlank(buf[p]) && buf[p] != '\n' && buf[p] != '\r' && "+:;,=<>|&".indexOf(buf[p]) < 0) p++
        add(T.LABEL, p - pos)
        skipBlanks()
        val eol = lineEnd()
        if (eol > pos) add(T.COMMENT, eol - pos)
    }

    private fun scanCommandList() {
        while (true) {
            scanCommand()
            skipBlanks()
            if (atEnd() || isNewline()) return
            when (ch()) {
                '&' -> if (ch(pos + 1) == '&') add(T.AND_AND, 2) else add(T.AND, 1)
                '|' -> if (ch(pos + 1) == '|') add(T.OR_OR, 2) else add(T.PIPE, 1)
                ')' -> if (depth > 0) return else add(T.WORD, 1)
                else -> add(T.WORD, 1)
            }
        }
    }

    private fun scanCommand() {
        skipBlanks(commandStart = true)
        if (atTerminator()) return
        if (ch() == '@') {
            add(T.AT, 1)
            skipBlanks(commandStart = true)
            if (atTerminator()) return
        }
        when {
            ch() == '(' -> { add(T.LPAREN, 1); depth++; scanBlockBody() }
            ch() == ':' && ch(pos + 1) == ':' -> add(T.COLON_COMMENT, lineEnd() - pos)
            keywordAt("rem", " \t\r\n/:") -> add(T.COMMENT, lineEnd() - pos)
            keywordAt("if") -> { add(T.IF, 2); scanIf() }
            keywordAt("for") -> { add(T.FOR, 3); scanFor() }
            keywordAt("goto", " \t\r\n:;,=") -> { add(T.GOTO, 4); scanGoto() }
            keywordAt("call", " \t\r\n:;,=") -> { add(T.CALL, 4); scanCall() }
            keywordAt("set", " \t\r\n/;,=\"") -> { add(T.SET, 3); scanSet() }
            keywordAt("echo", " \t\r\n.:(/\\,;=+[]") -> {
                add(T.ECHO, 4)
                if (!atTerminator() && ".:(/\\,;=+[]".indexOf(ch()) >= 0) add(T.WORD, 1)
                scanArgs(options = false)
            }
            else -> { scanCommandName(); scanArgs(options = true) }
        }
    }

    private fun scanBlockBody() {
        while (pos < end) {
            skipBlanks(commandStart = true)
            if (atEnd()) return
            if (isNewline()) {
                add(T.NEWLINE, newlineLength())
                skipBlanks(commandStart = true)
                if (ch() == ':') scanLabelLine()
                continue
            }
            if (ch() == ')') {
                add(T.RPAREN, 1)
                depth--
                scanAfterBlock()
                return
            }
            val before = pos
            scanCommandList()
            if (pos == before) add(T.WORD, 1)
        }
    }

    private fun scanAfterBlock() {
        skipBlanks()
        if (keywordAt("else")) {
            add(T.ELSE, 4)
            scanCommand()
            return
        }
        scanArgs(options = false)
    }

    private fun scanCommandName() {
        val nameStart = pos
        while (!atTerminator() && !isBlank(ch())) {
            when (ch()) {
                '"' -> scanString()
                '%' -> scanPercent(T.COMMAND)
                '!' -> scanBang(T.COMMAND)
                '^' -> scanCaret()
                '<', '>' -> return
                else -> {
                    var p = pos
                    while (p < end) {
                        val c = buf[p]
                        if (isBlank(c) || c == '\n' || c == '\r' || "\"%!^&|<>".indexOf(c) >= 0 || (c == ')' && depth > 0)) break
                        if (c == '/' && p > pos && pos == nameStart) break
                        p++
                    }
                    if (p == pos) p++
                    val text = buf.subSequence(pos, p).toString().lowercase()
                    val builtin = pos == nameStart && text.trimEnd('.', '\\') in BatchCommands.BUILTIN_NAMES
                    add(if (builtin) T.BUILTIN_COMMAND else T.COMMAND, p - pos)
                    if (ch() == '/') return
                }
            }
        }
    }

    private fun scanArgs(options: Boolean) {
        var wordStart = true
        while (!atTerminator()) {
            val c = ch()
            when {
                isBlank(c) -> { skipBlanks(); wordStart = true; continue }
                c == '^' -> scanCaret()
                c == '<' || c == '>' || (c.isDigit() && wordStart && (ch(pos + 1) == '>' || ch(pos + 1) == '<')) -> scanRedirect()
                c == '"' -> scanString()
                c == '%' -> scanPercent(T.WORD)
                c == '!' -> scanBang(T.WORD)
                options && wordStart && c == '/' && (ch(pos + 1).isLetterOrDigit() || ch(pos + 1) == '?') -> {
                    var p = pos + 1
                    while (p < end && (buf[p].isLetterOrDigit() || buf[p] == '?' || buf[p] == '-')) p++
                    add(T.OPTION, p - pos)
                }
                else -> scanPlain(T.WORD)
            }
            wordStart = false
        }
    }

    private fun scanPlain(type: IElementType, stopAt: String = "") {
        var p = pos
        while (p < end) {
            val c = buf[p]
            if (isBlank(c) || c == '\n' || c == '\r' || "\"%!^&|<>".indexOf(c) >= 0 || stopAt.indexOf(c) >= 0) break
            if (c == ')' && depth > 0) break
            p++
        }
        add(type, maxOf(1, p - pos))
    }

    private fun scanCaret() {
        val nl = newlineLength(pos + 1)
        when {
            nl > 0 -> add(T.LINE_CONTINUATION, 1 + nl)
            pos + 1 < end -> add(T.ESCAPE, 2)
            else -> add(T.WORD, 1)
        }
    }

    private fun scanRedirect() {
        var p = pos
        if (buf[p].isDigit()) p++
        if (p < end && buf[p] == '>') {
            p++
            if (p < end && buf[p] == '>') p++
        } else if (p < end && buf[p] == '<') {
            p++
        }
        if (p + 1 < end && buf[p] == '&' && buf[p + 1].isDigit()) p += 2
        add(T.REDIRECT, p - pos)
        skipBlanks()
        while (!atTerminator() && !isBlank(ch()) && ch() != '<' && ch() != '>') {
            when (ch()) {
                '"' -> scanString()
                '%' -> scanPercent(T.WORD)
                '!' -> scanBang(T.WORD)
                '^' -> scanCaret()
                else -> scanPlain(T.WORD)
            }
        }
    }

    private fun scanString() {
        var pieceStart = pos
        pos++
        fun flush() {
            if (pos > pieceStart) {
                val stop = pos
                pos = pieceStart
                add(T.STRING, stop - pieceStart)
            }
        }
        while (pos < end && !isNewline()) {
            val c = buf[pos]
            if (c == '"') { pos++; flush(); return }
            if (c == '%' || c == '!') {
                val match = if (c == '%') matchPercent(pos) else matchBang(pos)
                if (match != null) {
                    flush()
                    add(match.first, match.second)
                    pieceStart = pos
                    continue
                }
                if (c == '%' && ch(pos + 1) == '%') { pos += 2; continue }
            }
            pos++
        }
        flush()
    }

    private fun scanPercent(plainType: IElementType) {
        val match = matchPercent(pos)
        when {
            match != null -> add(match.first, match.second)
            ch(pos + 1) == '%' -> add(T.ESCAPED_PERCENT, 2)
            else -> add(plainType, 1)
        }
    }

    private fun scanBang(plainType: IElementType) {
        val match = matchBang(pos)
        if (match != null) add(match.first, match.second) else add(plainType, 1)
    }

    private fun matchModifiers(at: Int, isTarget: (Char) -> Boolean): Int? {
        // at points just after '~'. Returns the index just after the variable character.
        var p = at
        while (p < end && BatchCommands.MODIFIERS.indexOf(buf[p].lowercaseChar()) >= 0) p++
        if (p < end && buf[p] == '$') {
            val colon = (p + 1 until lineEnd(p)).firstOrNull { buf[it] == ':' } ?: return null
            p = colon + 1
            return if (p < end && isTarget(buf[p])) p + 1 else null
        }
        if (p < end && isTarget(buf[p])) return p + 1
        // The last modifier letter may itself be the variable name (%%~f, %%~nxa).
        return if (p > at && isTarget(buf[p - 1])) p else null
    }

    fun matchPercent(at: Int): Pair<IElementType, Int>? {
        if (at + 1 >= end) return null
        val next = buf[at + 1]
        if (next == '%') {
            if (at + 2 >= end) return null
            val c = buf[at + 2]
            if (c == '~') {
                val stop = matchModifiers(at + 3) { isForVarChar(it) } ?: return null
                return T.FOR_VARIABLE to (stop - at)
            }
            return if (isForVarChar(c)) T.FOR_VARIABLE to 3 else null
        }
        if (next.isDigit() || next == '*') return T.ARGUMENT to 2
        if (next == '~') {
            val stop = matchModifiers(at + 2) { it.isDigit() }
            if (stop != null) return T.ARGUMENT to (stop - at)
        }
        if (isBlank(next) || next == '\n' || next == '\r') return null
        var p = at + 1
        while (p < end && buf[p] != '%' && buf[p] != '\n' && buf[p] != '\r') p++
        if (p >= end || buf[p] != '%' || p == at + 1) return null
        return T.VARIABLE to (p - at + 1)
    }

    fun matchBang(at: Int): Pair<IElementType, Int>? {
        var p = at + 1
        var sawColon = false
        while (p < end && buf[p] != '!' && buf[p] != '\n' && buf[p] != '\r') {
            val c = buf[p]
            if (c == ':') sawColon = true
            if (!sawColon && (isBlank(c) || c == '%' || c == '"' || c == '^' || c == '&' || c == '|' || c == '<' || c == '>' || c == '(' || c == ')')) return null
            p++
        }
        if (p >= end || buf[p] != '!' || p == at + 1 || buf[at + 1] == '=' || buf[at + 1] == ':') return null
        return T.DELAYED_VARIABLE to (p - at + 1)
    }

    private fun isForVarChar(c: Char) = c.isLetterOrDigit() || c == '#' || c == '@' || c == '$' || c == '?' || c == '_'

    private fun scanOperand() {
        while (!atTerminator() && !isBlank(ch())) {
            when (ch()) {
                '"' -> scanString()
                '%' -> scanPercent(T.WORD)
                '!' -> scanBang(T.WORD)
                '^' -> scanCaret()
                '<', '>' -> return
                '=' -> if (ch(pos + 1) == '=') return else add(T.WORD, 1)
                else -> scanPlain(T.WORD, "=")
            }
        }
    }

    private fun scanIf() {
        skipBlanks()
        if (keywordAt("/i")) { add(T.OPTION, 2); skipBlanks() }
        if (keywordAt("not")) { add(T.NOT, 3); skipBlanks() }
        when {
            keywordAt("exist") -> { add(T.CONDITION_KEYWORD, 5); skipBlanks(); scanOperand() }
            keywordAt("defined") -> {
                add(T.CONDITION_KEYWORD, 7)
                skipBlanks()
                val word = plainWord()
                val p = pos + word.length
                if (word.isNotEmpty() && (p >= end || isBlank(buf[p]) || buf[p] == '(' || isNewline(p))) add(T.VARIABLE_NAME, word.length) else scanOperand()
            }
            keywordAt("errorlevel") || keywordAt("cmdextversion") -> {
                add(T.CONDITION_KEYWORD, plainWord().length)
                skipBlanks()
                if (ch().isDigit()) {
                    var p = pos
                    while (p < end && buf[p].isDigit()) p++
                    add(T.NUMBER, p - pos)
                } else {
                    scanOperand()
                }
            }
            else -> {
                scanOperand()
                skipBlanks()
                if (ch() == '=' && ch(pos + 1) == '=') {
                    add(T.COMPARE_OP, 2)
                } else {
                    val op = plainWord()
                    if (op in COMPARE_WORDS && keywordAt(op)) add(T.COMPARE_OP, 3)
                }
                skipBlanks()
                scanOperand()
            }
        }
        scanCommand()
    }

    private fun scanFor() {
        while (true) {
            skipBlanks()
            if (atTerminator()) return
            val c = ch()
            when {
                c == '/' -> scanPlain(T.OPTION)
                c == '"' -> scanString()
                c == '%' -> {
                    val match = matchPercent(pos)
                    if (match != null && match.first == T.FOR_VARIABLE) {
                        add(T.FOR_VARIABLE, match.second)
                    } else if (pos + 1 < end && isForVarChar(buf[pos + 1]) && (pos + 2 >= end || isBlank(buf[pos + 2]))) {
                        add(T.FOR_VARIABLE_SINGLE, 2)
                    } else {
                        scanPercent(T.WORD)
                        continue
                    }
                    break
                }
                keywordAt("in") -> break
                else -> scanPlain(T.WORD)
            }
        }
        skipBlanks()
        if (keywordAt("in")) add(T.IN, 2)
        skipBlanks()
        if (ch() != '(') { scanArgs(options = false); return }
        add(T.LPAREN, 1)
        inForList = true
        scanForList()
        inForList = false
        if (ch() == ')') add(T.RPAREN, 1) else return
        skipBlanks()
        if (keywordAt("do")) {
            add(T.DO, 2)
            scanCommand()
        } else {
            scanArgs(options = false)
        }
    }

    private fun scanForList() {
        while (pos < end) {
            val c = ch()
            when {
                c == ')' -> return
                isNewline() -> add(T.NEWLINE, newlineLength())
                isBlank(c) -> skipBlanks()
                c == '\'' || c == '`' -> {
                    var p = pos + 1
                    while (p < end && buf[p] != c && buf[p] != '\n' && buf[p] != '\r') p++
                    if (p < end && buf[p] == c) p++
                    add(T.STRING, p - pos)
                }
                c == '"' -> scanString()
                c == '%' -> scanPercent(T.WORD)
                c == '!' -> scanBang(T.WORD)
                c == '^' -> scanCaret()
                else -> {
                    var p = pos
                    while (p < end) {
                        val d = buf[p]
                        if (isBlank(d) || d == '\n' || d == '\r' || "\"%!^)'`".indexOf(d) >= 0) break
                        p++
                    }
                    add(T.WORD, maxOf(1, p - pos))
                }
            }
        }
    }

    private fun scanLabelReference() {
        while (!atTerminator() && !isBlank(ch())) {
            when (ch()) {
                '%' -> scanPercent(T.LABEL_REF)
                '!' -> scanBang(T.LABEL_REF)
                '^' -> scanCaret()
                '"', '<', '>' -> return
                else -> scanPlain(T.LABEL_REF)
            }
        }
    }

    private fun scanGoto() {
        skipBlanks(commandStart = true)
        scanLabelReference()
        scanArgs(options = false)
    }

    private fun scanCall() {
        skipBlanks(commandStart = true)
        if (ch() == ':') {
            scanLabelReference()
            scanArgs(options = true)
        } else {
            scanCommand()
        }
    }

    private fun scanSet() {
        skipBlanks()
        if (keywordAt("/a")) {
            add(T.OPTION, 2)
            skipBlanks()
            scanArithmetic()
            return
        }
        if (keywordAt("/p")) { add(T.OPTION, 2); skipBlanks() }
        if (ch() == '"') {
            add(T.QUOTE, 1)
            scanSetName()
            if (ch() == '=') {
                add(T.ASSIGN, 1)
                var pieceStart = pos
                fun flush() {
                    if (pos > pieceStart) { val stop = pos; pos = pieceStart; add(T.STRING, stop - pieceStart) }
                }
                val lastQuote = lastQuoteOnLine()
                while (pos < end && !isNewline() && pos != lastQuote) {
                    val c = buf[pos]
                    if (c == '%' || c == '!') {
                        val match = if (c == '%') matchPercent(pos) else matchBang(pos)
                        if (match != null) { flush(); add(match.first, match.second); pieceStart = pos; continue }
                    }
                    pos++
                }
                flush()
                if (ch() == '"') add(T.QUOTE, 1)
            }
            scanArgs(options = false)
            return
        }
        if (!hasAssignmentAhead()) { scanArgs(options = false); return }
        scanSetName()
        if (ch() == '=') add(T.ASSIGN, 1)
        scanArgs(options = false)
    }

    /** The closing quote of `set "name=value"`: the last quote before the end of the command. */
    private fun lastQuoteOnLine(): Int {
        var last = -1
        var quoted = true
        var p = pos
        while (p < end && buf[p] != '\n' && buf[p] != '\r') {
            val c = buf[p]
            if (c == '"') { last = p; quoted = !quoted }
            else if (!quoted && (c == '&' || c == '|' || (c == ')' && depth > 0))) break
            else if (!quoted && c == '^') p++
            p++
        }
        return last
    }

    private fun hasAssignmentAhead(): Boolean {
        var p = pos
        while (p < end) {
            val c = buf[p]
            if (c == '=') return p > pos
            if (c == '\n' || c == '\r' || c == '&' || c == '|' || c == '<' || c == '>' || c == '"') return false
            if (c == ')' && depth > 0) return false
            p++
        }
        return false
    }

    private fun scanSetName() {
        val nameStart = pos
        while (pos < end && !isNewline() && ch() != '=' && ch() != '"') {
            val c = ch()
            if (c == '%' || c == '!') {
                val match = if (c == '%') matchPercent(pos) else matchBang(pos)
                if (match != null) { add(match.first, match.second); continue }
            }
            if (c == '^') { scanCaret(); continue }
            var p = pos
            while (p < end && buf[p] != '=' && buf[p] != '"' && buf[p] != '%' && buf[p] != '!' && buf[p] != '^' &&
                buf[p] != '\n' && buf[p] != '\r') p++
            add(T.VARIABLE_NAME, maxOf(1, p - pos))
        }
        if (pos == nameStart) return
    }

    private fun scanArithmetic() {
        var quoted = false
        while (pos < end && !isNewline()) {
            val c = ch()
            if (!quoted && (c == '&' || c == '|' || (c == ')' && depth > 0))) return
            when {
                isBlank(c) -> skipBlanks()
                c == '"' -> { add(T.QUOTE, 1); quoted = !quoted }
                c.isLetter() || c == '_' || c == '$' || c == '#' || c == '@' -> {
                    var p = pos
                    while (p < end && (buf[p].isLetterOrDigit() || "_\$#@.".indexOf(buf[p]) >= 0)) p++
                    add(T.ARITH_IDENT, p - pos)
                }
                c.isDigit() -> {
                    var p = pos
                    while (p < end && buf[p].isLetterOrDigit()) p++
                    add(T.NUMBER, p - pos)
                }
                c == '%' -> {
                    if (ch(pos + 1) == '%') {
                        if (ch(pos + 2) == '=') add(T.ARITH_ASSIGN, 3) else add(T.ARITH_OP, 2)
                    } else {
                        val match = matchPercent(pos)
                        if (match != null) add(match.first, match.second) else add(T.ARITH_OP, 1)
                    }
                }
                c == '!' -> {
                    val match = matchBang(pos)
                    if (match != null) add(match.first, match.second)
                    else if (ch(pos + 1) == '=') add(T.ARITH_OP, 2) else add(T.ARITH_OP, 1)
                }
                c == '^' && !quoted -> scanCaret()
                !quoted && (c == '<' || c == '>') -> scanRedirect()
                (c == '<' || c == '>') && ch(pos + 1) == c -> if (ch(pos + 2) == '=') add(T.ARITH_ASSIGN, 3) else add(T.ARITH_OP, 2)
                c == '=' -> add(T.ARITH_ASSIGN, 1)
                "+-*/&|^".indexOf(c) >= 0 && ch(pos + 1) == '=' -> add(T.ARITH_ASSIGN, 2)
                else -> add(T.ARITH_OP, 1)
            }
        }
    }

    companion object {
        private val COMPARE_WORDS = setOf("equ", "neq", "lss", "leq", "gtr", "geq")
    }
}
