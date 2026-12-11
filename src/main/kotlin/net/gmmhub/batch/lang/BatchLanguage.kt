package net.gmmhub.batch.lang

import com.intellij.lang.Language
import com.intellij.openapi.fileTypes.LanguageFileType
import com.intellij.openapi.util.IconLoader
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import javax.swing.Icon

object BatchLanguage : Language("GmmBatch") {
    private fun readResolve(): Any = BatchLanguage
    override fun getDisplayName(): String = "Batch"
    override fun isCaseSensitive(): Boolean = false
}

object BatchIcons {
    @JvmField
    val FILE: Icon = IconLoader.getIcon("/icons/batchFile.svg", BatchIcons::class.java)
}

object BatchFileType : LanguageFileType(BatchLanguage) {
    override fun getName(): String = "Batch/CMD"
    override fun getDescription(): String = "Windows Batch and CMD script"
    override fun getDefaultExtension(): String = "cmd"
    override fun getIcon(): Icon = BatchIcons.FILE
}

class BatchTokenType(debugName: String) : IElementType(debugName, BatchLanguage) {
    override fun toString(): String = "Batch:" + super.toString()
}

class BatchElementType(debugName: String) : IElementType(debugName, BatchLanguage)

object BatchTokens {
    @JvmField val NEWLINE = BatchTokenType("NEWLINE")
    @JvmField val LINE_CONTINUATION = BatchTokenType("LINE_CONTINUATION")
    @JvmField val COMMENT = BatchTokenType("COMMENT")
    @JvmField val COLON_COMMENT = BatchTokenType("COLON_COMMENT")
    @JvmField val LABEL = BatchTokenType("LABEL")
    @JvmField val LABEL_REF = BatchTokenType("LABEL_REF")
    @JvmField val AT = BatchTokenType("AT")
    @JvmField val LPAREN = BatchTokenType("LPAREN")
    @JvmField val RPAREN = BatchTokenType("RPAREN")
    @JvmField val AND = BatchTokenType("AND")
    @JvmField val AND_AND = BatchTokenType("AND_AND")
    @JvmField val OR_OR = BatchTokenType("OR_OR")
    @JvmField val PIPE = BatchTokenType("PIPE")
    @JvmField val REDIRECT = BatchTokenType("REDIRECT")

    @JvmField val IF = BatchTokenType("IF")
    @JvmField val ELSE = BatchTokenType("ELSE")
    @JvmField val FOR = BatchTokenType("FOR")
    @JvmField val DO = BatchTokenType("DO")
    @JvmField val IN = BatchTokenType("IN")
    @JvmField val NOT = BatchTokenType("NOT")
    @JvmField val CONDITION_KEYWORD = BatchTokenType("CONDITION_KEYWORD")
    @JvmField val COMPARE_OP = BatchTokenType("COMPARE_OP")
    @JvmField val GOTO = BatchTokenType("GOTO")
    @JvmField val CALL = BatchTokenType("CALL")
    @JvmField val SET = BatchTokenType("SET")
    @JvmField val ECHO = BatchTokenType("ECHO")
    @JvmField val BUILTIN_COMMAND = BatchTokenType("BUILTIN_COMMAND")
    @JvmField val COMMAND = BatchTokenType("COMMAND")

    @JvmField val WORD = BatchTokenType("WORD")
    @JvmField val OPTION = BatchTokenType("OPTION")
    @JvmField val STRING = BatchTokenType("STRING")
    @JvmField val NUMBER = BatchTokenType("NUMBER")
    @JvmField val ESCAPE = BatchTokenType("ESCAPE")
    @JvmField val ESCAPED_PERCENT = BatchTokenType("ESCAPED_PERCENT")

    @JvmField val VARIABLE = BatchTokenType("VARIABLE")
    @JvmField val DELAYED_VARIABLE = BatchTokenType("DELAYED_VARIABLE")
    @JvmField val ARGUMENT = BatchTokenType("ARGUMENT")
    @JvmField val FOR_VARIABLE = BatchTokenType("FOR_VARIABLE")
    @JvmField val FOR_VARIABLE_SINGLE = BatchTokenType("FOR_VARIABLE_SINGLE")
    @JvmField val VARIABLE_NAME = BatchTokenType("VARIABLE_NAME")
    @JvmField val ASSIGN = BatchTokenType("ASSIGN")
    @JvmField val ARITH_IDENT = BatchTokenType("ARITH_IDENT")
    @JvmField val ARITH_OP = BatchTokenType("ARITH_OP")
    @JvmField val ARITH_ASSIGN = BatchTokenType("ARITH_ASSIGN")
    @JvmField val QUOTE = BatchTokenType("QUOTE")

    @JvmField val COMMENTS = TokenSet.create(COMMENT, COLON_COMMENT)
    @JvmField val WHITESPACES = TokenSet.create(com.intellij.psi.TokenType.WHITE_SPACE, LINE_CONTINUATION)
    @JvmField val STRINGS = TokenSet.create(STRING)
    @JvmField val COMMAND_SEPARATORS = TokenSet.create(AND, AND_AND, OR_OR, PIPE)
    @JvmField val VARIABLES = TokenSet.create(VARIABLE, DELAYED_VARIABLE, ARGUMENT, FOR_VARIABLE, FOR_VARIABLE_SINGLE)
    @JvmField val KEYWORDS = TokenSet.create(IF, ELSE, FOR, DO, IN, NOT, CONDITION_KEYWORD, COMPARE_OP, GOTO, CALL, SET, ECHO)
}

object BatchElements {
    @JvmField val BLOCK = BatchElementType("BLOCK")
    @JvmField val IF_COMMAND = BatchElementType("IF_COMMAND")
    @JvmField val CONDITION = BatchElementType("CONDITION")
    @JvmField val ELSE_BRANCH = BatchElementType("ELSE_BRANCH")
    @JvmField val FOR_COMMAND = BatchElementType("FOR_COMMAND")
    @JvmField val FOR_LIST = BatchElementType("FOR_LIST")
    @JvmField val GOTO_COMMAND = BatchElementType("GOTO_COMMAND")
    @JvmField val CALL_COMMAND = BatchElementType("CALL_COMMAND")
    @JvmField val SET_COMMAND = BatchElementType("SET_COMMAND")
    @JvmField val ECHO_COMMAND = BatchElementType("ECHO_COMMAND")
    @JvmField val SIMPLE_COMMAND = BatchElementType("SIMPLE_COMMAND")
    @JvmField val COMMAND_NAME = BatchElementType("COMMAND_NAME")
    @JvmField val REDIRECTION = BatchElementType("REDIRECTION")
    @JvmField val LABEL_DEFINITION = BatchElementType("LABEL_DEFINITION")
    @JvmField val LABEL_REFERENCE = BatchElementType("LABEL_REFERENCE")
    @JvmField val VARIABLE_DEFINITION = BatchElementType("VARIABLE_DEFINITION")
    @JvmField val VARIABLE_USAGE = BatchElementType("VARIABLE_USAGE")

    @JvmField val COMMANDS = TokenSet.create(
        BLOCK, IF_COMMAND, FOR_COMMAND, GOTO_COMMAND, CALL_COMMAND, SET_COMMAND, ECHO_COMMAND, SIMPLE_COMMAND,
    )
}
