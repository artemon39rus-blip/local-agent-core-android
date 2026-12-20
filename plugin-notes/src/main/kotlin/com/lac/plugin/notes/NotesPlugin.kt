package com.lac.plugin.notes

import com.lac.core.*

/**
 * Example plugin: appends text to a note file.
 *
 * Declared capabilities (see manifest in host):
 *  - FILE_READ  (persistent)
 *  - FILE_WRITE (dangerous, one-shot)
 *
 * The plugin never touches the filesystem directly — only via PluginContext.
 */
class NotesPlugin : Plugin {
    override val id: String = "com.lac.plugin.notes"

    override suspend fun execute(req: PluginRequest, ctx: PluginContext): PluginResult =
        when (req.op) {
            "append" -> append(req, ctx)
            else -> PluginResult.Error("OP", "unknown op ${req.op}")
        }

    private suspend fun append(req: PluginRequest, ctx: PluginContext): PluginResult {
        val file = req.args["file"] ?: return PluginResult.Error("ARG", "file")
        val text = req.args["text"] ?: return PluginResult.Error("ARG", "text")

        // Read existing content (or treat NotFound as empty).
        val prev = when (val r = ctx.readFile("notes/$file")) {
            is FileResult.Ok -> r.content
            FileResult.NotFound -> ""
            FileResult.PermissionDenied -> return PluginResult.PermissionDenied
            FileResult.UserDenied -> return PluginResult.UserDenied
            FileResult.SecurityViolation -> return PluginResult.Error("SEC", "read")
            is FileResult.Error -> return PluginResult.Error("READ", r.msg)
        }

        val newContent =
            if (prev.isEmpty() || prev.endsWith("\n")) "$prev$text" else "$prev\n$text"

        return when (val w = ctx.writeFile("notes/$file", newContent)) {
            is FileResult.Ok -> PluginResult.Ok("appended:${newContent.length}")
            FileResult.PermissionDenied -> PluginResult.PermissionDenied
            FileResult.UserDenied -> PluginResult.UserDenied
            FileResult.SecurityViolation -> PluginResult.Error("SEC", "write")
            FileResult.NotFound -> PluginResult.Error("WRITE", "not_found")
            is FileResult.Error -> PluginResult.Error("WRITE", w.msg)
        }
    }
}
