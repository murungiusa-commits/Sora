package com.music.bitchord

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

/**
 * Last line of defence against an unexpected exception taking the whole app
 * down mid-use.
 *
 * Every uncaught exception is written to `files/crash_last.txt` with its full
 * stack trace. A crash on a background thread is logged and that thread is
 * allowed to end while the UI keeps running. A crash on the main thread is
 * recovered by scheduling a fresh launch of [MainActivity] through the alarm
 * service and exiting this process without letting Android show its "keeps
 * stopping" dialog.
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

    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val mainThread = thread === Looper.getMainLooper().thread
            val text = describe(thread, throwable)
            runCatching { persist(app, text) }
            if (!mainThread) {
                // A worker crashed: keep the process and UI alive.
                return@setDefaultUncaughtExceptionHandler
            }
            if (tooManyRestarts(app)) {
                previous?.uncaughtException(thread, throwable) ?: run {
                    Process.killProcess(Process.myPid())
                    Runtime.getRuntime().exit(1)
                }
                return@setDefaultUncaughtExceptionHandler
            }
            val scheduled = runCatching { scheduleRelaunch(app) }.getOrDefault(false)
            if (!scheduled) {
                previous?.uncaughtException(thread, throwable)
                return@setDefaultUncaughtExceptionHandler
            }
            android.os.Process.killProcess(android.os.Process.myPid())
            Runtime.getRuntime().exit(0)
        }
    }

    private fun describe(thread: Thread, throwable: Throwable): String {
        val writer = StringWriter()
        PrintWriter(writer).use { out ->
            out.println("time=${Date()}")
            out.println("thread=${thread.name}")
            throwable.printStackTrace(out)
        }
        return writer.toString()
    }

    private fun persist(context: Context, text: String) {
        val dir = File(context.filesDir, "crash").apply { mkdirs() }
        File(dir, "crash_last.txt").writeText(text)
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
