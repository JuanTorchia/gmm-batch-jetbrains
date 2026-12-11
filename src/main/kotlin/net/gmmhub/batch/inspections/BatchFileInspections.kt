package net.gmmhub.batch.inspections

import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import net.gmmhub.batch.lang.BatchTokens
import net.gmmhub.batch.psi.BatchFile
import net.gmmhub.batch.psi.BatchLabelDefinition
import net.gmmhub.batch.psi.BatchLabelReference

class BatchLineEndingsInspection : LocalInspectionTool() {
    override fun checkFile(file: PsiFile, manager: InspectionManager, isOnTheFly: Boolean): Array<ProblemDescriptor>? {
        if (file !is BatchFile) return null
        val separator = file.virtualFile?.detectedLineSeparator ?: return null
        if (separator != "\n") return null
        if (PsiTreeUtil.findChildOfType(file, BatchLabelReference::class.java) == null) return null
        val anchor = PsiTreeUtil.findChildOfType(file, BatchLabelDefinition::class.java) ?: return null
        return arrayOf(
            manager.createProblemDescriptor(
                anchor,
                "This script uses LF line endings: cmd.exe can miss labels in it, so goto and call may jump to the wrong place. Save it with CRLF.",
                ConvertToCrlfFix(),
                ProblemHighlightType.GENERIC_ERROR_OR_WARNING,
                isOnTheFly,
            ),
        )
    }

    private class ConvertToCrlfFix : LocalQuickFix {
        override fun getFamilyName() = "Convert line endings to CRLF"
        override fun startInWriteAction() = false
        override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
            val file = descriptor.psiElement?.containingFile?.virtualFile ?: return
            convertToCrlf(project, file)
        }
    }
}

class BatchEncodingInspection : LocalInspectionTool() {
    override fun checkFile(file: PsiFile, manager: InspectionManager, isOnTheFly: Boolean): Array<ProblemDescriptor>? {
        if (file !is BatchFile) return null
        val virtualFile = file.virtualFile ?: return null
        val problems = mutableListOf<ProblemDescriptor>()
        if (virtualFile.bom != null) {
            val first = PsiTreeUtil.firstChild(file)
            problems += manager.createProblemDescriptor(
                first,
                "UTF-8 byte order mark: cmd.exe reads the first line with three extra characters and fails to run it",
                RemoveBomFix(),
                ProblemHighlightType.GENERIC_ERROR,
                isOnTheFly,
            )
        }
        val text = file.text
        val usesUtf8 = virtualFile.charset == Charsets.UTF_8
        if (usesUtf8 && !Regex("(?i)chcp\\s+65001").containsMatchIn(text)) {
            val leaf = generateSequence(PsiTreeUtil.firstChild(file)) { PsiTreeUtil.nextLeaf(it) }.firstOrNull { leaf ->
                leaf.node.elementType !in BatchTokens.COMMENTS && leaf.text.any { it.code > 127 }
            }
            if (leaf != null) {
                val index = leaf.text.indexOfFirst { it.code > 127 }
                problems += manager.createProblemDescriptor(
                    leaf,
                    TextRange(index, index + 1),
                    "Non-ASCII text in a UTF-8 script: cmd.exe reads scripts in the console code page (often 437 or 850), " +
                        "so '${leaf.text.trim().take(30)}' is misread. Add 'chcp 65001 >nul' at the top or save the file in the console code page.",
                    ProblemHighlightType.GENERIC_ERROR_OR_WARNING,
                    isOnTheFly,
                    InsertSetupLineFix("chcp 65001 >nul"),
                )
            }
        }
        return problems.toTypedArray()
    }
}
