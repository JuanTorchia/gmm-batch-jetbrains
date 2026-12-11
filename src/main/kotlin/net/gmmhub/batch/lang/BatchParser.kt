package net.gmmhub.batch.lang

import com.intellij.lang.ASTNode
import com.intellij.lang.PsiBuilder
import com.intellij.lang.PsiParser
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import net.gmmhub.batch.lang.BatchElements as E
import net.gmmhub.batch.lang.BatchTokens as T

class BatchParser : PsiParser {
    override fun parse(root: IElementType, builder: PsiBuilder): ASTNode {
        val file = builder.mark()
        while (!builder.eof()) {
            val before = builder.currentOffset
            parseLine(builder)
            if (builder.currentOffset == before && !builder.eof()) builder.advanceLexer()
        }
        file.done(root)
        return builder.treeBuilt
    }

    private fun parseLine(b: PsiBuilder) {
        when (b.tokenType) {
            T.NEWLINE -> b.advanceLexer()
            T.LABEL -> parseLabel(b)
            else -> parseCommandList(b)
        }
    }

    private fun parseLabel(b: PsiBuilder) {
        val m = b.mark()
        b.advanceLexer()
        m.done(E.LABEL_DEFINITION)
    }

    private fun atTerminator(b: PsiBuilder): Boolean = b.eof() || b.tokenType in TERMINATORS

    private fun parseCommandList(b: PsiBuilder) {
        parseCommand(b)
        while (true) {
            when {
                b.tokenType in T.COMMAND_SEPARATORS -> {
                    b.advanceLexer()
                    if (!atTerminator(b)) parseCommand(b)
                }
                atTerminator(b) -> return
                else -> parseArgs(b)
            }
        }
    }

    private fun parseCommand(b: PsiBuilder, ifBody: Boolean = false) {
        if (atTerminator(b)) return
        val m = b.mark()
        if (b.tokenType == T.AT) b.advanceLexer()
        when (b.tokenType) {
            T.LPAREN -> { parseBlock(b); parseArgs(b); if (!ifBody && b.tokenType == T.ELSE) parseStrayElse(b); m.done(E.BLOCK) }
            T.IF -> { parseIf(b); m.done(E.IF_COMMAND) }
            T.FOR -> { parseFor(b); m.done(E.FOR_COMMAND) }
            T.GOTO -> {
                b.advanceLexer()
                parseLabelReference(b)
                parseArgs(b)
                m.done(E.GOTO_COMMAND)
            }
            T.CALL -> {
                b.advanceLexer()
                if (b.tokenType == T.LABEL_REF) {
                    parseLabelReference(b)
                    parseArgs(b)
                } else {
                    parseCommand(b)
                }
                m.done(E.CALL_COMMAND)
            }
            T.SET -> { parseSet(b); m.done(E.SET_COMMAND) }
            T.ECHO -> { b.advanceLexer(); parseArgs(b); m.done(E.ECHO_COMMAND) }
            T.LABEL -> { m.drop(); parseLabel(b) }
            else -> {
                if (atTerminator(b)) { m.drop(); return }
                parseCommandName(b)
                parseArgs(b)
                m.done(E.SIMPLE_COMMAND)
            }
        }
    }

    private fun parseStrayElse(b: PsiBuilder) {
        val m = b.mark()
        b.advanceLexer()
        parseCommand(b)
        m.error("'else' must follow the closing parenthesis of an 'if' command")
    }

    private fun parseBlock(b: PsiBuilder) {
        b.advanceLexer()
        while (true) {
            when {
                b.eof() -> { b.error("')' expected: this block is never closed"); return }
                b.tokenType == T.RPAREN -> { b.advanceLexer(); return }
                b.tokenType == T.NEWLINE -> b.advanceLexer()
                b.tokenType == T.LABEL -> parseLabel(b)
                else -> {
                    val before = b.currentOffset
                    parseCommandList(b)
                    if (b.currentOffset == before && b.tokenType != T.RPAREN && !b.eof()) b.advanceLexer()
                }
            }
        }
    }

    private fun parseIf(b: PsiBuilder) {
        b.advanceLexer()
        val condition = b.mark()
        if (b.tokenType == T.OPTION) b.advanceLexer()
        if (b.tokenType == T.NOT) b.advanceLexer()
        if (b.tokenType == T.CONDITION_KEYWORD) {
            b.advanceLexer()
            if (b.tokenType == T.VARIABLE_NAME) wrap(b, E.VARIABLE_USAGE) else parseWord(b)
        } else {
            parseWord(b)
            if (b.tokenType == T.COMPARE_OP) {
                b.advanceLexer()
                parseWord(b)
            }
        }
        condition.done(E.CONDITION)
        if (atTerminator(b)) {
            b.error("Command expected after the 'if' condition")
            return
        }
        parseCommand(b, ifBody = true)
        if (b.tokenType == T.ELSE) {
            val branch = b.mark()
            b.advanceLexer()
            if (atTerminator(b)) b.error("Command expected after 'else'") else parseCommand(b)
            branch.done(E.ELSE_BRANCH)
        }
    }

    private fun parseFor(b: PsiBuilder) {
        b.advanceLexer()
        while (!atTerminator(b) && b.tokenType != T.IN && b.tokenType != T.LPAREN) b.advanceLexer()
        if (b.tokenType != T.IN) {
            b.error("'in' expected")
            return
        }
        b.advanceLexer()
        if (b.tokenType != T.LPAREN) {
            b.error("'(' expected")
            return
        }
        val list = b.mark()
        b.advanceLexer()
        while (!b.eof() && b.tokenType != T.RPAREN) parsePiece(b)
        if (b.tokenType == T.RPAREN) b.advanceLexer()
        list.done(E.FOR_LIST)
        if (b.tokenType != T.DO) {
            b.error("'do' expected")
            return
        }
        b.advanceLexer()
        if (atTerminator(b)) b.error("Command expected after 'do'") else parseCommand(b)
    }

    private fun parseSet(b: PsiBuilder) {
        b.advanceLexer()
        if (b.tokenType == T.OPTION && b.tokenText.equals("/a", ignoreCase = true)) {
            b.advanceLexer()
            while (!atTerminator(b)) {
                if (b.tokenType == T.ARITH_IDENT) {
                    if (b.lookAhead(1) == T.ARITH_ASSIGN) wrap(b, E.VARIABLE_DEFINITION) else wrap(b, E.VARIABLE_USAGE)
                } else {
                    parsePiece(b)
                }
            }
            return
        }
        if (b.tokenType == T.OPTION) b.advanceLexer()
        if (b.tokenType == T.QUOTE) b.advanceLexer()
        if (b.tokenType == T.VARIABLE_NAME && b.lookAhead(1) == T.ASSIGN && b.rawLookup(1) != TokenType.WHITE_SPACE) {
            wrap(b, E.VARIABLE_DEFINITION)
        }
        parseArgs(b)
    }

    private fun parseLabelReference(b: PsiBuilder) {
        if (b.tokenType != T.LABEL_REF && b.tokenType !in T.VARIABLES) return
        val m = b.mark()
        parsePiece(b)
        while (!atTerminator(b) && adjacent(b) && (b.tokenType == T.LABEL_REF || b.tokenType in T.VARIABLES)) parsePiece(b)
        m.done(E.LABEL_REFERENCE)
    }

    private fun parseCommandName(b: PsiBuilder) {
        val m = b.mark()
        parsePiece(b)
        while (!atTerminator(b) && adjacent(b) && b.tokenType in NAME_PIECES) parsePiece(b)
        m.done(E.COMMAND_NAME)
    }

    private fun parseArgs(b: PsiBuilder) {
        while (!atTerminator(b)) {
            if (b.tokenType == T.REDIRECT) {
                val m = b.mark()
                b.advanceLexer()
                parseWord(b)
                m.done(E.REDIRECTION)
            } else {
                parsePiece(b)
            }
        }
    }

    /** One word made of adjacent pieces (no whitespace in between). */
    private fun parseWord(b: PsiBuilder) {
        if (atTerminator(b) || b.tokenType == T.COMPARE_OP) return
        parsePiece(b)
        while (!atTerminator(b) && adjacent(b) && b.tokenType != T.COMPARE_OP && b.tokenType != T.REDIRECT) parsePiece(b)
    }

    private fun parsePiece(b: PsiBuilder) {
        when (b.tokenType) {
            T.VARIABLE, T.DELAYED_VARIABLE -> wrap(b, E.VARIABLE_USAGE)
            else -> b.advanceLexer()
        }
    }

    private fun adjacent(b: PsiBuilder): Boolean {
        val previous = b.rawLookup(-1)
        return previous != TokenType.WHITE_SPACE && previous != T.LINE_CONTINUATION && previous !in T.COMMENTS
    }

    private fun wrap(b: PsiBuilder, type: IElementType) {
        val m = b.mark()
        b.advanceLexer()
        m.done(type)
    }

    companion object {
        private val TERMINATORS = TokenSet.create(T.NEWLINE, T.AND, T.AND_AND, T.OR_OR, T.PIPE, T.RPAREN, T.ELSE)
        private val NAME_PIECES = TokenSet.create(
            T.COMMAND, T.BUILTIN_COMMAND, T.STRING, T.VARIABLE, T.DELAYED_VARIABLE, T.ARGUMENT, T.FOR_VARIABLE, T.ESCAPE, T.ESCAPED_PERCENT,
        )
    }
}
