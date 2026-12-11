package net.gmmhub.batch.inspections

import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.util.elementType
import net.gmmhub.batch.lang.BatchCommands
import net.gmmhub.batch.lang.BatchElements as E
import net.gmmhub.batch.lang.BatchTokens as T
import net.gmmhub.batch.psi.BatchFile
import net.gmmhub.batch.psi.BatchLabelDefinition
import net.gmmhub.batch.psi.BatchLabelReference
import net.gmmhub.batch.psi.BatchVariableDefinition
import net.gmmhub.batch.psi.BatchVariableUsage
import net.gmmhub.batch.psi.commandWord

abstract class BatchInspection : LocalInspectionTool() {
    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor {
        val file = holder.file as? BatchFile ?: return PsiElementVisitor.EMPTY_VISITOR
        return object : PsiElementVisitor() {
            override fun visitElement(element: PsiElement) = check(element, file, holder)
        }
    }

    abstract fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder)
}

/** The top-level command that contains [element]: cmd.exe reads and expands it, with all its block lines, at once. */
internal fun topLevelCommand(element: PsiElement): PsiElement {
    var current = element
    while (current.parent != null && current.parent !is PsiFile) current = current.parent
    return current
}

/** Range of the whole lines cmd.exe reads together with [element] (a line joined with `&`, or a block). */
internal fun readUnit(element: PsiElement): TextRange {
    val top = topLevelCommand(element)
    var first: PsiElement = top
    var last: PsiElement = top
    var p = top.prevSibling
    while (p != null && p.elementType != T.NEWLINE) { first = p; p = p.prevSibling }
    var n = top.nextSibling
    while (n != null && n.elementType != T.NEWLINE) { last = n; n = n.nextSibling }
    return TextRange(first.textRange.startOffset, last.textRange.endOffset)
}

internal fun ancestorOfType(element: PsiElement, type: com.intellij.psi.tree.IElementType, stop: PsiElement? = null): PsiElement? {
    var p = element.parent
    while (p != null && p !is PsiFile && p != stop) {
        if (p.node.elementType == type) return p
        p = p.parent
    }
    return null
}

/** True when [a] and [b] are in the two different branches of one `if … else`. */
internal fun inDifferentBranches(a: PsiElement, b: PsiElement): Boolean {
    var p = a.parent
    while (p != null && p !is PsiFile) {
        if (p.node.elementType == E.IF_COMMAND && PsiTreeUtil.isAncestor(p, b, true)) {
            val elseBranch = p.node.findChildByType(E.ELSE_BRANCH)?.psi
            if (elseBranch != null && PsiTreeUtil.isAncestor(elseBranch, a, false) != PsiTreeUtil.isAncestor(elseBranch, b, false)) return true
        }
        p = p.parent
    }
    return false
}

internal fun isKnownVariable(file: BatchFile, name: String): Boolean {
    val lower = name.lowercase()
    return file.findDefinitions(name).isNotEmpty() || lower in BatchCommands.DYNAMIC_VARIABLES || lower in BatchCommands.WELL_KNOWN_ENVIRONMENT
}

class BatchUndefinedLabelInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element !is BatchLabelReference) return
        val name = element.labelName ?: return
        if (name.isEmpty() || element.isEof || file.findLabels(name).isNotEmpty()) return
        holder.registerProblem(
            element,
            "Label ':$name' does not exist: cmd.exe stops with \"The system cannot find the batch label specified\"",
            ProblemHighlightType.GENERIC_ERROR,
            CreateLabelFix(name),
        )
    }
}

class BatchUnusedLabelInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element !is BatchLabelDefinition || element.name.isEmpty()) return
        val references = PsiTreeUtil.findChildrenOfType(file, BatchLabelReference::class.java)
        if (references.any { it.labelName == null }) return
        val text = file.text.lowercase()
        if ("%~f0" in text || "%~0" in text || Regex("call\\s+\"?%0").containsMatchIn(text)) return
        if (references.none { it.labelName.equals(element.name, ignoreCase = true) } && file.findLabels(element.name).first() == element) {
            holder.registerProblem(element, "Label ':${element.name}' is never used by goto or call", ProblemHighlightType.LIKE_UNUSED_SYMBOL, RemoveLabelFix())
        }
    }
}

class BatchDuplicateLabelInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element !is BatchLabelDefinition || element.name.isEmpty()) return
        if (file.findLabels(element.name).first() != element) {
            holder.registerProblem(element, "Label ':${element.name}' is defined more than once: goto and call jump to the next one after the current line")
        }
    }
}

class BatchDelayedExpansionDisabledInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element !is BatchVariableUsage || !element.isDelayed) return
        if (file.enablesDelayedExpansion() || !isKnownVariable(file, element.variableName)) return
        // A script without setlocal shares its caller's environment, including delayed expansion.
        if (!Regex("(?i)(^|[\\s&(@])setlocal\\b").containsMatchIn(file.text)) return
        holder.registerProblem(
            element,
            "${element.text} is printed literally: delayed expansion is not enabled in this script",
            EnableDelayedExpansionFix(),
        )
    }
}

class BatchStaleExpansionInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element !is BatchVariableUsage || !element.isPercent) return
        val name = element.variableName
        if (name.isEmpty()) return
        val unit = readUnit(element)
        val offset = element.textRange.startOffset
        if (name.equals("errorlevel", ignoreCase = true)) {
            val candidates = file.children.filter { unit.contains(it.textRange) }
                .flatMap { listOf(it) + PsiTreeUtil.findChildrenOfType(it, PsiElement::class.java) }
            val earlier = candidates.lastOrNull { command ->
                command.node.elementType in COMMANDS_SETTING_ERRORLEVEL && command.textRange.endOffset <= offset &&
                    unit.contains(command.textRange) && !PsiTreeUtil.isAncestor(command, element, false) && !inDifferentBranches(command, element)
            }
            if (earlier != null) {
                holder.registerProblem(
                    element,
                    "%ERRORLEVEL% is expanded when the line or block is read, before '${earlier.text.lineSequence().first().take(40)}' runs",
                    UseDelayedExpansionFix(),
                )
            }
            return
        }
        val stale = file.findDefinitions(name).firstOrNull { definition ->
            val setCommand = definition.parent
            definition.textRange.startOffset < offset && unit.contains(definition.textRange) && !inDifferentBranches(definition, element) &&
                (!PsiTreeUtil.isAncestor(setCommand, element, true) || ancestorOfType(element, E.FOR_COMMAND) != null)
        } ?: return
        if (ancestorOfType(element, E.FOR_COMMAND) == null && isSelfAppend(element, name)) return
        holder.registerProblem(
            element,
            "%$name% is expanded when the line or block is read, before 'set ${stale.name}' in the same block runs: it keeps the old value",
            UseDelayedExpansionFix(),
        )
    }

    /** `set "X=%X%;more"`: appending to the value from before the block is the usual intent outside loops. */
    private fun isSelfAppend(usage: PsiElement, name: String): Boolean {
        val set = ancestorOfType(usage, E.SET_COMMAND) ?: return false
        return PsiTreeUtil.findChildOfType(set, BatchVariableDefinition::class.java)?.name.equals(name, ignoreCase = true)
    }

    companion object {
        private val COMMANDS_SETTING_ERRORLEVEL = setOf(E.SIMPLE_COMMAND, E.CALL_COMMAND)
    }
}

class BatchSinglePercentLoopVariableInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element.elementType != T.FOR_VARIABLE_SINGLE) return
        holder.registerProblem(
            element,
            "In a batch file a loop variable needs two percent signs: %${element.text}",
            ProblemHighlightType.GENERIC_ERROR,
            DoublePercentFix(element.text.drop(1)),
        )
    }

    private class DoublePercentFix(private val variable: String) : LocalQuickFix {
        override fun getFamilyName() = "Use %%$variable"
        override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
            val element = descriptor.psiElement ?: return
            val loop = ancestorOfType(element, E.FOR_COMMAND) ?: return
            val pattern = Regex("(?<!%)%(~[${BatchCommands.MODIFIERS}]*)?${Regex.escape(variable)}(?![%\\w])")
            val updated = pattern.replace(loop.text) { "%%" + it.value.drop(1) }
            val range = loop.textRange
            editDocument(element.containingFile) { it.replaceString(range.startOffset, range.endOffset, updated) }
        }
    }
}

class BatchSpacesAroundAssignmentInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element !is BatchVariableDefinition || element.firstChild.elementType != T.VARIABLE_NAME) return
        val name = element.text
        if (name == name.trimEnd()) return
        val trimmed = name.trimEnd()
        holder.registerProblem(
            element,
            "'set $name=' creates a variable named \"$name\" (with the space): %$trimmed% stays empty",
            RemoveSpacesFix(),
        )
    }

    private class RemoveSpacesFix : LocalQuickFix {
        override fun getFamilyName() = "Remove the spaces around '='"
        override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
            val definition = descriptor.psiElement as? BatchVariableDefinition ?: return
            val start = definition.textRange.startOffset
            editDocument(definition.containingFile) { document ->
                val text = document.charsSequence
                val assign = definition.textRange.endOffset
                if (assign >= text.length || text[assign] != '=') return@editDocument
                var valueStart = assign + 1
                while (valueStart < text.length && (text[valueStart] == ' ' || text[valueStart] == '\t')) valueStart++
                document.replaceString(start, valueStart, definition.text.trimEnd() + "=")
            }
        }
    }
}

class BatchColonCommentInBlockInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element.elementType != T.COLON_COMMENT || ancestorOfType(element, E.BLOCK) == null) return
        val document = element.document() ?: return
        val line = document.getLineNumber(element.textRange.startOffset)
        val next = if (line + 1 < document.lineCount) {
            document.getText(TextRange(document.getLineStartOffset(line + 1), document.getLineEndOffset(line + 1))).trim()
        } else {
            ""
        }
        val reason = when {
            "%~" in element.text -> "cmd.exe expands %~ in it and stops with an error"
            next.isEmpty() -> "it is followed by an empty line"
            next.startsWith(")") -> "it is the last line of the block (\") was unexpected\")"
            next.startsWith(":") -> "the next line is also a label or :: comment and is run as a command"
            else -> return
        }
        holder.registerProblem(element, TextRange(0, 2), ":: inside a parenthesised block breaks the block: $reason", ReplaceTextFix("Replace '::' with 'rem'", "rem"))
    }
}

class BatchMissingCallInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element.node.elementType != E.SIMPLE_COMMAND || element.parent?.node?.elementType == E.CALL_COMMAND) return
        val word = element.commandWord() ?: return
        val isBatch = word.endsWith(".bat") || word.endsWith(".cmd")
        if (!isBatch && word !in BatchCommands.BATCH_WRAPPERS) return
        if (!hasMeaningfulCodeAfter(element)) return
        val nameElement = element.node.findChildByType(E.COMMAND_NAME)?.psi ?: return
        val shown = if (isBatch) word else "$word ($word.cmd)"
        holder.registerProblem(
            nameElement,
            "'$shown' is a batch file: without 'call' this script stops after it and the following lines never run",
            AddCallFix(),
        )
    }

    private fun hasMeaningfulCodeAfter(element: PsiElement): Boolean {
        val unitEnd = readUnit(element).endOffset
        var sibling = topLevelCommand(element).nextSibling
        while (sibling != null) {
            if (sibling is BatchLabelDefinition) return false
            if (sibling.textRange.startOffset >= unitEnd && sibling.node.elementType in E.COMMANDS) {
                if (!ENDING.containsMatchIn(sibling.text.trimStart('@', ' ', '\t'))) return true
            }
            sibling = sibling.nextSibling
        }
        return false
    }

    companion object {
        /** Cleanup that does not matter when the script ends early: endlocal, exit, goto, pause. */
        private val ENDING = Regex("(?is)^(if\\s.*?\\s)?\\(?\\s*@?(endlocal|exit\\b|goto\\b|pause\\b|(cmd(\\.exe)?|%comspec%)\\s+/c\\s+exit\\b)")
    }

    private class AddCallFix : LocalQuickFix {
        override fun getFamilyName() = "Add 'call'"
        override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
            val element = descriptor.psiElement ?: return
            val offset = element.textRange.startOffset
            editDocument(element.containingFile) { it.insertString(offset, "call ") }
        }
    }
}

class BatchInputInjectionInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element !is BatchVariableUsage || !element.isPercent) return
        val name = element.variableName
        val promptedBy = file.findDefinitions(name).firstOrNull { definition ->
            definition.parent.node.getChildren(null).any { it.elementType == T.OPTION && it.text.equals("/p", ignoreCase = true) }
        } ?: return
        if (PsiTreeUtil.isAncestor(promptedBy.parent, element, false) || isQuoted(element)) return
        // set /p X=<file reads a file, not the user.
        if (file.findDefinitions(name).all { definition -> definition.parent.node.findChildByType(E.REDIRECTION)?.text?.startsWith("<") == true || !definition.parent.text.contains("/p", ignoreCase = true) }) return
        holder.registerProblem(
            element,
            "User input from 'set /p $name' is expanded with %$name% outside quotes: a value such as 'x & del /q *' runs as a command. " +
                "Expand it with !$name! inside quotes.",
            UseDelayedExpansionFix(),
        )
    }

    private fun isQuoted(element: PsiElement): Boolean {
        val document = element.document() ?: return false
        val offset = element.textRange.startOffset
        val lineStart = document.getLineStartOffset(document.getLineNumber(offset))
        return document.charsSequence.subSequence(lineStart, offset).count { it == '"' } % 2 == 1
    }
}

class BatchDeprecatedToolInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element.node.elementType != E.SIMPLE_COMMAND) return
        val name = element.node.findChildByType(E.COMMAND_NAME)?.psi ?: return
        when (element.commandWord()) {
            "wmic" -> holder.registerProblem(name, "WMIC is disabled by default on Windows 11 24H2 and removed in 25H2: use PowerShell Get-CimInstance")
            "cacls" -> holder.registerProblem(name, "cacls is deprecated: use icacls", ReplaceTextFix("Replace with icacls", "icacls"))
            "cscript", "wscript" -> if (element.text.contains(".vbs", ignoreCase = true)) {
                holder.registerProblem(name, "VBScript is deprecated and becomes an optional Windows feature: port the script to PowerShell", ProblemHighlightType.WEAK_WARNING)
            }
        }
    }
}

class BatchVariableTypoInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element !is BatchVariableUsage || !(element.isPercent || element.isDelayed)) return
        val name = element.variableName
        if (name.length < 4 || isKnownVariable(file, name)) return
        val defined = file.variableDefinitions.map { it.name }.filter { it.isNotBlank() && it == it.trim() }.distinctBy { it.lowercase() }
        val occurrences = Regex("[%!]" + Regex.escape(name) + "[%!:]", RegexOption.IGNORE_CASE).findAll(file.text).count()
        if (occurrences != 1) return
        val suggestion = defined.firstOrNull { candidate ->
            distance(candidate.lowercase(), name.lowercase()) == 1 && candidate.trim('_').lowercase() != name.trim('_').lowercase()
        } ?: return
        val range = element.nameRange
        holder.registerProblem(element, range, "'$name' is never set in this script; did you mean '$suggestion'?", ReplaceTextFix("Change to '$suggestion'", suggestion))
    }

    private fun distance(a: String, b: String): Int {
        val row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var previous = row[0]
            row[0] = i
            for (j in 1..b.length) {
                val current = row[j]
                row[j] = minOf(row[j] + 1, row[j - 1] + 1, previous + if (a[i - 1] == b[j - 1]) 0 else 1)
                previous = current
            }
        }
        return row[b.length]
    }
}

class BatchUnquotedComparisonInspection : BatchInspection() {
    override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
        if (element.node.elementType != E.CONDITION) return
        val op = element.node.findChildByType(T.COMPARE_OP) ?: return
        if (op.text != "==") return
        val first = element.node.getChildren(null).firstOrNull { it.elementType == E.VARIABLE_USAGE || it.elementType == T.ARGUMENT } ?: return
        if (first.startOffset > op.startOffset) return
        val previous = first.treePrev
        if (previous != null && previous.elementType != com.intellij.psi.TokenType.WHITE_SPACE && previous.elementType != T.OPTION && previous.elementType != T.NOT) return
        val name = first.text
        if (first.elementType == E.VARIABLE_USAGE && net.gmmhub.batch.psi.variableNameRange(name).substring(name).lowercase() in BatchCommands.DYNAMIC_VARIABLES) return
        holder.registerProblem(
            element,
            "Unquoted comparison: when $name is empty or has spaces, 'if' fails with a syntax error. Quote both sides.",
            ProblemHighlightType.GENERIC_ERROR_OR_WARNING,
            TextRange(first.startOffset - element.textRange.startOffset, op.startOffset + 2 - element.textRange.startOffset),
            QuoteComparisonFix(),
        )
    }

    private class QuoteComparisonFix : LocalQuickFix {
        override fun getFamilyName() = "Quote both sides of the comparison"
        override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
            val condition = descriptor.psiElement ?: return
            val op = condition.node.findChildByType(T.COMPARE_OP) ?: return
            val text = condition.text
            val opStart = op.startOffset - condition.textRange.startOffset
            val left = text.substring(0, opStart).trimEnd()
            val right = text.substring(opStart + 2).trim()
            val leftPrefix = left.substringBeforeLast(' ', "").let { if (it.isEmpty()) "" else "$it " }
            val leftOperand = left.substringAfterLast(' ')
            fun quote(value: String) = if (value.startsWith("\"")) value else "\"$value\""
            val updated = leftPrefix + quote(leftOperand) + "==" + quote(right)
            val range = condition.textRange
            editDocument(condition.containingFile) { it.replaceString(range.startOffset, range.endOffset, updated) }
        }
    }
}
