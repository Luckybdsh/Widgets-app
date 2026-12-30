package com.widgets.app

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tiny on-device crash reporter.
 *
 * The default uncaught-exception handler writes the stack trace to
 * `filesDir/last_crash.txt` before the process dies, and [MainActivity] shows
 * that report the next time the app is opened, with a button to copy it.
 * This is what makes "the app just closes" debuggable without logcat.
 */
object CrashLogger {

    private const val FILE_NAME = "last_crash.txt"

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                save(appContext, throwable, thread.name)
            } catch (_: Throwable) {
                // Never mask the original crash.
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** Stores a caught exception so it can be shown on the next launch. */
    fun save(context: Context, throwable: Throwable, threadName: String = Thread.currentThread().name) {
        val stack = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString()
        val report = buildString {
            append("Time: ")
            append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
            append('\n')
            append("Thread: ").append(threadName).append('\n')
            append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            append(" · Android ").append(Build.VERSION.RELEASE)
            append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
            append("Version: ").append(BuildConfig.VERSION_NAME).append('\n')
            append('\n')
            append(stack)
        }
        File(context.filesDir, FILE_NAME).writeText(report)
    }

    /** Returns the pending report (and clears it), or null when there is none. */
    fun takeLastCrash(context: Context): String? {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return null
            val text = file.readText()
            file.delete()
            if (text.isBlank()) null else text
        } catch (_: Throwable) {
            null
        }
    }
}
