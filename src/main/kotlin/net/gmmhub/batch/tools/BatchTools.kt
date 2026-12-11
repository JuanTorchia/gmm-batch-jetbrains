package net.gmmhub.batch.tools

import com.google.gson.JsonParser
import com.intellij.codeInsight.hint.HintManager
import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.codeInsight.template.TemplateActionContext
import com.intellij.codeInsight.template.TemplateContextType
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.ide.actions.CreateFileFromTemplateAction
import com.intellij.ide.actions.CreateFileFromTemplateDialog
import com.intellij.ide.fileTemplates.FileTemplate
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.ExternalAnnotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiDirectory
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import net.gmmhub.batch.lang.BatchIcons
import net.gmmhub.batch.lang.BatchTokens
import net.gmmhub.batch.psi.BatchFile
import net.gmmhub.batch.psi.BatchVariableDefinition
import java.io.File
import java.nio.file.Files

@State(name = "GmmBatchSettings", storages = [Storage("gmm-batch.xml")])
class BatchSettings : PersistentStateComponent<BatchSettings.State> {
    class State {
        var blinterEnabled: Boolean = true
        var blinterPath: String = ""
    }

    private var state = State()
    override fun getState(): State = state
    override fun loadState(state: State) { this.state = state }

    companion object {
        fun getInstance(): BatchSettings = ApplicationManager.getApplication().service()
    }
}

class BatchConfigurable : BoundConfigurable("Batch/CMD") {
    override fun createPanel(): DialogPanel {
        val state = BatchSettings.getInstance().state
        return panel {
            group("Blinter") {
                row {
                    checkBox("Show Blinter findings in the editor when Blinter is installed").bindSelected(state::blinterEnabled)
                }
                row("Blinter executable:") {
                    textField().align(AlignX.FILL).bindText(state::blinterPath)
                        .comment("Empty: find <code>blinter</code> on PATH. Blinter is a separate AGPL-3.0 tool (github.com/BatchLang/Blinter) and is not bundled.")
                }
            }
        }
    }
}

object Blinter {
    fun executable(): String? {
        val settings = BatchSettings.getInstance().state
        if (!settings.blinterEnabled) return null
        if (settings.blinterPath.isNotBlank()) return settings.blinterPath.takeIf { File(it).canExecute() }
        val names = listOf("blinter", "blinter.exe", "blinter.cmd")
        return System.getenv("PATH").orEmpty().split(File.pathSeparator)
            .flatMap { dir -> names.map { File(dir, it) } }
            .firstOrNull { it.isFile && it.canExecute() }?.absolutePath
    }

    data class Finding(val line: Int, val level: String, val rule: String, val message: String)

    fun parseSarif(json: String): List<Finding> {
        val root = JsonParser.parseString(json).asJsonObject
        return root.getAsJsonArray("runs").flatMap { run ->
            run.asJsonObject.getAsJsonArray("results")?.map { result ->
                val r = result.asJsonObject
                val region = r.getAsJsonArray("locations")?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("physicalLocation")?.getAsJsonObject("region")
                Finding(
                    line = region?.get("startLine")?.asInt ?: 1,
                    level = r.get("level")?.asString ?: "warning",
                    rule = r.get("ruleId")?.asString ?: "",
                    message = r.getAsJsonObject("message")?.get("text")?.asString ?: "",
                )
            } ?: emptyList()
        }
    }
}

class BlinterAnnotator : ExternalAnnotator<BlinterAnnotator.Input, List<Blinter.Finding>>() {
    class Input(val text: String, val executable: String)

    override fun collectInformation(file: PsiFile, editor: Editor, hasErrors: Boolean): Input? {
        if (file !is BatchFile) return null
        val executable = Blinter.executable() ?: return null
        return Input(file.text, executable)
    }

    override fun doAnnotate(input: Input): List<Blinter.Finding> {
        val temp = Files.createTempFile("gmm-batch-", ".cmd")
        try {
            Files.writeString(temp, StringUtil.convertLineSeparators(input.text, "\r\n"))
            val command = GeneralCommandLine(input.executable, temp.toString(), "--format", "sarif").withCharset(Charsets.UTF_8)
            val output = CapturingProcessHandler(command).runProcess(20_000)
            if (output.isTimeout || output.stdout.isBlank()) return emptyList()
            return runCatching { Blinter.parseSarif(output.stdout) }.getOrDefault(emptyList())
        } catch (_: Exception) {
            return emptyList()
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    override fun apply(file: PsiFile, findings: List<Blinter.Finding>, holder: AnnotationHolder) {
        val document = file.viewProvider.document ?: return
        for (finding in findings) {
            val line = finding.line - 1
            if (line !in 0 until document.lineCount) continue
            val start = document.getLineStartOffset(line)
            val end = document.getLineEndOffset(line)
            val text = document.getText(TextRange(start, end))
            val indent = text.length - text.trimStart().length
            if (end <= start + indent) continue
            val severity = when (finding.level) {
                "error" -> HighlightSeverity.ERROR
                "note", "none" -> HighlightSeverity.WEAK_WARNING
                else -> HighlightSeverity.WARNING
            }
            holder.newAnnotation(severity, "Blinter ${finding.rule}: ${finding.message}").range(TextRange(start + indent, end)).create()
        }
    }
}

/** Shows a line with the values cmd.exe would substitute, as far as they are known from the script itself. */
class BatchExpandLineIntention : IntentionAction {
    override fun getText() = "Show the line as cmd.exe expands it"
    override fun getFamilyName() = text
    override fun startInWriteAction() = false

    override fun isAvailable(project: Project, editor: Editor?, file: PsiFile?): Boolean {
        if (file !is BatchFile || editor == null) return false
        val line = lineRange(editor)
        return Regex("[%!^]").containsMatchIn(editor.document.getText(line))
    }

    override fun invoke(project: Project, editor: Editor?, file: PsiFile?) {
        if (file !is BatchFile || editor == null) return
        val range = lineRange(editor)
        val expanded = expand(file, range, editor.document.getText(range))
        val html = "<html><code>${StringUtil.escapeXmlEntities(expanded)}</code><br/><small>Values come from the last <code>set</code> before this line; " +
            "unknown values stay as written.</small></html>"
        HintManager.getInstance().showInformationHint(editor, html)
    }

    private fun lineRange(editor: Editor): TextRange {
        val document = editor.document
        val line = document.getLineNumber(editor.caretModel.offset)
        return TextRange(document.getLineStartOffset(line), document.getLineEndOffset(line))
    }

    companion object {
        fun expand(file: BatchFile, range: TextRange, text: String): String {
            val path = file.virtualFile?.path?.replace('/', '\\') ?: file.name
            val folder = path.substringBeforeLast('\\', "") + "\\"
            val values = HashMap<String, String>()
            PsiTreeUtil.findChildrenOfType(file, BatchVariableDefinition::class.java)
                .filter { it.textRange.endOffset <= range.startOffset }
                .forEach { definition -> valueOf(definition)?.let { values[definition.name.lowercase()] = it } }
            val result = StringBuilder()
            var i = 0
            val variable = Regex("%~([a-z]*)0|%0|%%|%([^%\\s:][^%:]*)(:[^%]*)?%|!([^!\\s:]+)(:[^!]*)?!|\\^(.)", RegexOption.IGNORE_CASE)
            for (match in variable.findAll(text)) {
                result.append(text, i, match.range.first)
                val value = match.value
                result.append(
                    when {
                        value.equals("%~dp0", true) -> folder
                        value == "%0" || value.equals("%~f0", true) -> path
                        value.equals("%~nx0", true) -> path.substringAfterLast('\\')
                        value.equals("%~n0", true) -> path.substringAfterLast('\\').substringBeforeLast('.')
                        value.startsWith("%~") -> value
                        value == "%%" -> "%"
                        value.startsWith("^") -> match.groupValues[6]
                        else -> {
                            val name = (match.groupValues[2].ifEmpty { match.groupValues[4] }).lowercase()
                            val modifier = match.groupValues[3].ifEmpty { match.groupValues[5] }
                            values[name]?.let { applyModifier(it, modifier) } ?: value
                        }
                    },
                )
                i = match.range.last + 1
            }
            result.append(text, i, text.length)
            return result.toString()
        }

        private fun valueOf(definition: BatchVariableDefinition): String? {
            val command = definition.parent ?: return null
            val assign = command.node.findChildByType(BatchTokens.ASSIGN) ?: return null
            if (command.node.getChildren(null).any { it.elementType == BatchTokens.OPTION }) return null
            val end = command.node.findChildByType(BatchTokens.QUOTE, assign)?.startOffset ?: command.textRange.endOffset
            return command.containingFile.text.substring(assign.startOffset + 1, end)
        }

        private fun applyModifier(value: String, modifier: String): String {
            if (modifier.isEmpty()) return value
            Regex(":~(-?\\d+)(?:,(-?\\d+))?").matchEntire(modifier)?.let { m ->
                val length = value.length
                var start = m.groupValues[1].toInt().let { if (it < 0) maxOf(0, length + it) else minOf(it, length) }
                val count = m.groupValues[2].takeIf { it.isNotEmpty() }?.toInt()
                val end = when {
                    count == null -> length
                    count < 0 -> maxOf(start, length + count)
                    else -> minOf(length, start + count)
                }
                if (start > end) start = end
                return value.substring(start, end)
            }
            Regex(":([^=]+)=(.*)").matchEntire(modifier)?.let { m ->
                return value.replace(m.groupValues[1], m.groupValues[2], ignoreCase = true)
            }
            return value
        }
    }
}

class BatchTemplateContextType : TemplateContextType("Batch/CMD") {
    override fun isInContext(templateActionContext: TemplateActionContext): Boolean = templateActionContext.file is BatchFile
}

class NewBatchScriptAction : CreateFileFromTemplateAction("Batch Script", "Creates a Windows batch or CMD script with CRLF line endings", BatchIcons.FILE) {
    override fun buildDialog(project: Project, directory: PsiDirectory, builder: CreateFileFromTemplateDialog.Builder) {
        builder.setTitle("New Batch Script")
            .addKind("CMD script (.cmd)", BatchIcons.FILE, "Batch Script.cmd")
            .addKind("Batch script (.bat)", BatchIcons.FILE, "Batch Script.bat")
    }

    override fun getActionName(directory: PsiDirectory?, newName: String, templateName: String?) = "Create Batch Script $newName"

    override fun createFileFromTemplate(name: String?, template: FileTemplate, dir: PsiDirectory): PsiFile? {
        val file = super.createFileFromTemplate(name, template, dir) ?: return null
        file.virtualFile?.let { net.gmmhub.batch.inspections.convertToCrlf(dir.project, it) }
        return file
    }
}
