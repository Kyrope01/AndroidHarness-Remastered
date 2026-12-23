package com.kyrope.ahr.tools

import com.kyrope.ahr.workspace.ChatWorkspaceBinding
import com.kyrope.ahr.workspace.ChatWorkspaceFs
import com.kyrope.ahr.workspace.WorkspaceFs
import kotlinx.serialization.json.*

/** Keep routing and access checks identical for advertised tools, main runs and nested tasks. */
object WorkspaceToolRouting {
    private val fileTools = setOf("list_dir", "read_file", "file_info", "write_file", "edit_file", "multi_edit",
        "apply_patch", "search_files", "grep", "create_dir", "delete_file", "move_file", "read_image",
        "memory_write", "memory_read", "memory_search", "file_history", "file_restore")
    /** No call arguments means the tool's default call; dynamic tools (http_request) default to a safe read. */
    private fun defaultArgs() = JsonObject(emptyMap())
    internal val independentTools = setOf("reference_read", "search_agent_knowledge", "read_chat_text", "read_chat_file", "read_screen", "zoom_chat_image", "create_artifact", "read_artifact", "read_tool_output", "ask_user", "request_storage_access", "task", "todo_write", "web_fetch", "web_search", "http_request", "read_logcat", "browser_open_external", "remember", "recall", "github_api", "github_search", "github_file", "skill_view", "skills_list", "visual_guide", "app_docs", AppSettingsFindTool.NAME, AppSettingsChangeTool.NAME, AppPluginsTool.NAME, DeviceUiReadTool.NAME, DeviceUiControlTool.NAME)
    private fun requiresCommandPath(name: String) = name == "shell" || name == "shell_background" || name.startsWith("git_")

    fun available(tool: Tool, ctx: ToolContext): Boolean {
        val selected = ctx.workspace as? ChatWorkspaceFs ?: return tool.isAvailable(ctx) &&
            (!requiresCommandPath(tool.name) || ctx.workspace.shellRoot != null || ctx.workspace is com.kyrope.ahr.workspace.SshFs)
        if (tool.name in independentTools) return tool.isAvailable(ctx)
        if (selected.hasReadOnly && tool.name !in fileTools) return false
        return selected.bindings.any { binding ->
            (tool.readOnlyFor(defaultArgs()) || binding.canEdit) && available(tool, ctx.copy(workspace = binding.fs, sandboxOff = false))
        }
    }

    fun schema(tool: Tool, workspace: WorkspaceFs?): JsonObject {
        val selected = workspace as? ChatWorkspaceFs ?: return tool.parametersSchema
        if (tool.name in independentTools) return tool.parametersSchema
        return JsonObject(tool.parametersSchema + ("properties" to JsonObject(
            (tool.parametersSchema["properties"] as? JsonObject).orEmpty() + ("workspace_id" to buildJsonObject {
                put("type", "string")
                put("description", "Selected workspace id. Omit for the primary workspace. Paths are relative to this workspace.")
                putJsonArray("enum") { selected.bindings.forEach { add(it.id) } }
            }),
        )))
    }

    data class Route(val workspace: WorkspaceFs, val binding: ChatWorkspaceBinding? = null, val selected: ChatWorkspaceFs? = null) {
        fun path(path: String) = if (binding != null && selected != null) selected.key(binding.id, path) else path
        val label: String? get() = binding?.name
    }

    fun route(tool: Tool, args: JsonObject, workspace: WorkspaceFs, context: ToolContext = ToolContext(workspace)): Route {
        val selected = workspace as? ChatWorkspaceFs ?: return Route(workspace).also {
            if (!available(tool, context)) throw ToolFailure("${tool.name} is unavailable in this workspace or its connection is no longer ready.")
        }
        if (tool.name in independentTools) {
            if (!tool.isAvailable(context)) throw ToolFailure("${tool.name} is unavailable in this chat or its connection is no longer ready.")
            return Route(workspace)
        }
        val id = args["workspace_id"]?.let {
            (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content
                ?: throw ToolFailure("workspace_id must be a selected workspace id.")
        }
        val binding = selected.binding(id)
        if (!tool.readOnlyFor(args) && !binding.canEdit) throw ToolFailure("${binding.name} is read only in this chat. Open Workspaces to allow edits.")
        if (selected.hasReadOnly && tool.name !in fileTools) throw ToolFailure(
            "Commands and integrations are unavailable while a selected workspace is read only. Use file tools, or change access in Workspaces.",
        )
        // File tools get grant-preserving nodes; executable tools need their actual SSH/local identity.
        val target = if (tool.name in fileTools) selected.fileAccess(binding) else binding.fs
        if (!available(tool, context.copy(workspace = binding.fs, sandboxOff = false))) throw ToolFailure("${tool.name} is unavailable in ${binding.name}.")
        return Route(target, binding, selected)
    }

    /**
     * Stops a call that would touch shared storage without the storage grant. File tools always
     * run as the app user; commands pass when a privileged shell runs them or the call pins one.
     */
    suspend fun requireStorage(tool: Tool, args: JsonObject, route: Route) {
        val root = (route.binding?.fs ?: route.workspace).shellRoot ?: return
        fun text(key: String) = (args[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        when {
            tool.name in fileTools -> com.kyrope.ahr.data.env.StorageGate.awaitFiles(tool.name, root)
            requiresCommandPath(tool.name) -> {
                if (text("access") in setOf("shizuku", "root")) return
                val cwd = text("cwd")?.trim()?.takeIf { it.startsWith('/') }?.let { java.io.File(it) } ?: root
                com.kyrope.ahr.data.env.StorageGate.awaitCommand(tool.name, cwd)
            }
        }
    }

    fun instructions(workspace: ChatWorkspaceFs): String = buildString {
        append("\nSelected workspaces for this chat (never infer access from other chats):\n")
        workspace.bindings.forEach { binding ->
            append("- workspace_id=\"").append(binding.id).append("\": ")
                .append(binding.name.replace('\n', ' ')).append(if (binding.id == workspace.primaryId) " (primary)" else "")
                .append(if (binding.canEdit) " — can edit" else " — read only").append('\n')
            append("  ").append(when {
                binding.fs is com.kyrope.ahr.workspace.SshFs -> "SSH host: ${binding.fs.displayPath}; commands run remotely."
                binding.fs.shellRoot != null -> "Device folder: ${binding.fs.displayPath}; commands run on the device."
                else -> "Folder access: file tools only; commands are unavailable for this workspace."
            }).append('\n')
        }
        append("The workspace_id argument on workspace tools targets one project; without it the primary workspace is the target. Tool paths are relative to that project's root. A patch or a move covers one root, so a copy between projects is a read in one and a write in the other. Work that spans projects names the workspace it belongs to. A project's own AGENTS.md or HARNESS.md describes how that project expects to be changed. Saved UI paths beginning @workspaces/ carry a stable workspace id, which pairs with a relative path in the tools.\n")
        if (workspace.hasReadOnly) append("Commands, Git and integrations are unavailable while any selected workspace is read only, so only the file tools apply. Access changes from the workspace chip.\n")
        else append("Commands and Git run in the workspace selected by workspace_id, using that workspace's existing execution tier. Full access does not lift selected-workspace path checks.\n")
    }
}
