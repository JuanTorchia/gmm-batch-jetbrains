package net.gmmhub.batch

import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import net.gmmhub.batch.inspections.*

class BatchInspectionsTest : BasePlatformTestCase() {
    companion object {
        val ALL: Array<LocalInspectionTool> get() = arrayOf(
            BatchUndefinedLabelInspection(), BatchUnusedLabelInspection(), BatchDuplicateLabelInspection(),
            BatchDelayedExpansionDisabledInspection(), BatchStaleExpansionInspection(), BatchSinglePercentLoopVariableInspection(),
            BatchSpacesAroundAssignmentInspection(), BatchColonCommentInBlockInspection(), BatchMissingCallInspection(),
            BatchInputInjectionInspection(), BatchDeprecatedToolInspection(), BatchVariableTypoInspection(),
            BatchUnquotedComparisonInspection(), BatchLineEndingsInspection(), BatchEncodingInspection(),
        )
    }

    override fun setUp() {
        super.setUp()
        myFixture.enableInspections(*ALL.filter { it !is BatchLineEndingsInspection }.toTypedArray())
    }

    private fun problems(text: String): List<String> {
        myFixture.configureByText("test.cmd", text.trimIndent())
        return myFixture.doHighlighting().filter { it.severity >= HighlightSeverity.WEAK_WARNING && it.description != null }.map { it.description }
    }

    private fun assertProblem(text: String, fragment: String) {
        val found = problems(text)
        assertTrue("Expected a problem containing '$fragment', got $found", found.any { fragment in it })
    }

    private fun assertClean(text: String) {
        val found = problems(text)
        assertTrue("Expected no problems, got $found", found.isEmpty())
    }

    private fun applyFix(text: String, fixName: String): String {
        myFixture.configureByText("test.cmd", text)
        myFixture.doHighlighting()
        val action = myFixture.getAllQuickFixes().firstOrNull { it.text.startsWith(fixName) } ?: error("No fix '$fixName' in ${myFixture.getAllQuickFixes().map { it.text }}")
        myFixture.launchAction(action)
        return myFixture.editor.document.text
    }

    fun testCleanScriptHasNoProblems() = assertClean(
        """
        @echo off
        setlocal EnableDelayedExpansion
        set "ROOT=%~dp0"
        set /a COUNT=0
        for /f "delims=" %%p in ('dir /b "%ROOT%"') do (
            set /a COUNT+=1
            echo !COUNT! %%~nxp
        )
        if "%~1"=="" goto :usage
        call :work "%~1" || exit /b 1
        if %ERRORLEVEL% neq 0 exit /b %ERRORLEVEL%
        goto :eof

        :work
        echo Working on %~1
        exit /b 0

        :usage
        echo Usage: %~nx0 name
        exit /b 2
        """,
    )

    fun testUndefinedLabel() = assertProblem("goto :missing\n", "does not exist")
    fun testEofIsNotALabel() = assertClean("goto :eof\n")
    fun testCreateLabelFix() = assertTrue(applyFix("call :helper\n", "Create label").contains(":helper\ngoto :eof"))
    fun testUnusedLabel() = assertProblem("echo hi\n:orphan\necho there\n", "never used")
    fun testDynamicGotoSilencesUnusedLabels() = assertClean("goto %1\n:build\necho b\n")
    fun testDuplicateLabel() = assertProblem("goto a\n:a\n:a\n", "more than once")

    fun testDelayedWithoutEnable() = assertProblem("setlocal\nset X=1\necho !X!\n", "delayed expansion is not enabled")
    fun testExclamationTextIsNotReported() = assertClean("echo Done!\necho Hello!World!\n")
    fun testHelperWithoutSetlocalInheritsDelayedExpansion() = assertClean("set X=1\necho !X!\n")
    fun testEnableDelayedExpansionFix() {
        val fixed = applyFix("@echo off\nsetlocal\nset X=1\necho !X!\n", "Add 'setlocal EnableDelayedExpansion'")
        assertEquals("@echo off\nsetlocal EnableDelayedExpansion\nset X=1\necho !X!\n", fixed)
    }

    fun testStaleExpansionInBlock() = assertProblem("if 1==1 (\n  set V=new\n  echo %V%\n)\n", "keeps the old value")
    fun testStaleExpansionOnOneLine() = assertProblem("set V=new & echo %V%\n", "keeps the old value")
    fun testIfElseBranchesAreNotStale() = assertClean("if defined A (\n  set \"P=%P%;a\"\n) else (\n  set \"P=%P%;b\"\n)\n")
    fun testSelfAppendOutsideLoopIsFine() = assertClean("if 1==1 (\n  set \"P=%P%;x\"\n)\n")
    fun testSelfAppendInsideLoopIsStale() = assertProblem("for %%f in (*) do (\n  set \"L=%L% %%f\"\n)\n", "keeps the old value")
    fun testEndlocalTunnelIsFine() = assertClean("setlocal\nset R=1\nendlocal & set \"R=%R%\"\n")
    fun testErrorlevelInBlock() = assertProblem("(\n  call build.cmd\n  if %ERRORLEVEL% neq 0 exit /b 1\n)\n", "%ERRORLEVEL% is expanded")
    fun testErrorlevelAfterOrIsStale() = assertProblem("build.exe || exit /b %ERRORLEVEL%\n", "%ERRORLEVEL% is expanded")
    fun testErrorlevelOnItsOwnLine() = assertClean("build.exe\nif %ERRORLEVEL% neq 0 exit /b %ERRORLEVEL%\n")
    fun testUseDelayedExpansionFix() {
        val fixed = applyFix("if 1==1 (\n  set V=new\n  echo %V%\n)\n", "Use delayed expansion")
        assertEquals("setlocal EnableDelayedExpansion\nif 1==1 (\n  set V=new\n  echo !V!\n)\n", fixed)
    }

    fun testSinglePercentLoopVariable() = assertProblem("for %i in (*.txt) do echo %i\n", "two percent signs")
    fun testDoublePercentFix() = assertEquals("for %%i in (*.txt) do echo %%~ni\n", applyFix("for %i in (*.txt) do echo %~ni\n", "Use %%i"))

    fun testSpacesAroundAssignment() = assertProblem("set NAME = value\n", "with the space")
    fun testSpacesFix() = assertEquals("set NAME=value\n", applyFix("set NAME = value\n", "Remove the spaces"))
    fun testArithmeticSpacesAreFine() = assertClean("set /a N = 1 + 2\n")

    fun testColonCommentLastInBlock() = assertProblem("if 1==1 (\n  echo a\n  :: last\n)\n", ":: inside a parenthesised block")
    fun testColonCommentInMiddleOfBlockIsFine() = assertClean("if 1==1 (\n  :: explain\n  echo a\n)\n")
    fun testColonCommentFix() = assertEquals("if 1==1 (\n  echo a\n  rem last\n)\n", applyFix("if 1==1 (\n  echo a\n  :: last\n)\n", "Replace '::'"))

    fun testMissingCall() = assertProblem("npm install\necho done\n", "without 'call'")
    fun testMissingCallLastLineIsFine() = assertClean("echo start\nnpm install\n")
    fun testMissingCallBeforeExitIsFine() = assertClean("mvn package\nexit /b\n")
    fun testCalledScriptIsFine() = assertClean("call gradlew.bat build\necho done\n")
    fun testAddCallFix() = assertEquals("call other.cmd\necho done\n", applyFix("other.cmd\necho done\n", "Add 'call'"))

    fun testInputInjection() = assertProblem("set /p NAME=Name: \necho Hello %NAME%\n", "runs as a command")
    fun testInputFromFileIsNotInjection() = assertClean("set /p VERSION=<version.txt\necho %VERSION%\n")
    fun testConditionalAppendsAreFine() = assertClean("(\n  if a==a (set G=%G% x)\n  if b==b (set G=%G% y)\n)\n")
    fun testMissingCallBeforeCleanupIsFine() = assertClean("other.bat\nif \"%OS%\"==\"Windows_NT\" endlocal\n%COMSPEC% /C exit /B %ERRORLEVEL%\n")
    fun testQuotedInputIsNotInjection() = assertClean("set /p \"NAME=Name: \"\nif \"%NAME%\"==\"\" exit /b 1\n")

    fun testWmic() = assertProblem("wmic os get caption\n", "WMIC")
    fun testVbscript() = assertProblem("cscript //nologo helper.vbs\n", "VBScript")

    fun testVariableTypo() = assertProblem("set OUTPUT_DIR=out\necho %OUPUT_DIR%\n", "did you mean 'OUTPUT_DIR'")
    fun testEnvironmentVariablesAreNotTypos() = assertClean("echo %USERPROFILE% %JAVA_HOME%\n")

    fun testUnquotedComparison() = assertProblem("if %MODE%==release echo yes\n", "Unquoted comparison")
    fun testQuoteFix() = assertEquals("if \"%MODE%\"==\"release\" echo yes\n", applyFix("if %MODE%==release echo yes\n", "Quote both sides"))
    fun testNumericComparisonIsFine() = assertClean("set /a N=1\nif %N% equ 1 echo one\n")

    fun testLfLineEndingsWithLabels() {
        myFixture.enableInspections(BatchLineEndingsInspection())
        assertProblem("goto end\n:end\n", "LF line endings")
    }

    fun testNonAsciiWithoutChcp() = assertProblem("cd \"C:\\Café\"\n", "Non-ASCII")
    fun testNonAsciiWithChcp() = assertClean("chcp 65001 >nul\ncd \"C:\\Café\"\n")
    fun testNonAsciiInCommentIsFine() = assertClean("rem Café\necho ok\n")
}
