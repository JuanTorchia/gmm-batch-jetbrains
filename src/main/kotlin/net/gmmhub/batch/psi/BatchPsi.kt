package net.gmmhub.batch.psi

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.extapi.psi.PsiFileBase
import com.intellij.lang.ASTNode
import com.intellij.navigation.ItemPresentation
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementResolveResult
import com.intellij.psi.PsiNameIdentifierOwner
import com.intellij.psi.PsiPolyVariantReferenceBase
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiReferenceBase
import com.intellij.psi.ResolveResult
import com.intellij.psi.impl.source.tree.LeafPsiElement
import com.intellij.psi.search.LocalSearchScope
import com.intellij.psi.search.SearchScope
import com.intellij.psi.util.PsiTreeUtil
import net.gmmhub.batch.lang.BatchElements
import net.gmmhub.batch.lang.BatchFileType
import net.gmmhub.batch.lang.BatchIcons
import net.gmmhub.batch.lang.BatchLanguage
import net.gmmhub.batch.lang.BatchTokens
import javax.swing.Icon

class BatchFile(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, BatchLanguage) {
    override fun getFileType() = BatchFileType
    override fun toString(): String = "Batch file"

    val labels: List<BatchLabelDefinition> get() = PsiTreeUtil.findChildrenOfType(this, BatchLabelDefinition::class.java).toList()
    val variableDefinitions: List<BatchVariableDefinition> get() = PsiTreeUtil.findChildrenOfType(this, BatchVariableDefinition::class.java).toList()

    fun findLabels(name: String): List<BatchLabelDefinition> = labels.filter { it.name.equals(name, ignoreCase = true) }
    fun findDefinitions(name: String): List<BatchVariableDefinition> = variableDefinitions.filter { it.name.equals(name, ignoreCase = true) }

    /** True when the script turns on delayed expansion (setlocal EnableDelayedExpansion or cmd /v:on). */
    fun enablesDelayedExpansion(): Boolean {
        val text = text.lowercase()
        return "enabledelayedexpansion" in text || "/v:on" in text
    }
}

open class BatchPsiElement(node: ASTNode) : ASTWrapperPsiElement(node)

private fun LeafPsiElement.rename(text: String) = replaceWithText(text)

class BatchLabelDefinition(node: ASTNode) : BatchPsiElement(node), PsiNameIdentifierOwner {
    private val leaf get() = firstChild as LeafPsiElement

    override fun getName(): String = text.removePrefix(":").trim()
    override fun getNameIdentifier(): PsiElement = leaf
    override fun setName(name: String): PsiElement {
        leaf.rename(":" + name.removePrefix(":"))
        return this
    }

    override fun getUseScope(): SearchScope = LocalSearchScope(containingFile)
    override fun getPresentation(): ItemPresentation = object : ItemPresentation {
        override fun getPresentableText() = ":$name"
        override fun getLocationString() = containingFile?.name
        override fun getIcon(unused: Boolean): Icon = BatchIcons.FILE
    }
}

class BatchLabelReference(node: ASTNode) : BatchPsiElement(node) {
    /** Label name without the leading colon, or null when the label is computed at run time. */
    val labelName: String? get() = if (node.getChildren(null).all { it.elementType == BatchTokens.LABEL_REF }) text.removePrefix(":") else null
    val isEof: Boolean get() = labelName.equals("eof", ignoreCase = true)

    override fun getReference(): PsiReference? {
        val name = labelName ?: return null
        if (name.isEmpty() || isEof) return null
        val offset = if (text.startsWith(":")) 1 else 0
        return LabelReference(this, TextRange(offset, textLength))
    }

    private class LabelReference(element: BatchLabelReference, range: TextRange) : PsiPolyVariantReferenceBase<BatchLabelReference>(element, range) {
        override fun multiResolve(incompleteCode: Boolean): Array<ResolveResult> {
            val file = element.containingFile as? BatchFile ?: return ResolveResult.EMPTY_ARRAY
            return PsiElementResolveResult.createResults(file.findLabels(rangeInElement.substring(element.text)).take(1))
        }

        override fun handleElementRename(newElementName: String): PsiElement {
            val leaf = element.firstChild as LeafPsiElement
            val prefix = if (element.text.startsWith(":")) ":" else ""
            leaf.rename(prefix + newElementName.removePrefix(":"))
            return element
        }

        override fun getVariants(): Array<Any> = emptyArray()
    }
}

/** Name of a variable inside `%NAME%`, `%NAME:~0,4%`, `!NAME!` or a bare name, as a range of the token text. */
fun variableNameRange(text: String): TextRange {
    if (text.length >= 2 && (text[0] == '%' || text[0] == '!') && text.last() == text[0]) {
        val inner = text.substring(1, text.length - 1)
        val colon = inner.indexOf(':')
        return TextRange(1, 1 + if (colon >= 0) colon else inner.length)
    }
    return TextRange(0, text.length)
}

class BatchVariableDefinition(node: ASTNode) : BatchPsiElement(node), PsiNameIdentifierOwner {
    override fun getName(): String = text
    override fun getNameIdentifier(): PsiElement = firstChild
    override fun setName(name: String): PsiElement {
        (firstChild as LeafPsiElement).rename(name)
        return this
    }

    override fun getUseScope(): SearchScope = LocalSearchScope(containingFile)
    override fun getPresentation(): ItemPresentation = object : ItemPresentation {
        override fun getPresentableText() = name
        override fun getLocationString() = containingFile?.name
        override fun getIcon(unused: Boolean): Icon? = null
    }
}

class BatchVariableUsage(node: ASTNode) : BatchPsiElement(node) {
    val nameRange: TextRange get() = variableNameRange(text)
    val variableName: String get() = nameRange.substring(text)
    val isDelayed: Boolean get() = firstChild.node.elementType == BatchTokens.DELAYED_VARIABLE
    val isPercent: Boolean get() = firstChild.node.elementType == BatchTokens.VARIABLE

    override fun getReference(): PsiReference? {
        if (variableName.isEmpty()) return null
        return VariableReference(this)
    }

    private class VariableReference(element: BatchVariableUsage) : PsiPolyVariantReferenceBase<BatchVariableUsage>(element, element.nameRange) {
        override fun multiResolve(incompleteCode: Boolean): Array<ResolveResult> {
            val file = element.containingFile as? BatchFile ?: return ResolveResult.EMPTY_ARRAY
            return PsiElementResolveResult.createResults(file.findDefinitions(element.variableName))
        }

        override fun handleElementRename(newElementName: String): PsiElement {
            val leaf = element.firstChild as LeafPsiElement
            leaf.rename(rangeInElement.replace(leaf.text, newElementName))
            return element
        }

        override fun getVariants(): Array<Any> = emptyArray()
    }
}

/** The program a command starts; references another script when the name is a path to one. */
class BatchCommandName(node: ASTNode) : BatchPsiElement(node) {
    override fun getReference(): PsiReference? {
        if (resolveScript() == null) return null
        return object : PsiReferenceBase<BatchCommandName>(this, TextRange(0, textLength), true) {
            override fun resolve(): PsiElement? {
                val file = element.resolveScript() ?: return null
                return element.manager.findFile(file)
            }

            override fun handleElementRename(newElementName: String): PsiElement = element
        }
    }

    fun resolveScript(): VirtualFile? {
        val raw = text.replace("\"", "")
        val dir = containingFile?.originalFile?.virtualFile?.parent ?: return null
        val path = raw.replace(Regex("(?i)%~dp0\\\\?"), "").replace(Regex("(?i)%~dp0"), "").replace('\\', '/')
        if (path.isEmpty() || path.contains('%') || path.contains('!')) return null
        if (!path.contains('/') && !path.endsWith(".bat", true) && !path.endsWith(".cmd", true) && !raw.contains("%~dp0", true)) {
            return listOf("$path.cmd", "$path.bat").firstNotNullOfOrNull { dir.findFileByRelativePath(it) }
        }
        val candidates = listOf(path, "$path.cmd", "$path.bat")
        return candidates.firstNotNullOfOrNull { candidate ->
            if (candidate.length > 1 && candidate[1] == ':') null else dir.findFileByRelativePath(candidate)?.takeIf { !it.isDirectory }
        }
    }
}

object BatchPsiFactory {
    fun create(node: ASTNode): PsiElement = when (node.elementType) {
        BatchElements.LABEL_DEFINITION -> BatchLabelDefinition(node)
        BatchElements.LABEL_REFERENCE -> BatchLabelReference(node)
        BatchElements.VARIABLE_DEFINITION -> BatchVariableDefinition(node)
        BatchElements.VARIABLE_USAGE -> BatchVariableUsage(node)
        BatchElements.COMMAND_NAME -> BatchCommandName(node)
        else -> BatchPsiElement(node)
    }
}

/** Name of the command an element starts (lowercase, without quotes, path or `.exe`), or null. */
fun PsiElement.commandWord(): String? {
    val name = node.findChildByType(BatchElements.COMMAND_NAME)?.text ?: return null
    return name.replace("\"", "").substringAfterLast('\\').substringAfterLast('/').lowercase().removeSuffix(".exe")
}
