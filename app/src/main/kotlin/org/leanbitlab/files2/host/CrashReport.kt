package org.leanbitlab.files2.host

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Offers to share the log when the last run died while on screen. It reads the app's own logcat (no
 * permission needed), which holds native crashes too, so nothing has to run inside the dying process.
 * Must not touch the native bridge: it runs before the bridge loads.
 */
object CrashReport {
    private const val KEY_PID = "pid"
    private const val MAX_LINES = 300
    private val CRASH_MARKS = listOf("FATAL EXCEPTION", "Fatal signal", " F DEBUG ")
    private val SPACES = Regex("\\s+")

    private var checked = false
    private var report: String? = null

    private fun prefs(context: Context) = context.getSharedPreferences("crash", Context.MODE_PRIVATE)

    /** Marks this process as running while the activity is on screen. */
    fun watch(activity: ComponentActivity) {
        activity.lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_START) markRunning(activity)
                if (event == Lifecycle.Event.ON_STOP) prefs(activity).edit().remove(KEY_PID).apply()
            },
        )
    }

    /** commit(): a startup crash can beat an asynchronous write. */
    private fun markRunning(context: Context) {
        prefs(context).edit().putInt(KEY_PID, Process.myPid()).commit()
    }

    /** The report for the previous run, or null. Kept until dismissed, so a recreated Activity asks again. */
    fun pending(context: Context): String? {
        if (!checked) {
            checked = true
            val pid = prefs(context).getInt(KEY_PID, 0)
            if (pid != 0 && mayHaveCrashed(exitReason(context, pid))) {
                report = crashLines(readLog(), pid)?.let { header(context) + it }
            }
            markRunning(context)
        }
        return report
    }

    /** Why `pid` ended, or null where the system does not say (before Android 11, or no record). */
    private fun exitReason(context: Context, pid: Int): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val manager = context.getSystemService(ActivityManager::class.java)
        return manager.getHistoricalProcessExitReasons(context.packageName, pid, 1).firstOrNull()?.reason
    }

    /** Reading the log delays the start, so skip it after a force-stop or a system kill. */
    internal fun mayHaveCrashed(reason: Int?): Boolean = when (reason) {
        null,
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_SIGNALED,
        -> true
        else -> false
    }

    /** The lines `pid` logged, if they include a crash. A force-stop or system kill logs none. */
    internal fun crashLines(log: String, pid: Int): String? {
        val own = log.lineSequence().filter { it.split(SPACES).getOrNull(2) == pid.toString() }.toList()
        // A native crash leaves a "Fatal signal" line or only the tombstone under the DEBUG tag.
        if (own.none { line -> CRASH_MARKS.any { it in line } }) return null
        return own.takeLast(MAX_LINES).joinToString("\n")
    }

    /** The app's recent log, for bugs that do not crash. Reads logcat, so call it off the main thread. */
    fun logShareIntent(context: Context): Intent =
        chooser(header(context) + readLog().trimEnd().lines().takeLast(MAX_LINES).joinToString("\n"))

    private fun chooser(text: String): Intent = Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
        null,
    )

    private fun readLog(): String = runCatching {
        // One -b per buffer: Android 7 rejects a comma-separated list and the report comes out empty.
        ProcessBuilder("logcat", "-d", "-b", "main", "-b", "crash", "-v", "threadtime").start()
            .inputStream.bufferedReader().use { it.readText() }
    }.onFailure { Log.w("LF_CRASH", "cannot read logcat", it) }.getOrDefault("")

    private fun header(context: Context): String {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        return "LeanFiles $version, ${Build.MANUFACTURER} ${Build.MODEL}, " +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n\n"
    }

    /** `share` gets the chooser Intent; `dismissed` runs when the user declines. */
    fun ask(activity: Activity, text: String, share: (Intent) -> Unit, dismissed: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle("LeanFiles crashed")
            .setMessage("Share the crash report? It may include file names.")
            .setCancelable(false)
            .setPositiveButton("Share") { _, _ ->
                report = null
                share(chooser(text))
            }
            .setNegativeButton("Dismiss") { _, _ ->
                report = null
                dismissed()
            }
            .show()
    }
}
