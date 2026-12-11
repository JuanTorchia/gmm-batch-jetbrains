package net.gmmhub.batch

import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import net.gmmhub.batch.lang.BatchLexer
import java.io.File

/** Real-world scripts from permissively licensed projects (test/corpus/sources.json). */
class BatchCorpusTest : BasePlatformTestCase() {
    private val corpus: List<File> by lazy {
        val dir = File(System.getProperty("batch.corpus.dir") ?: error("batch.corpus.dir is not set"))
        dir.walkTopDown().filter { it.isFile && (it.name.endsWith(".bat", true) || it.name.endsWith(".cmd", true)) }.sortedBy { it.path }.toList()
    }

    private fun relative(file: File) = file.relativeTo(File(System.getProperty("batch.corpus.dir"))).invariantSeparatorsPath

    private fun read(file: File) = String(file.readBytes(), Charsets.ISO_8859_1).replace("\r\n", "\n").replace('\r', '\n')

    fun testCorpusIsComplete() {
        assertTrue("Expected at least 200 corpus files, found ${corpus.size}", corpus.size >= 200)
    }

    fun testEveryScriptParsesWithoutErrors() {
        val failures = corpus.mapNotNull { file ->
            val psi = myFixture.configureByText("corpus.cmd", read(file))
            val errors = PsiTreeUtil.collectElementsOfType(psi, PsiErrorElement::class.java)
            if (errors.isEmpty()) null else {
                val first = errors.first()
                val line = psi.viewProvider.document!!.getLineNumber(first.textOffset) + 1
                "${relative(file)}:$line ${first.errorDescription}"
            }
        }
        assertTrue("Parse errors in the real-world corpus:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    fun testLexerRestartsGiveTheSameTokens() {
        for (file in corpus) {
            val text = read(file)
            val full = tokens(text, 0)
            val restarts = full.filter { it.third == 0 }.map { it.first }.filter { it > 0 }
            for (offset in restarts.take(20)) {
                val partial = tokens(text, offset)
                val expected = full.filter { it.first >= offset }
                assertEquals("Restart at $offset in ${relative(file)}", expected, partial)
            }
        }
    }

    private fun tokens(text: String, start: Int): List<Triple<Int, String, Int>> {
        val lexer = BatchLexer()
        lexer.start(text, start, text.length, 0)
        val result = mutableListOf<Triple<Int, String, Int>>()
        while (lexer.tokenType != null) {
            result += Triple(lexer.tokenStart, lexer.tokenType.toString(), lexer.state)
            lexer.advance()
        }
        return result
    }

    /** Every inspection finding on the corpus is reviewed: the list must match test/corpus/expected-findings.txt. */
    fun testInspectionFindingsMatchTheReviewedList() {
        // The corpus is read with LF line endings, so the line-ending check does not apply here.
        myFixture.enableInspections(*BatchInspectionsTest.ALL.filter { it !is net.gmmhub.batch.inspections.BatchLineEndingsInspection }.toTypedArray())
        val findings = corpus.flatMap { file ->
            myFixture.configureByText("corpus.cmd", read(file))
            val document = myFixture.editor.document
            myFixture.doHighlighting()
                .filter { it.severity >= HighlightSeverity.WEAK_WARNING && it.description != null && !it.description.startsWith("Blinter") }
                .map { info: HighlightInfo -> "${relative(file)}:${document.getLineNumber(info.startOffset) + 1}: ${info.description}" }
        }.sorted()
        val expectedFile = File(System.getProperty("batch.corpus.expected"))
        val actual = findings.joinToString("\n", postfix = "\n")
        if (System.getenv("BATCH_UPDATE_CORPUS_FINDINGS") == "1" || !expectedFile.exists()) expectedFile.writeText(actual)
        assertEquals(expectedFile.readText(), actual)
    }
}
