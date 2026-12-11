package net.gmmhub.batch

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.io.File

/** The scripts in examples/ are documented in the README; their findings must stay exactly as listed in examples/expected.txt. */
class BatchExamplesTest : BasePlatformTestCase() {
    fun testExamplesProduceTheDocumentedFindings() {
        val dir = File(System.getProperty("batch.examples.dir") ?: error("batch.examples.dir is not set"))
        // Test files are stored with LF line endings, so the line-ending check is covered by its own test.
        myFixture.enableInspections(*BatchInspectionsTest.ALL.filter { it !is net.gmmhub.batch.inspections.BatchLineEndingsInspection }.toTypedArray())
        val scripts = dir.walkTopDown().filter { it.isFile && it.extension in setOf("cmd", "bat") }.sortedBy { it.path }.toList()
        assertTrue(scripts.isNotEmpty())
        for (script in scripts) {
            myFixture.addFileToProject(script.relativeTo(dir).invariantSeparatorsPath, script.readText())
        }
        val findings = scripts.flatMap { script ->
            val path = script.relativeTo(dir).invariantSeparatorsPath
            val file = myFixture.findFileInTempDir(path)
            myFixture.configureFromExistingVirtualFile(file)
            assertTrue("Parse errors in $path", PsiTreeUtil.collectElementsOfType(myFixture.file, PsiErrorElement::class.java).isEmpty())
            val document = myFixture.editor.document
            myFixture.doHighlighting()
                .filter { it.severity >= HighlightSeverity.WEAK_WARNING && it.description != null && !it.description.startsWith("Blinter") }
                .map { "$path:${document.getLineNumber(it.startOffset) + 1}: ${it.description}" }
        }.sorted()
        val expectedFile = File(dir, "expected.txt")
        val actual = findings.joinToString("\n", postfix = "\n")
        if (System.getenv("BATCH_UPDATE_EXAMPLES") == "1" || !expectedFile.exists()) expectedFile.writeText(actual)
        assertEquals(expectedFile.readText(), actual)
    }
}
