package com.kyrope.ahr.tools

import android.content.Context
import com.kyrope.ahr.workspace.WorkspaceFs
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

data class ToolContext(
    val workspace: WorkspaceFs,
    /**
     * Full access mode: tool-internal sandbox layers (shell denylist re-check,
     * cwd containment) are off. The engine has already gated this; tools only
     * honor it, they never enable it themselves.
     */
    val sandboxOff: Boolean = false,
    val sessionId: String? = null,
    /** Scoped to this call by the engine; never shared across chats or concurrent installs. */
    val onPackageProgress: suspend (com.kyrope.ahr.data.env.PackageInstallStatus) -> Unit = {},
    val imageInputAllowed: Boolean = true,
    val configuration: com.kyrope.ahr.config.HarnessConfig? = null,
    val skills: com.kyrope.ahr.skills.SkillStore? = null,
    /** Run-specific hidden documents read with app_docs, such as the live session notes. */
    val appDocs: Map<String, String> = emptyMap(),
)

data class ToolResult(
    val ok: Boolean,
    val output: String,
    /**
     * Optional image rendered inline in the chat transcript and resolved into
     * [ChatMessage.imageData] for vision-capable models.
     */
    val image: com.kyrope.ahr.core.ImageRef? = null,
    val artifact: com.kyrope.ahr.artifacts.ChatArtifact? = null,
    val execution: List<com.kyrope.ahr.data.env.ExecutionReceipt> = emptyList(),
    val research: com.kyrope.ahr.core.ResearchReceipt? = null,
    val settings: com.kyrope.ahr.core.SettingsReceipt? = null,
    val chatHistory: com.kyrope.ahr.core.ChatHistoryReceipt? = null,
    val storageAccess: com.kyrope.ahr.core.StorageAccessReceipt? = null,
)

class ToolFailure(message: String) : Exception(message)

interface Tool {
    val name: String
    val description: String
    val parametersSchema: JsonObject
    val isReadOnly: Boolean

    /**
     * Per-call read-only decision. Most tools are fixed, but a tool such as
     * http_request is read-only only for a safe method and otherwise mutates
     * remote state and needs the same gating as other writes.
     */
    fun readOnlyFor(args: JsonObject): Boolean = isReadOnly

    fun isAvailable(ctx: ToolContext): Boolean = true

    suspend fun execute(args: JsonObject, ctx: ToolContext): ToolResult
}

class ToolRegistry(private val tools: List<Tool>) {
    private val byName = tools.associateBy { it.name }

    fun get(name: String): Tool? = byName[name]
    fun filter(predicate: (Tool) -> Boolean): ToolRegistry = ToolRegistry(byName.values.filter(predicate))

    fun restrictedTo(names: Set<String>?): ToolRegistry =
        if (names == null) this else ToolRegistry(tools.filter { it.name in names })

    /** Run-scoped extras (MCP tools) merge on top of the static set. */
    fun withExtra(extra: List<Tool>): ToolRegistry =
        if (extra.isEmpty()) this else ToolRegistry(tools + extra)

    fun without(names: Set<String>): ToolRegistry =
        if (names.isEmpty()) this else ToolRegistry(tools.filterNot { it.name in names })

    fun schemas(readOnlyOnly: Boolean = false, context: ToolContext? = null) = byName.values
        .filter { (!readOnlyOnly || it.readOnlyFor(JsonObject(emptyMap()))) && (context == null || WorkspaceToolRouting.available(it, context)) }
        .sortedBy { it.name }
        .map {
            com.kyrope.ahr.llm.ToolSchema(it.name, it.description, WorkspaceToolRouting.schema(it, context?.workspace))
        }

    companion object {
        fun default(
            httpClient: okhttp3.OkHttpClient,
            todoStore: com.kyrope.ahr.agent.TodoStore,
            bgStore: com.kyrope.ahr.data.BgProcessStore,
            linuxEnv: com.kyrope.ahr.data.env.LinuxEnvironmentManager,
            shizuku: com.kyrope.ahr.data.env.ShizukuManager,
            shellRouter: com.kyrope.ahr.data.env.ShellTierRouter,
            skills: com.kyrope.ahr.skills.SkillStore,
            codeGraph: com.kyrope.ahr.data.env.CodeGraphManager,
            imageStore: com.kyrope.ahr.data.ImageStore? = null,
            browserController: com.kyrope.ahr.browser.BrowserController? = null,
            searchApi: () -> com.kyrope.ahr.tools.SearchApiConfig? = { null },
            artifactLoader: ArtifactLoader? = null,
            toolOutputLoader: ToolOutputLoader? = null,
            fileHistory: com.kyrope.ahr.data.WorkspaceFileHistory? = null,
            memory: com.kyrope.ahr.data.MemoryRepository? = null,
            searchApiRefresh: suspend () -> SearchApiConfig? = { searchApi() },
            searchSetup: () -> SearchSetup = { SearchSetup.single(searchApi()) },
            searchSetupRefresh: suspend () -> SearchSetup = { SearchSetup.single(searchApiRefresh()) },
            dhizuku: com.kyrope.ahr.data.env.DhizukuManager? = null,
            deviceAccess: com.kyrope.ahr.data.env.DeviceAccessManager? = null,
            pullRequests: (() -> com.kyrope.ahr.github.PullRequestPublisher?)? = null,
            sessionMessages: suspend (String) -> List<com.kyrope.ahr.core.ChatMessage> = { emptyList() },
            appSettings: com.kyrope.ahr.data.SettingsRepository? = null,
            automations: AutomationToolHost? = null,
            plugins: com.kyrope.ahr.plugins.PluginManager? = null,
            /** The app context, for tools that read the phone's own package list. */
            appContext: Context? = null,
            /** Hidden app documentation loaded from the APK assets. */
            appDocs: Map<String, String> = emptyMap(),
        ): ToolRegistry {
            val resolvedDocs = appDocs.ifEmpty { appContext?.let { AppDocsAssets.load(it.assets) }.orEmpty() }
            val baseTools = mutableListOf<Tool>(
                ListDirTool(),
                ReadFileTool(),
                FileInfoTool(),
                WriteFileTool(),
                EditFileTool(),
                MultiEditTool(),
                ApplyPatchTool(),
                SearchFilesTool(),
                GrepTool(),
                ShellTool(linuxEnv, shellRouter),
                ShellBackgroundTool(bgStore, linuxEnv, shellRouter),
                EnvStatusTool(shizuku, linuxEnv, shellRouter),
                DoctorTool(linuxEnv, shizuku, shellRouter, httpClient),
                ReadLogcatTool(shizuku, router = shellRouter),
                PkgInstallTool(linuxEnv),
                AndroidSdkInstallTool(linuxEnv),
                PkgSearchTool(linuxEnv),
                PkgListTool(linuxEnv),
                BgListTool(bgStore),
                BgKillTool(bgStore),
                GitStatusTool(shellRouter, linuxEnv),
                GitDiffTool(shellRouter, linuxEnv),
                GitLogTool(shellRouter, linuxEnv),
                GitShowTool(shellRouter, linuxEnv),
                GitCommitTool(shellRouter, linuxEnv),
                GitBranchTool(shellRouter, linuxEnv),
                GitBranchManageTool(shellRouter, linuxEnv),
                GitCheckoutTool(shellRouter, linuxEnv),
                GitPushTool(shellRouter, linuxEnv),
                GitPullTool(shellRouter, linuxEnv),
                CreateDirTool(),
                DeleteFileTool(),
                MoveFileTool(),
                WebFetchTool(httpClient, searchApi = searchApi, refreshApi = searchApiRefresh,
                    renderedReader = browserController?.let { browser -> { budget -> BrowserReadTool(browser, budget) } }),
                WebFetchTool(httpClient, searchApi = searchApi, refreshApi = searchApiRefresh).let { pages ->
                    WebSearchTool(httpClient, searchApi, refreshApi = searchApiRefresh,
                        pageReader = SearchPageReader(pages::readText), setup = searchSetup, refreshSetup = searchSetupRefresh)
                },
                HttpRequestTool(httpClient) { linuxEnv.githubToken() },
                AskUserTool(),
                StorageAccessTool { shellRouter.isAllFilesAccess() },
                AppDocsTool(resolvedDocs),
                VisualGuideTool(),
                // Screen control: the assistant reads and acts on the phone without
                // root or Shizuku, through the app's accessibility service.
                DeviceUiReadTool(appContext),
                DeviceUiControlTool(),
                TaskTool(),
                MemoryWriteTool(),
                MemoryReadTool(),
                MemorySearchTool(),
                TodoWriteTool(todoStore),
                SkillViewTool(skills),
                SkillsListTool(skills),
                SkillManageTool(skills),
                CodeGraphExploreTool(codeGraph),
                CodeGraphNodeTool(codeGraph),
                CodeGraphImpactTool(codeGraph),
                CodeGraphAffectedTool(codeGraph),
                CodeGraphSyncTool(codeGraph),
            )
            if (appSettings != null) {
                val read: suspend () -> com.kyrope.ahr.data.AppSettings = { appSettings.settings.first() }
                val skillNames: suspend () -> List<String> = { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { skills.list().map { it.name } } }
                baseTools += AppSettingsFindTool(skillNames, read)
                baseTools += AppSettingsChangeTool(appSettings, skillNames, read)
                if (plugins != null) baseTools += AppPluginsTool(plugins, read)
            }
            if (automations != null) {
                baseTools += AutomationCreateTool(automations)
                baseTools += AutomationListTool(automations)
                baseTools += AutomationManageTool(automations)
            }
            if (dhizuku != null && deviceAccess != null) baseTools += DeviceOwnerShellTool(dhizuku, deviceAccess)
            if (pullRequests != null) baseTools += GitHubCreatePullRequestTool(pullRequests, sessionMessages)
            if (artifactLoader != null) {
                baseTools.add(CreateArtifactTool(artifactLoader))
                baseTools.add(ReadArtifactTool(artifactLoader))
            }
            if (toolOutputLoader != null) baseTools.add(ReadToolOutputTool(toolOutputLoader))
            if (fileHistory != null) {
                baseTools.add(FileHistoryTool(fileHistory))
                baseTools.add(FileRestoreTool(fileHistory))
            }
            if (memory != null) {
                baseTools.add(RememberTool(memory))
                baseTools.add(RecallTool(memory))
            }
            if (imageStore != null) {
                baseTools.add(ReadImageTool(imageStore))
            }
            if (browserController != null) {
                baseTools.addAll(
                    listOf(
                        BrowserNavigateTool(browserController),
                        BrowserClickTool(browserController),
                        BrowserTypeTool(browserController),
                        BrowserScrollTool(browserController),
                        BrowserEvalTool(browserController),
                        BrowserGetDomTool(browserController),
                        BrowserGetLogsTool(browserController),
                        BrowserScreenshotTool(browserController),
                        BrowserWaitForTool(browserController),
                        BrowserBackTool(browserController),
                        BrowserForwardTool(browserController),
                        BrowserRefreshTool(browserController),
                        BrowserGetUrlTool(browserController),
                        BrowserOpenExternalTool(browserController),
                    )
                )
            }
            return ToolRegistry(baseTools)
        }
    }
}

object Schema {
    fun string(description: String): JsonObject = buildJsonObject {
        put("type", "string")
        put("description", description)
    }

    fun integer(description: String): JsonObject = buildJsonObject {
        put("type", "integer")
        put("description", description)
    }

    fun boolean(description: String): JsonObject = buildJsonObject {
        put("type", "boolean")
        put("description", description)
    }

    fun array(items: JsonObject, description: String): JsonObject = buildJsonObject {
        put("type", "array")
        put("description", description)
        put("items", items)
    }

    fun obj(
        properties: Map<String, JsonObject>,
        required: List<String> = emptyList(),
    ): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            properties.forEach { (k, v) -> put(k, v) }
        }
        if (required.isNotEmpty()) {
            putJsonArray("required") { required.forEach { add(it) } }
        }
    }
}
