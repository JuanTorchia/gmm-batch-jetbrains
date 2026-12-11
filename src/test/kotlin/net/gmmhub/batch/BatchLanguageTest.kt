package net.gmmhub.batch

import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import net.gmmhub.batch.lang.BatchLexer
import net.gmmhub.batch.psi.BatchFile
import net.gmmhub.batch.psi.BatchLabelDefinition
import net.gmmhub.batch.psi.BatchVariableDefinition
import net.gmmhub.batch.tools.BatchExpandLineIntention

class BatchLanguageTest : BasePlatformTestCase() {
    private fun tokens(text: String): List<Pair<String, String>> {
        val lexer = BatchLexer()
        lexer.start(text)
        val result = mutableListOf<Pair<String, String>>()
        while (lexer.tokenType != null) {
            if (lexer.tokenType.toString() != "WHITE_SPACE") result += lexer.tokenType.toString().removePrefix("Batch:") to text.substring(lexer.tokenStart, lexer.tokenEnd)
            lexer.advance()
        }
        return result
    }

    private fun parse(text: String): BatchFile {
        val file = myFixture.configureByText("test.cmd", text) as BatchFile
        val errors = PsiTreeUtil.collectElementsOfType(file, PsiErrorElement::class.java)
        assertTrue("Unexpected parse errors: ${errors.map { it.errorDescription }}", errors.isEmpty())
        return file
    }

    fun testKeywordsOnlyAtCommandStart() {
        val t = tokens("echo if for set\n")
        assertEquals(listOf("ECHO" to "echo", "WORD" to "if", "WORD" to "for", "WORD" to "set", "NEWLINE" to "\n"), t)
    }

    fun testVariablesAndArguments() {
        val t = tokens("echo %PATH:~0,4% !X! %~dp0 %1 %* %%~nxf 100%%\n").filter { it.first != "WORD" && it.first != "NEWLINE" && it.first != "ECHO" }
        assertEquals(
            listOf("VARIABLE" to "%PATH:~0,4%", "DELAYED_VARIABLE" to "!X!", "ARGUMENT" to "%~dp0", "ARGUMENT" to "%1", "ARGUMENT" to "%*", "FOR_VARIABLE" to "%%~nxf", "ESCAPED_PERCENT" to "%%"),
            t,
        )
    }

    fun testCloseParenOnlyClosesOpenBlock() {
        assertTrue(tokens("echo (hi)\n").none { it.first == "RPAREN" })
        assertTrue(tokens("if 1==1 (\necho hi\n)\n").any { it.first == "RPAREN" })
        assertTrue(tokens("if 1==1 (echo \"a)\" ^) b)\n").count { it.first == "RPAREN" } == 1)
    }

    fun testLoneColonDoesNotBreakTheFile() {
        val t = tokens(":\necho ok\n")
        assertTrue(t.contains("ECHO" to "echo"))
    }

    fun testCommentsAndLabels() {
        val t = tokens("rem a ) b\n:: note\n:main extra\n")
        assertEquals(listOf("COMMENT" to "rem a ) b", "NEWLINE" to "\n", "COLON_COMMENT" to ":: note", "NEWLINE" to "\n", "LABEL" to ":main", "COMMENT" to "extra", "NEWLINE" to "\n"), t)
    }

    fun testSetForms() {
        assertEquals("VARIABLE_NAME" to "NAME ", tokens("set NAME = v\n")[1])
        assertEquals(listOf("SET", "QUOTE", "VARIABLE_NAME", "ASSIGN", "STRING", "QUOTE"), tokens("set \"A=b c\"\n").map { it.first }.dropLast(1))
        assertEquals(listOf("SET", "OPTION", "ARITH_IDENT", "ARITH_ASSIGN", "NUMBER", "ARITH_OP", "ARITH_IDENT"), tokens("set /a x+=1%%y\n").map { it.first }.dropLast(1))
    }

    fun testParsesTypicalScript() {
        val file = parse(
            """
            @echo off
            setlocal EnableExtensions EnableDelayedExpansion
            if not exist "%~dp0out" mkdir "%~dp0out"
            if /i "%~1"=="clean" (rd /s /q out) else if "%~1"=="" (echo default) else (
                echo other
            )
            for /f "tokens=1,2 delims==" %%a in ('set') do echo %%a=%%b
            for /l %%i in (1,1,3) do (
                set /a N=%%i*2
                echo !N!
            )
            for %%x in (
                a
                b
            ) do echo %%x
            call :sub arg || goto :eof
            dir /b *.txt 2>nul | findstr /i "x" >> out.log
            echo. & echo(
            goto :eof
            :sub
            exit /b 0
            """.trimIndent() + "\n",
        )
        assertEquals(listOf("sub"), file.labels.map { it.name })
        assertEquals(listOf("N"), file.variableDefinitions.map { it.name })
    }

    fun testMissingCloseParenIsAnError() {
        val file = myFixture.configureByText("test.cmd", "if 1==1 (\necho a\n") as BatchFile
        assertTrue(PsiTreeUtil.collectElementsOfType(file, PsiErrorElement::class.java).isNotEmpty())
    }

    fun testGoToLabelAndRename() {
        myFixture.configureByText("test.cmd", "goto <caret>done\n:done\necho ok\n")
        val target = myFixture.elementAtCaret
        assertTrue(target is BatchLabelDefinition)
        myFixture.renameElementAtCaret("finish")
        assertEquals("goto finish\n:finish\necho ok\n", myFixture.editor.document.text)
    }

    fun testRenameVariableRenamesEverySetAndUsage() {
        myFixture.configureByText("test.cmd", "set <caret>Out=a\nset OUT=b\necho %out% !OUT:~1!\nif defined OUT echo x\nset /a OUT+=1\n")
        val target = myFixture.elementAtCaret
        assertTrue(target is BatchVariableDefinition)
        myFixture.renameElementAtCaret("DEST")
        assertEquals("set DEST=a\nset DEST=b\necho %DEST% !DEST:~1!\nif defined DEST echo x\nset /a DEST+=1\n", myFixture.editor.document.text)
    }

    fun testFindUsagesOfLabel() {
        myFixture.configureByText("test.cmd", "call :work\ngoto work\n:<caret>work\nexit /b\n")
        assertEquals(2, myFixture.findUsages(myFixture.elementAtCaret).size)
    }

    fun testCallNavigatesToScript() {
        myFixture.addFileToProject("tools/build.cmd", "@echo off\n")
        val file = myFixture.addFileToProject("main.cmd", "call \"%~dp0tools\\bui<caret>ld.cmd\" release\n")
        myFixture.configureFromExistingVirtualFile(file.virtualFile)
        val reference = myFixture.file.findReferenceAt(myFixture.caretOffset)
        assertNotNull(reference)
        assertEquals("build.cmd", (reference!!.resolve() as com.intellij.psi.PsiFile).name)
    }

    fun testCommenterUsesRem() {
        myFixture.configureByText("test.cmd", "echo <caret>a\n")
        myFixture.performEditorAction("CommentByLineComment")
        assertEquals("rem echo a\n", myFixture.editor.document.text)
    }

    fun testCompletionOfLabels() {
        myFixture.configureByText("test.cmd", "goto cl<caret>\n:cleanup\n:close\n")
        val items = myFixture.completeBasic()?.map { it.lookupString } ?: emptyList()
        assertTrue(items.containsAll(listOf("cleanup", "close")))
    }

    fun testQuickDocumentationForFor() {
        myFixture.configureByText("test.cmd", "f<caret>or %%a in (*) do echo %%a\n")
        val element = myFixture.file.findElementAt(myFixture.caretOffset)!!
        val doc = net.gmmhub.batch.editor.BatchDocumentationProvider().generateDoc(element, element)
        assertTrue(doc!!.contains("tokens="))
    }

    fun testExpandedLine() {
        val file = myFixture.configureByText("test.cmd", "set \"OUT=build\"\nset NAME=app\necho %OUT%\\%NAME:~0,2%.zip ^& done\n") as BatchFile
        val document = myFixture.editor.document
        val range = com.intellij.openapi.util.TextRange(document.getLineStartOffset(2), document.getLineEndOffset(2))
        assertEquals("echo build\\ap.zip & done", BatchExpandLineIntention.expand(file, range, document.getText(range)))
    }

    fun testStructureViewListsLabels() {
        val file = parse(":one\n:two\n")
        assertEquals(listOf("one", "two"), file.labels.map { it.name })
    }

    fun testBlinterSarifIsParsed() {
        val sarif = """
            {"version":"2.1.0","runs":[{"tool":{"driver":{"name":"Blinter"}},"results":[
              {"ruleId":"SEC001","level":"error","message":{"text":"Potential command injection"},
               "locations":[{"physicalLocation":{"artifactLocation":{"uri":"file:///x.cmd"},"region":{"startLine":4,"startColumn":1}}}]},
              {"ruleId":"S004","level":"note","message":{"text":"Line has trailing spaces or tabs"},
               "locations":[{"physicalLocation":{"region":{"startLine":3}}}]}]}]}
        """.trimIndent()
        assertEquals(
            listOf(
                net.gmmhub.batch.tools.Blinter.Finding(4, "error", "SEC001", "Potential command injection"),
                net.gmmhub.batch.tools.Blinter.Finding(3, "note", "S004", "Line has trailing spaces or tabs"),
            ),
            net.gmmhub.batch.tools.Blinter.parseSarif(sarif),
        )
    }
}
