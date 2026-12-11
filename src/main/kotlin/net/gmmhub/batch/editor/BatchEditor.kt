package net.gmmhub.batch.editor

import com.intellij.lang.ASTNode
import com.intellij.lang.BracePair
import com.intellij.lang.Commenter
import com.intellij.lang.PairedBraceMatcher
import com.intellij.lang.ParserDefinition
import com.intellij.lang.cacheBuilder.DefaultWordsScanner
import com.intellij.lang.cacheBuilder.WordsScanner
import com.intellij.lang.folding.FoldingBuilderEx
import com.intellij.lang.folding.FoldingDescriptor
import com.intellij.lang.findUsages.FindUsagesProvider
import com.intellij.lang.refactoring.RefactoringSupportProvider
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors as D
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.HighlighterColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.editor.colors.TextAttributesKey.createTextAttributesKey
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.options.colors.AttributesDescriptor
import com.intellij.openapi.options.colors.ColorDescriptor
import com.intellij.openapi.options.colors.ColorSettingsPage
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.refactoring.rename.RenamePsiElementProcessor
import net.gmmhub.batch.lang.BatchElements
import net.gmmhub.batch.lang.BatchIcons
import net.gmmhub.batch.lang.BatchLanguage
import net.gmmhub.batch.lang.BatchLexer
import net.gmmhub.batch.lang.BatchParser
import net.gmmhub.batch.lang.BatchTokens as T
import net.gmmhub.batch.psi.BatchFile
import net.gmmhub.batch.psi.BatchLabelDefinition
import net.gmmhub.batch.psi.BatchPsiFactory
import net.gmmhub.batch.psi.BatchVariableDefinition

class BatchParserDefinition : ParserDefinition {
    override fun createLexer(project: Project?) = BatchLexer()
    override fun createParser(project: Project?) = BatchParser()
    override fun getFileNodeType(): IFileElementType = FILE
    override fun getWhitespaceTokens(): TokenSet = T.WHITESPACES
    override fun getCommentTokens(): TokenSet = T.COMMENTS
    override fun getStringLiteralElements(): TokenSet = T.STRINGS
    override fun createElement(node: ASTNode): PsiElement = BatchPsiFactory.create(node)
    override fun createFile(viewProvider: FileViewProvider): PsiFile = BatchFile(viewProvider)

    companion object {
        val FILE = IFileElementType(BatchLanguage)
    }
}

object BatchColors {
    val KEYWORD = createTextAttributesKey("BATCH_KEYWORD", D.KEYWORD)
    val BUILTIN = createTextAttributesKey("BATCH_BUILTIN_COMMAND", D.PREDEFINED_SYMBOL)
    val COMMAND = createTextAttributesKey("BATCH_COMMAND", D.FUNCTION_CALL)
    val LABEL = createTextAttributesKey("BATCH_LABEL", D.FUNCTION_DECLARATION)
    val LABEL_REF = createTextAttributesKey("BATCH_LABEL_REFERENCE", D.LABEL)
    val VARIABLE = createTextAttributesKey("BATCH_VARIABLE", D.INSTANCE_FIELD)
    val DELAYED_VARIABLE = createTextAttributesKey("BATCH_DELAYED_VARIABLE", D.STATIC_FIELD)
    val ARGUMENT = createTextAttributesKey("BATCH_ARGUMENT", D.PARAMETER)
    val FOR_VARIABLE = createTextAttributesKey("BATCH_FOR_VARIABLE", D.LOCAL_VARIABLE)
    val VARIABLE_NAME = createTextAttributesKey("BATCH_VARIABLE_NAME", D.GLOBAL_VARIABLE)
    val OPTION = createTextAttributesKey("BATCH_OPTION", D.METADATA)
    val STRING = createTextAttributesKey("BATCH_STRING", D.STRING)
    val NUMBER = createTextAttributesKey("BATCH_NUMBER", D.NUMBER)
    val COMMENT = createTextAttributesKey("BATCH_COMMENT", D.LINE_COMMENT)
    val ESCAPE = createTextAttributesKey("BATCH_ESCAPE", D.VALID_STRING_ESCAPE)
    val OPERATOR = createTextAttributesKey("BATCH_OPERATOR", D.OPERATION_SIGN)
    val REDIRECT = createTextAttributesKey("BATCH_REDIRECT", D.OPERATION_SIGN)
    val PARENTHESES = createTextAttributesKey("BATCH_PARENTHESES", D.PARENTHESES)
    val BAD = createTextAttributesKey("BATCH_BAD_CHARACTER", HighlighterColors.BAD_CHARACTER)
}

class BatchSyntaxHighlighter : SyntaxHighlighterBase() {
    override fun getHighlightingLexer() = BatchLexer()

    override fun getTokenHighlights(tokenType: IElementType?): Array<TextAttributesKey> = pack(MAP[tokenType])

    companion object {
        private val MAP: Map<IElementType, TextAttributesKey> = buildMap {
            T.KEYWORDS.types.forEach { put(it, BatchColors.KEYWORD) }
            put(T.BUILTIN_COMMAND, BatchColors.BUILTIN)
            put(T.COMMAND, BatchColors.COMMAND)
            put(T.LABEL, BatchColors.LABEL)
            put(T.LABEL_REF, BatchColors.LABEL_REF)
            put(T.VARIABLE, BatchColors.VARIABLE)
            put(T.DELAYED_VARIABLE, BatchColors.DELAYED_VARIABLE)
            put(T.ARGUMENT, BatchColors.ARGUMENT)
            put(T.FOR_VARIABLE, BatchColors.FOR_VARIABLE)
            put(T.FOR_VARIABLE_SINGLE, BatchColors.FOR_VARIABLE)
            put(T.VARIABLE_NAME, BatchColors.VARIABLE_NAME)
            put(T.ARITH_IDENT, BatchColors.VARIABLE_NAME)
            put(T.OPTION, BatchColors.OPTION)
            put(T.STRING, BatchColors.STRING)
            put(T.QUOTE, BatchColors.STRING)
            put(T.NUMBER, BatchColors.NUMBER)
            put(T.COMMENT, BatchColors.COMMENT)
            put(T.COLON_COMMENT, BatchColors.COMMENT)
            put(T.ESCAPE, BatchColors.ESCAPE)
            put(T.ESCAPED_PERCENT, BatchColors.ESCAPE)
            put(T.LINE_CONTINUATION, BatchColors.ESCAPE)
            for (op in listOf(T.AND, T.AND_AND, T.OR_OR, T.PIPE, T.AT, T.ASSIGN, T.ARITH_OP, T.ARITH_ASSIGN)) put(op, BatchColors.OPERATOR)
            put(T.REDIRECT, BatchColors.REDIRECT)
            put(T.LPAREN, BatchColors.PARENTHESES)
            put(T.RPAREN, BatchColors.PARENTHESES)
            put(TokenType.BAD_CHARACTER, BatchColors.BAD)
        }
    }
}

class BatchSyntaxHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?): SyntaxHighlighter = BatchSyntaxHighlighter()
}

class BatchColorSettingsPage : ColorSettingsPage {
    override fun getIcon() = BatchIcons.FILE
    override fun getHighlighter(): SyntaxHighlighter = BatchSyntaxHighlighter()
    override fun getDemoText(): String = """
        @echo off
        rem Build every project and stop at the first failure
        setlocal EnableDelayedExpansion
        set "ROOT=%~dp0"
        set /a COUNT=0
        for /f "delims=" %%p in ('dir /b /ad "%ROOT%src"') do (
            call :build "%%p" || goto :failed
            set /a COUNT+=1
            echo Built %%~nxp ^(!COUNT!^)
        )
        if %ERRORLEVEL% neq 0 echo Unexpected exit code >&2
        robocopy "%ROOT%out" "%ROOT%dist" /mir /r:2 >nul
        goto :eof

        :build
        pushd "%ROOT%src\%~1" && call gradlew.bat build
        popd
        exit /b %ERRORLEVEL%

        :failed
        echo Build failed 1>&2
        exit /b 1
    """.trimIndent()

    override fun getAdditionalHighlightingTagToDescriptorMap(): Map<String, TextAttributesKey>? = null
    override fun getAttributeDescriptors(): Array<AttributesDescriptor> = arrayOf(
        AttributesDescriptor("Keyword", BatchColors.KEYWORD),
        AttributesDescriptor("Internal command", BatchColors.BUILTIN),
        AttributesDescriptor("External command", BatchColors.COMMAND),
        AttributesDescriptor("Label", BatchColors.LABEL),
        AttributesDescriptor("Label reference", BatchColors.LABEL_REF),
        AttributesDescriptor("Variables//%VAR%", BatchColors.VARIABLE),
        AttributesDescriptor("Variables//!VAR! (delayed)", BatchColors.DELAYED_VARIABLE),
        AttributesDescriptor("Variables//Arguments (%1, %~dp0)", BatchColors.ARGUMENT),
        AttributesDescriptor("Variables//Loop variable (%%i)", BatchColors.FOR_VARIABLE),
        AttributesDescriptor("Variables//Name in set", BatchColors.VARIABLE_NAME),
        AttributesDescriptor("Option (/f, /a)", BatchColors.OPTION),
        AttributesDescriptor("String", BatchColors.STRING),
        AttributesDescriptor("Number", BatchColors.NUMBER),
        AttributesDescriptor("Comment", BatchColors.COMMENT),
        AttributesDescriptor("Escape (^)", BatchColors.ESCAPE),
        AttributesDescriptor("Operator", BatchColors.OPERATOR),
        AttributesDescriptor("Redirection", BatchColors.REDIRECT),
        AttributesDescriptor("Parentheses", BatchColors.PARENTHESES),
    )

    override fun getColorDescriptors(): Array<ColorDescriptor> = ColorDescriptor.EMPTY_ARRAY
    override fun getDisplayName() = "Batch/CMD"
}

class BatchCommenter : Commenter {
    override fun getLineCommentPrefix() = "rem "
    override fun getBlockCommentPrefix(): String? = null
    override fun getBlockCommentSuffix(): String? = null
    override fun getCommentedBlockCommentPrefix(): String? = null
    override fun getCommentedBlockCommentSuffix(): String? = null
}

class BatchBraceMatcher : PairedBraceMatcher {
    override fun getPairs() = arrayOf(BracePair(T.LPAREN, T.RPAREN, true))
    override fun isPairedBracesAllowedBeforeType(lbraceType: IElementType, contextType: IElementType?) = true
    override fun getCodeConstructStart(file: PsiFile?, openingBraceOffset: Int) = openingBraceOffset
}

class BatchFoldingBuilder : FoldingBuilderEx() {
    override fun buildFoldRegions(root: PsiElement, document: Document, quick: Boolean): Array<FoldingDescriptor> {
        val result = mutableListOf<FoldingDescriptor>()
        PsiTreeUtil.processElements(root) { element ->
            if (element.node.elementType == BatchElements.BLOCK) {
                val open = element.node.findChildByType(T.LPAREN)
                val close = element.node.findChildByType(T.RPAREN)
                if (open != null && close != null) {
                    val range = TextRange(open.startOffset, close.startOffset + 1)
                    if (document.getLineNumber(range.startOffset) != document.getLineNumber(range.endOffset)) {
                        result += FoldingDescriptor(element.node, range)
                    }
                }
            }
            if (element is BatchLabelDefinition) labelSection(element, document)?.let { result += FoldingDescriptor(element.node, it) }
            true
        }
        return result.toTypedArray()
    }

    /** From the end of a label line to the last non-blank line before the next label. */
    private fun labelSection(label: BatchLabelDefinition, document: Document): TextRange? {
        val file = label.containingFile as? BatchFile ?: return null
        val next = file.labels.firstOrNull { it.textOffset > label.textOffset }
        val start = document.getLineEndOffset(document.getLineNumber(label.textRange.startOffset))
        var endLine = document.getLineNumber(next?.textRange?.startOffset ?: document.textLength) - (if (next != null) 1 else 0)
        while (endLine > 0 && document.getText(TextRange(document.getLineStartOffset(endLine), document.getLineEndOffset(endLine))).isBlank()) endLine--
        val end = document.getLineEndOffset(endLine)
        return if (end > start && document.getLineNumber(end) > document.getLineNumber(start)) TextRange(start, end) else null
    }

    override fun getPlaceholderText(node: ASTNode): String = if (node.elementType == BatchElements.BLOCK) "(...)" else " ..."
    override fun isCollapsedByDefault(node: ASTNode) = false
}

class BatchFindUsagesProvider : FindUsagesProvider {
    override fun getWordsScanner(): WordsScanner = DefaultWordsScanner(
        BatchLexer(),
        TokenSet.create(T.LABEL, T.LABEL_REF, T.VARIABLE_NAME, T.ARITH_IDENT, T.VARIABLE, T.DELAYED_VARIABLE),
        T.COMMENTS,
        T.STRINGS,
    )

    override fun canFindUsagesFor(element: PsiElement) = element is BatchLabelDefinition || element is BatchVariableDefinition
    override fun getHelpId(element: PsiElement): String? = null
    override fun getType(element: PsiElement) = if (element is BatchLabelDefinition) "label" else "variable"
    override fun getDescriptiveName(element: PsiElement) = (element as? com.intellij.psi.PsiNamedElement)?.name ?: element.text
    override fun getNodeText(element: PsiElement, useFullName: Boolean) = getDescriptiveName(element)
}

class BatchRefactoringSupportProvider : RefactoringSupportProvider() {
    override fun isMemberInplaceRenameAvailable(element: PsiElement, context: PsiElement?) = false
    override fun isInplaceRenameAvailable(element: PsiElement, context: PsiElement?) = false
}

/** Renames every `set` of a variable together, because cmd.exe has one variable per name. */
class BatchVariableRenameProcessor : RenamePsiElementProcessor() {
    override fun canProcessElement(element: PsiElement) = element is BatchVariableDefinition

    override fun prepareRenaming(element: PsiElement, newName: String, allRenames: MutableMap<PsiElement, String>) {
        val definition = element as BatchVariableDefinition
        (definition.containingFile as? BatchFile)?.findDefinitions(definition.name)?.forEach { allRenames[it] = newName }
    }
}
