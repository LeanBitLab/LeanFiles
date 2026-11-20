package org.leanbitlab.files2.host

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.os.Build
import androidx.annotation.RequiresApi
import org.leanbitlab.files2.MainActivity

/**
 * Launcher long-press shortcuts, published at runtime so no string or XML resources are needed.
 * Intents carry extras only: MainActivity treats intent data as an image to open.
 */
object AppShortcuts {
    const val EXTRA_PATH = "open_path"
    const val EXTRA_TOOL = "open_tool"
    const val TOOL_ANALYZE = "analyze"
    const val TOOL_GREP = "grep"

    fun publish(context: Context, storageRoot: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return
        val shortcuts = listOf(
            build(context, "downloads", "DOWNLOADS", "$storageRoot/Download", null),
            build(context, "analyze", "ANALYZE STORAGE", storageRoot, TOOL_ANALYZE),
            build(context, "grep", "FIND IN FILES", storageRoot, TOOL_GREP),
        )
        if (!sm.setDynamicShortcuts(shortcuts)) android.util.Log.w("LFShortcut", "rate limited")
    }

    @RequiresApi(Build.VERSION_CODES.N_MR1)
    private fun build(context: Context, id: String, label: String, path: String, tool: String?): ShortcutInfo {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_PATH, path)
        if (tool != null) intent.putExtra(EXTRA_TOOL, tool)
        return ShortcutInfo.Builder(context, id).setShortLabel(label).setIntent(intent).build()
    }
}
