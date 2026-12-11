package net.gmmhub.batch.editor

import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionProvider
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.CompletionType
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.ide.structureView.StructureViewBuilder
import com.intellij.ide.structureView.StructureViewModel
import com.intellij.ide.structureView.StructureViewModelBase
import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.ide.structureView.TreeBasedStructureViewBuilder
import com.intellij.ide.util.treeView.smartTree.TreeElement
import com.intellij.lang.documentation.AbstractDocumentationProvider
import com.intellij.lang.PsiStructureViewFactory
import com.intellij.navigation.ItemPresentation
import com.intellij.openapi.editor.Editor
import com.intellij.patterns.PlatformPatterns
import com.intellij.pom.Navigatable
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.util.ProcessingContext
import net.gmmhub.batch.lang.BatchCommands
import net.gmmhub.batch.lang.BatchIcons
import net.gmmhub.batch.lang.BatchLanguage
import net.gmmhub.batch.lang.BatchTokens as T
import net.gmmhub.batch.psi.BatchFile
import net.gmmhub.batch.psi.BatchLabelDefinition
import net.gmmhub.batch.psi.BatchVariableUsage
import net.gmmhub.batch.psi.variableNameRange
import javax.swing.Icon

class BatchDocumentationProvider : AbstractDocumentationProvider() {
    override fun getCustomDocumentationElement(editor: Editor, file: PsiFile, contextElement: PsiElement?, targetOffset: Int): PsiElement? {
        val type = contextElement?.node?.elementType ?: return null
        return if (type in DOCUMENTED) contextElement else null
    }

    override fun generateDoc(element: PsiElement?, originalElement: PsiElement?): String? {
        val target = element ?: return null
        val type = target.node?.elementType ?: return null
        val text = target.text
        return when (type) {
            T.ARGUMENT, T.FOR_VARIABLE -> modifierDoc(text)
            T.VARIABLE, T.DELAYED_VARIABLE -> variableDoc(text)
            T.OPTION -> optionDoc(target)
            else -> BatchCommands.find(keywordCommand(type, text))?.let { render(it) }
        }
    }

    private fun keywordCommand(type: com.intellij.psi.tree.IElementType, text: String): String = when (type) {
        T.ELSE, T.NOT, T.CONDITION_KEYWORD, T.COMPARE_OP -> "if"
        T.DO, T.IN -> "for"
        else -> text
    }

    private fun optionDoc(option: PsiElement): String? {
        var command = option.parent
        while (command != null && command !is BatchFile && command.node.elementType !in net.gmmhub.batch.lang.BatchElements.COMMANDS) command = command.parent
        val keyword = command?.firstChild?.let { if (it.node.elementType == T.AT) it.nextSibling else it } ?: return null
        val name = keyword.node.findChildByType(T.COMMAND)?.text ?: keyword.node.findChildByType(T.BUILTIN_COMMAND)?.text ?: keyword.text
        val doc = BatchCommands.find(name) ?: return null
        return render(doc)
    }

    private fun variableDoc(text: String): String? {
        val name = variableNameRange(text).substring(text).lowercase()
        val dynamic = BatchCommands.DYNAMIC_VARIABLES[name] ?: return null
        return "<div class='definition'><pre>%${name.uppercase()}%</pre></div><div class='content'>$dynamic</div>"
    }

    private fun modifierDoc(text: String): String {
        val rows = BatchCommands.MODIFIER_DOCS.joinToString("") { (code, meaning) -> "<tr><td><code>$code</code></td><td>$meaning</td></tr>" }
        return "<div class='definition'><pre>$text</pre></div><div class='content'>" +
            "Argument and loop-variable modifiers combine, e.g. <code>%~dp0</code> or <code>%%~nxf</code>.<table>$rows</table></div>"
    }

    private fun render(doc: BatchCommands.Doc): String {
        val details = if (doc.details.isEmpty()) "" else "<table class='sections'>" +
            doc.details.joinToString("") { (title, body) -> "<tr><td valign='top' class='section'><p>$title</td><td valign='top'><p>$body</td></tr>" } + "</table>"
        return "<div class='definition'><pre>${doc.syntax}</pre></div><div class='content'>${doc.summary}</div>$details" +
            "<div class='content'><a href='${BatchCommands.url(doc)}'>Microsoft Learn: ${doc.name}</a></div>"
    }

    companion object {
        private val DOCUMENTED = setOf(
            T.BUILTIN_COMMAND, T.COMMAND, T.IF, T.ELSE, T.FOR, T.DO, T.IN, T.NOT, T.CONDITION_KEYWORD, T.COMPARE_OP, T.GOTO, T.CALL,
            T.SET, T.ECHO, T.ARGUMENT, T.FOR_VARIABLE, T.VARIABLE, T.DELAYED_VARIABLE, T.OPTION,
        )
    }
}

class BatchCompletionContributor : CompletionContributor() {
    init {
        extend(CompletionType.BASIC, PlatformPatterns.psiElement().withLanguage(BatchLanguage), object : CompletionProvider<CompletionParameters>() {
            override fun addCompletions(parameters: CompletionParameters, context: ProcessingContext, result: CompletionResultSet) {
                val file = parameters.originalFile as? BatchFile ?: return
                val text = parameters.editor.document.charsSequence
                val offset = parameters.offset
                var lineStart = offset
                while (lineStart > 0 && text[lineStart - 1] != '\n') lineStart--
                val before = text.subSequence(lineStart, offset).toString()
                val percent = Regex("[%!]([A-Za-z_][^%!\\s:]*)?$").find(before)
                when {
                    Regex("(?i)\\b(goto|call)\\s+:?[\\w.-]*$").containsMatchIn(before) -> {
                        val prefix = Regex("[\\w.-]*$").find(before)!!.value
                        val labels = result.withPrefixMatcher(prefix)
                        file.labels.map { it.name }.filter { it.isNotEmpty() }.distinct().forEach {
                            labels.addElement(LookupElementBuilder.create(it).withIcon(BatchIcons.FILE).withTypeText("label"))
                        }
                        labels.addElement(LookupElementBuilder.create("eof").withTypeText("end of script or subroutine"))
                        result.stopHere()
                    }
                    percent != null -> {
                        val delimiter = percent.value.first()
                        val vars = result.withPrefixMatcher(percent.groupValues[1])
                        val names = file.variableDefinitions.map { it.name.trim() }.filter { it.isNotEmpty() } +
                            BatchCommands.DYNAMIC_VARIABLES.keys.map { it.uppercase() } +
                            BatchCommands.WELL_KNOWN_ENVIRONMENT.map { it.uppercase() }
                        names.distinctBy { it.lowercase() }.forEach {
                            vars.addElement(LookupElementBuilder.create("$it$delimiter").withPresentableText(it).withLookupString(it).withTypeText("variable"))
                        }
                        result.stopHere()
                    }
                    Regex("(^|[&|(]|\\bdo|\\belse)\\s*@?[\\w-]*$", RegexOption.IGNORE_CASE).containsMatchIn(before) -> {
                        val prefix = Regex("[\\w-]*$").find(before)!!.value
                        val commands = result.withPrefixMatcher(prefix)
                        (BatchCommands.INTERNAL + BatchCommands.EXTERNAL).forEach { doc ->
                            commands.addElement(
                                LookupElementBuilder.create(doc.name).withTypeText(if (doc in BatchCommands.INTERNAL) "internal" else "command")
                                    .withTailText("  " + doc.syntax.substringBefore("<br/>").removePrefix(doc.name), true),
                            )
                        }
                        listOf("if", "for", "goto", "call", "set", "setlocal EnableDelayedExpansion", "exit /b").forEach {
                            commands.addElement(LookupElementBuilder.create(it).bold())
                        }
                    }
                }
            }
        })
    }
}

class BatchStructureViewFactory : PsiStructureViewFactory {
    override fun getStructureViewBuilder(psiFile: PsiFile): StructureViewBuilder? {
        val file = psiFile as? BatchFile ?: return null
        return object : TreeBasedStructureViewBuilder() {
            override fun createStructureViewModel(editor: Editor?): StructureViewModel =
                object : StructureViewModelBase(file, editor, FileElement(file)), StructureViewModel.ElementInfoProvider {
                    init { withSuitableClasses(BatchLabelDefinition::class.java) }
                    override fun isAlwaysShowsPlus(element: StructureViewTreeElement?) = false
                    override fun isAlwaysLeaf(element: StructureViewTreeElement?) = element?.value is BatchLabelDefinition
                }
        }
    }

    private class FileElement(private val file: BatchFile) : StructureViewTreeElement {
        override fun getValue(): Any = file
        override fun getPresentation(): ItemPresentation = file.presentation ?: object : ItemPresentation {
            override fun getPresentableText() = file.name
            override fun getIcon(unused: Boolean): Icon = BatchIcons.FILE
        }
        override fun getChildren(): Array<TreeElement> = file.labels.filter { it.name.isNotEmpty() }.map { LabelElement(it) }.toTypedArray()
        override fun navigate(requestFocus: Boolean) = file.navigate(requestFocus)
        override fun canNavigate() = file.canNavigate()
        override fun canNavigateToSource() = file.canNavigateToSource()
    }

    private class LabelElement(private val label: BatchLabelDefinition) : StructureViewTreeElement {
        override fun getValue(): Any = label
        override fun getPresentation(): ItemPresentation = label.presentation
        override fun getChildren(): Array<TreeElement> = TreeElement.EMPTY_ARRAY
        override fun navigate(requestFocus: Boolean) = (label as Navigatable).navigate(requestFocus)
        override fun canNavigate() = true
        override fun canNavigateToSource() = true
    }
}

/** Usages of percent or delayed variables inside a range, for inspections. */
fun PsiElement.variableUsages(): Collection<BatchVariableUsage> = PsiTreeUtil.findChildrenOfType(this, BatchVariableUsage::class.java)
