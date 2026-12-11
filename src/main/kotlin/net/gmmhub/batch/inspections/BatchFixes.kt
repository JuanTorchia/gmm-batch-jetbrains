package net.gmmhub.batch.inspections

import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import net.gmmhub.batch.lang.BatchElements
import net.gmmhub.batch.psi.BatchFile
import net.gmmhub.batch.psi.BatchLabelDefinition
import net.gmmhub.batch.psi.BatchVariableUsage
import net.gmmhub.batch.psi.commandWord

internal fun PsiElement.document(): Document? = PsiDocumentManager.getInstance(project).getDocument(containingFile)

internal fun editDocument(file: PsiFile, edit: (Document) -> Unit) {
    val manager = PsiDocumentManager.getInstance(file.project)
    val document = manager.getDocument(file) ?: return
    manager.doPostponedOperationsAndUnblockDocument(document)
    edit(document)
    manager.commitDocument(document)
}

/** Offset of the line after a leading `@echo off` (and `chcp`/`setlocal` lines when [afterSetup]), or 0. */
internal fun setupInsertOffset(document: Document, afterSetup: Boolean = false): Int {
    var line = 0
    while (line < document.lineCount) {
        val text = document.getText(TextRange(document.getLineStartOffset(line), document.getLineEndOffset(line))).trim().lowercase()
        val isSetup = text.startsWith("@echo off") || text.startsWith("echo off") || text.startsWith("@rem") || text.startsWith("rem ") ||
            text.startsWith("::") || text.isEmpty() || (afterSetup && (text.startsWith("chcp") || text.startsWith("setlocal")))
        if (!isSetup) break
        if (text.isEmpty() && line > 0) break
        line++
    }
    if (line == 0) return 0
    return if (line >= document.lineCount) document.textLength else document.getLineStartOffset(line)
}

internal fun insertLine(document: Document, offset: Int, line: String) {
    val needsNewlineBefore = offset > 0 && document.charsSequence[offset - 1] != '\n'
    document.insertString(offset, (if (needsNewlineBefore) "\n" else "") + line + "\n")
}

internal fun enableDelayedExpansion(file: BatchFile, document: Document) {
    if (file.enablesDelayedExpansion()) return
    val setlocal = PsiTreeUtil.findChildrenOfType(file, PsiElement::class.java)
        .firstOrNull { it.node.elementType == BatchElements.SIMPLE_COMMAND && it.commandWord() == "setlocal" }
    if (setlocal != null) {
        document.insertString(setlocal.textRange.endOffset, " EnableDelayedExpansion")
    } else {
        insertLine(document, setupInsertOffset(document), "setlocal EnableDelayedExpansion")
    }
}

class EnableDelayedExpansionFix : LocalQuickFix {
    override fun getFamilyName() = "Add 'setlocal EnableDelayedExpansion'"
    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val file = descriptor.psiElement?.containingFile as? BatchFile ?: return
        editDocument(file) { enableDelayedExpansion(file, it) }
    }
}

class UseDelayedExpansionFix : LocalQuickFix {
    override fun getFamilyName() = "Use delayed expansion (!VAR!)"
    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val usage = descriptor.psiElement as? BatchVariableUsage ?: return
        val file = usage.containingFile as? BatchFile ?: return
        val range = usage.textRange
        val inner = usage.text.substring(1, usage.textLength - 1)
        editDocument(file) { document ->
            document.replaceString(range.startOffset, range.endOffset, "!$inner!")
            enableDelayedExpansion(file, document)
        }
    }
}

class ReplaceTextFix(private val name: String, private val replacement: String) : LocalQuickFix {
    override fun getFamilyName() = name
    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val element = descriptor.psiElement ?: return
        val range = descriptor.textRangeInElement.shiftRight(element.textRange.startOffset)
        editDocument(element.containingFile) { it.replaceString(range.startOffset, range.endOffset, replacement) }
    }
}

class InsertSetupLineFix(private val line: String) : LocalQuickFix {
    override fun getFamilyName() = "Add '$line'"
    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val file = descriptor.psiElement?.containingFile ?: return
        editDocument(file) { insertLine(it, setupInsertOffset(it, afterSetup = false), line) }
    }
}

class CreateLabelFix(private val label: String) : LocalQuickFix {
    override fun getFamilyName() = "Create label ':$label'"
    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val file = descriptor.psiElement?.containingFile ?: return
        editDocument(file) { document ->
            val text = document.charsSequence
            val prefix = if (text.isEmpty() || text.endsWith("\n")) "\n" else "\n\n"
            document.insertString(document.textLength, "$prefix:$label\ngoto :eof\n")
        }
    }
}

class RemoveLabelFix : LocalQuickFix {
    override fun getFamilyName() = "Remove unused label"
    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val label = descriptor.psiElement as? BatchLabelDefinition ?: return
        editDocument(label.containingFile) { document ->
            val line = document.getLineNumber(label.textRange.startOffset)
            val end = if (line + 1 < document.lineCount) document.getLineStartOffset(line + 1) else document.getLineEndOffset(line)
            document.deleteString(document.getLineStartOffset(line), end)
        }
    }
}

class RemoveBomFix : LocalQuickFix {
    override fun getFamilyName() = "Remove the UTF-8 byte order mark"
    override fun startInWriteAction() = true
    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val file = descriptor.psiElement?.containingFile?.virtualFile ?: return
        val document = FileDocumentManager.getInstance().getDocument(file) ?: return
        FileDocumentManager.getInstance().saveDocument(document)
        val bytes = file.contentsToByteArray()
        file.bom = null
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        if (bytes.size >= 3 && bytes.copyOfRange(0, 3).contentEquals(bom)) file.setBinaryContent(bytes.copyOfRange(3, bytes.size))
    }
}

/** Rewrites a file with CRLF line endings, which cmd.exe needs to find labels reliably. */
fun convertToCrlf(project: Project, file: com.intellij.openapi.vfs.VirtualFile) {
    com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project, "Convert Line Endings to CRLF", null, {
        val documents = FileDocumentManager.getInstance()
        documents.getDocument(file)?.let { documents.saveDocument(it) }
        val text = com.intellij.openapi.vfs.VfsUtilCore.loadText(file)
        val bom = file.bom ?: ByteArray(0)
        file.detectedLineSeparator = "\r\n"
        file.setBinaryContent(bom + com.intellij.openapi.util.text.StringUtil.convertLineSeparators(text, "\r\n").toByteArray(file.charset))
    })
}
