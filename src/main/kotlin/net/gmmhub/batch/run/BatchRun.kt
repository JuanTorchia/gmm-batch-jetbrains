package net.gmmhub.batch.run

import com.intellij.execution.ExecutionException
import com.intellij.execution.Executor
import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationTypeBase
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.PtyCommandLine
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.configurations.RuntimeConfigurationWarning
import com.intellij.execution.lineMarker.ExecutorAction
import com.intellij.execution.lineMarker.RunLineMarkerContributor
import com.intellij.execution.process.KillableColoredProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.ui.ConsoleView
import com.intellij.icons.AllIcons
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Ref
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.execution.configuration.EnvironmentVariablesTextFieldWithBrowseButton
import com.intellij.execution.configuration.EnvironmentVariablesData
import com.intellij.terminal.TerminalExecutionConsole
import com.intellij.ui.RawCommandLineEditor
import com.intellij.ui.components.JBCheckBox
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.util.execution.ParametersListUtil
import net.gmmhub.batch.lang.BatchIcons
import net.gmmhub.batch.psi.BatchFile
import java.io.File
import java.nio.charset.Charset
import javax.swing.JComponent

class BatchRunConfigurationType : ConfigurationTypeBase(
    ID, "Batch Script", "Run a Windows batch (.bat) or CMD (.cmd) script", BatchIcons.FILE,
) {
    init {
        addFactory(object : ConfigurationFactory(this) {
            override fun getId() = ID
            override fun createTemplateConfiguration(project: Project): RunConfiguration = BatchRunConfiguration(project, this, "Batch Script")
            override fun getOptionsClass() = BatchRunConfigurationOptions::class.java
        })
    }

    companion object {
        const val ID = "GmmBatchRunConfiguration"
        fun getInstance(): BatchRunConfigurationType = ConfigurationTypeUtil.findConfigurationType(BatchRunConfigurationType::class.java)
    }
}

class BatchRunConfigurationOptions : RunConfigurationOptions() {
    private val scriptPathProperty = string("").provideDelegate(this, "scriptPath")
    private val argumentsProperty = string("").provideDelegate(this, "arguments")
    private val workingDirectoryProperty = string("").provideDelegate(this, "workingDirectory")
    private val emulateTerminalProperty = property(true).provideDelegate(this, "emulateTerminal")
    private val passParentEnvironmentProperty = property(true).provideDelegate(this, "passParentEnvironment")
    private val environmentProperty = map<String, String>().provideDelegate(this, "environment")

    var scriptPath: String
        get() = scriptPathProperty.getValue(this) ?: ""
        set(value) = scriptPathProperty.setValue(this, value)
    var arguments: String
        get() = argumentsProperty.getValue(this) ?: ""
        set(value) = argumentsProperty.setValue(this, value)
    var workingDirectory: String
        get() = workingDirectoryProperty.getValue(this) ?: ""
        set(value) = workingDirectoryProperty.setValue(this, value)
    var emulateTerminal: Boolean
        get() = emulateTerminalProperty.getValue(this)
        set(value) = emulateTerminalProperty.setValue(this, value)
    var passParentEnvironment: Boolean
        get() = passParentEnvironmentProperty.getValue(this)
        set(value) = passParentEnvironmentProperty.setValue(this, value)
    var environment: MutableMap<String, String>
        get() = environmentProperty.getValue(this)
        set(value) = environmentProperty.setValue(this, value)
}

class BatchRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) :
    RunConfigurationBase<BatchRunConfigurationOptions>(project, factory, name) {

    public override fun getOptions(): BatchRunConfigurationOptions = super.getOptions() as BatchRunConfigurationOptions

    override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = BatchRunConfigurationEditor(project)

    override fun checkConfiguration() {
        val script = options.scriptPath
        if (script.isBlank()) throw RuntimeConfigurationError("Choose the script to run")
        if (!File(script).isFile) throw RuntimeConfigurationError("Script not found: $script")
        if (!SystemInfo.isWindows) throw RuntimeConfigurationWarning(NOT_WINDOWS)
    }

    override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState {
        if (!SystemInfo.isWindows) throw ExecutionException(NOT_WINDOWS)
        return BatchRunState(environment, options)
    }

    companion object {
        const val NOT_WINDOWS = "Batch scripts run on Windows only. Editing, navigation and inspections work on every system."
    }
}

class BatchRunState(environment: ExecutionEnvironment, private val options: BatchRunConfigurationOptions) : CommandLineState(environment) {
    override fun startProcess(): ProcessHandler {
        val script = File(options.scriptPath)
        val commandLine = (if (options.emulateTerminal) PtyCommandLine().withConsoleMode(false) else GeneralCommandLine())
            .withExePath(System.getenv("ComSpec") ?: "cmd.exe")
            .withParameters("/d", "/c", "call", script.absolutePath)
            .withWorkDirectory(options.workingDirectory.ifBlank { script.parent })
            .withEnvironment(options.environment)
            .withParentEnvironmentType(
                if (options.passParentEnvironment) GeneralCommandLine.ParentEnvironmentType.CONSOLE else GeneralCommandLine.ParentEnvironmentType.NONE,
            )
            .withCharset(if (options.emulateTerminal) Charsets.UTF_8 else BatchConsoleEncoding.forScript(script))
        commandLine.addParameters(ParametersListUtil.parse(options.arguments))
        val handler = KillableColoredProcessHandler(commandLine)
        handler.setShouldKillProcessSoftly(true)
        ProcessTerminatedListener.attach(handler)
        return handler
    }

    override fun createConsole(executor: Executor): ConsoleView? {
        if (!options.emulateTerminal) return super.createConsole(executor)
        return TerminalExecutionConsole(environment.project, null)
    }
}

@Suppress("FunctionName")
private interface CodePages : com.sun.jna.Library {
    fun GetOEMCP(): Int
}

object BatchConsoleEncoding {
    /** cmd.exe writes in the console code page: UTF-8 after `chcp 65001`, otherwise the OEM code page. */
    fun forScript(script: File): Charset {
        val text = runCatching { script.readText(Charsets.ISO_8859_1) }.getOrDefault("")
        if (Regex("(?i)chcp\\s+65001").containsMatchIn(text)) return Charsets.UTF_8
        return oemCharset()
    }

    fun oemCharset(): Charset = runCatching {
        val codePage = com.sun.jna.Native.load("kernel32", CodePages::class.java).GetOEMCP()
        Charset.forName(if (codePage == 65001) "UTF-8" else "IBM%03d".format(codePage).let { if (Charset.isSupported(it)) it else "Cp$codePage" })
    }.getOrDefault(Charset.defaultCharset())
}

class BatchRunConfigurationEditor(private val project: Project) : SettingsEditor<BatchRunConfiguration>() {
    private val script = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(project, FileChooserDescriptorFactory.singleFile().withExtensionFilter("Batch scripts", "bat", "cmd").withTitle("Choose Script"))
    }
    private val arguments = RawCommandLineEditor()
    private val workingDirectory = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(project, FileChooserDescriptorFactory.singleDir().withTitle("Choose Working Directory"))
    }
    private val environment = EnvironmentVariablesTextFieldWithBrowseButton()
    private val emulateTerminal = JBCheckBox("Emulate terminal in output console (input for set /p and pause, colours, Ctrl+C)")

    override fun resetEditorFrom(configuration: BatchRunConfiguration) {
        val options = configuration.options
        script.text = options.scriptPath
        arguments.text = options.arguments
        workingDirectory.text = options.workingDirectory
        environment.data = EnvironmentVariablesData.create(options.environment, options.passParentEnvironment)
        emulateTerminal.isSelected = options.emulateTerminal
    }

    override fun applyEditorTo(configuration: BatchRunConfiguration) {
        val options = configuration.options
        options.scriptPath = script.text.trim()
        options.arguments = arguments.text
        options.workingDirectory = workingDirectory.text.trim()
        options.environment = LinkedHashMap(environment.data.envs)
        options.passParentEnvironment = environment.data.isPassParentEnvs
        options.emulateTerminal = emulateTerminal.isSelected
    }

    override fun createEditor(): JComponent = panel {
        row("Script:") { cell(script).align(AlignX.FILL) }
        row("Arguments:") { cell(arguments).align(AlignX.FILL) }
        row("Working directory:") { cell(workingDirectory).align(AlignX.FILL).comment("Empty: the script's folder") }
        row("Environment variables:") { cell(environment).align(AlignX.FILL) }
        row { cell(emulateTerminal) }
        if (!SystemInfo.isWindows) row { comment(BatchRunConfiguration.NOT_WINDOWS) }
    }
}

class BatchRunConfigurationProducer : LazyRunConfigurationProducer<BatchRunConfiguration>() {
    override fun getConfigurationFactory(): ConfigurationFactory = BatchRunConfigurationType.getInstance().configurationFactories.first()

    override fun setupConfigurationFromContext(configuration: BatchRunConfiguration, context: ConfigurationContext, sourceElement: Ref<PsiElement>): Boolean {
        val file = context.psiLocation?.containingFile as? BatchFile ?: return false
        val path = file.virtualFile?.path ?: return false
        configuration.options.scriptPath = path
        configuration.options.workingDirectory = file.virtualFile.parent.path
        configuration.name = file.name
        return true
    }

    override fun isConfigurationFromContext(configuration: BatchRunConfiguration, context: ConfigurationContext): Boolean {
        val file = context.psiLocation?.containingFile as? BatchFile ?: return false
        return FileUtilCompat.samePath(configuration.options.scriptPath, file.virtualFile?.path)
    }
}

private object FileUtilCompat {
    fun samePath(a: String?, b: String?) = a != null && b != null && StringUtil.equalsIgnoreWhitespaces(a.replace('\\', '/'), b.replace('\\', '/'))
}

class BatchRunLineMarkerContributor : RunLineMarkerContributor() {
    override fun getInfo(element: PsiElement): Info? {
        val file = element.containingFile as? BatchFile ?: return null
        if (element.firstChild != null || element.textRange.startOffset != firstCodeOffset(file)) return null
        return Info(AllIcons.RunConfigurations.TestState.Run, ExecutorAction.getActions(0)) { "Run ${file.name}" }
    }

    private fun firstCodeOffset(file: PsiFile): Int {
        var leaf = com.intellij.psi.util.PsiTreeUtil.firstChild(file)
        while (leaf is com.intellij.psi.PsiWhiteSpace || leaf.node?.elementType == net.gmmhub.batch.lang.BatchTokens.NEWLINE) {
            leaf = com.intellij.psi.util.PsiTreeUtil.nextLeaf(leaf) ?: return -1
        }
        return leaf.textRange.startOffset
    }
}
