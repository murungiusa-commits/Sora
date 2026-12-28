package com.music.bitchord

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Last line of defence against an unexpected exception taking the whole app
 * down mid-use.
 *
 * Every uncaught exception is written to `crash/crash_last.txt` (in both the
 * app's private storage and its app-specific external storage, so it can be
 * pulled off a device without root) with its full stack trace. A crash on a
 * background thread is logged and that thread is allowed to end while the UI
 * keeps running. A crash on the main thread is recovered by scheduling a
 * fresh launch of [MainActivity] through the alarm service and exiting this
 * process without letting Android show its "keeps stopping" dialog.
 *
 * A tight loop of repeated crashes (more than [MAX_RESTARTS] in [WINDOW_MS])
 * hands back to the platform handler instead, so a broken build still surfaces
 * the real crash report rather than restarting forever.
 */
object CrashShield {

    private const val PREFS = "crash_shield"
    private const val KEY_COUNT = "count"
    private const val KEY_WINDOW_START = "window_start"
    private const val MAX_RESTARTS = 4
    private const val WINDOW_MS = 60_000L
    private const val RESTART_DELAY_MS = 250L
    private const val CRASH_DIR = "crash"
    private const val CRASH_LAST = "crash_last.txt"
    private const val MAX_HISTORY = 10

    @Volatile
    private var installed = false
    @Volatile
    private var handler: Thread.UncaughtExceptionHandler? = null

    fun install(context: Context) {
        val app = context.applicationContext
        // Re-install if something replaced our handler since last time.
        if (installed && Thread.getDefaultUncaughtExceptionHandler() === handler) return
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val h = Thread.UncaughtExceptionHandler { thread, throwable ->
            val mainThread = thread === Looper.getMainLooper().thread
            val text = describe(thread, throwable, app)
            persist(app, text)
            if (!mainThread) {
                // A worker crashed: keep the process and UI alive.
                return@UncaughtExceptionHandler
            }
            if (tooManyRestarts(app)) {
                previous?.uncaughtException(thread, throwable) ?: run {
                    Process.killProcess(Process.myPid())
                    Runtime.getRuntime().exit(1)
                }
                return@UncaughtExceptionHandler
            }
            val scheduled = runCatching { scheduleRelaunch(app) }.getOrDefault(false)
            if (!scheduled) {
                previous?.uncaughtException(thread, throwable)
                return@UncaughtExceptionHandler
            }
            Process.killProcess(Process.myPid())
            Runtime.getRuntime().exit(0)
        }
        handler = h
        Thread.setDefaultUncaughtExceptionHandler(h)
        installed = true
    }

    fun readLatest(context: Context): String? {
        for (root in crashRoots(context)) {
            val f = File(root, CRASH_LAST)
            if (f.exists() && f.length() > 0) {
                return runCatching { f.readText() }.getOrNull()
            }
        }
        return null
    }

    fun hasCrash(context: Context): Boolean = readLatest(context) != null

    fun clear(context: Context) {
        for (root in crashRoots(context)) {
            runCatching { File(root, CRASH_DIR).deleteRecursively() }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun describe(thread: Thread, throwable: Throwable, context: Context): String {
        val writer = StringWriter()
        PrintWriter(writer).use { out ->
            out.println("time=${Date()}")
            out.println("thread=${thread.name}")
            out.println("package=${context.packageName}")
            out.println("version=${runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()}")
            out.println("versionCode=${runCatching { context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode }.getOrNull()}")
            out.println("android=${Build.VERSION.RELEASE} (sdk ${Build.VERSION.SDK_INT})")
            out.println("device=${Build.MANUFACTURER} ${Build.MODEL}")
            out.println("abi=${Build.SUPPORTED_ABIS.joinToString()}")
            out.println("---")
            throwable.printStackTrace(out)
        }
        return writer.toString()
    }

    private fun persist(context: Context, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        for (root in crashRoots(context)) {
            runCatching {
                val dir = File(root, CRASH_DIR).apply { mkdirs() }
                // fsync so the trace survives an immediate process kill.
                FileOutputStream(File(dir, CRASH_LAST)).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                    fos.fd.sync()
                }
                // Keep a timestamped copy so repeated crashes aren't lost.
                FileOutputStream(File(dir, "crash_$stamp.txt")).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                    fos.fd.sync()
                }
                // Trim old history.
                dir.listFiles()
                    ?.filter { it.name.startsWith("crash_") && it.name != CRASH_LAST }
                    ?.sortedByDescending { it.lastModified() }
                    ?.drop(MAX_HISTORY)
                    ?.forEach { runCatching { it.delete() } }
            }
        }
    }

    private fun crashRoots(context: Context): List<File> {
        val roots = mutableListOf<File>()
        roots.add(context.filesDir)
        runCatching { context.getExternalFilesDir(null) }?.getOrNull()?.let { roots.add(it) }
        return roots
    }

    private fun tooManyRestarts(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = SystemClock.elapsedRealtime()
        val windowStart = prefs.getLong(KEY_WINDOW_START, 0L)
        val count = if (now - windowStart > WINDOW_MS || windowStart == 0L) 0 else prefs.getInt(KEY_COUNT, 0)
        if (count >= MAX_RESTARTS) return true
        prefs.edit()
            .putLong(KEY_WINDOW_START, if (windowStart == 0L || now - windowStart > WINDOW_MS) now else windowStart)
            .putInt(KEY_COUNT, count + 1)
            .apply()
        return false
    }

    private fun scheduleRelaunch(context: Context): Boolean {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        val pending = PendingIntent.getActivity(
            context,
            0x5254,
            intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return false
        alarms.set(
            AlarmManager.RTC,
            System.currentTimeMillis() + RESTART_DELAY_MS,
            pending,
        )
        return true
    }
}