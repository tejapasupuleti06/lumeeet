package com.lume.tracker

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import com.lume.tracker.data.LumeDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.PrintWriter
import java.io.StringWriter

class LumeApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        runCatching { createNotificationChannel() }
        appScope.launch {
            runCatching {
                val db = LumeDatabase.get(this@LumeApp)
                LumeDatabase.seedIfNeeded(db)
            }.onFailure { recordThrowable(this@LumeApp, it) }
        }
    }

    private fun installCrashRecorder() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                recordThrowable(this, throwable)
                val prefs = getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                val alreadyShown = prefs.getBoolean(KEY_LAUNCHING_CRASH_SCREEN, false)
                if (!alreadyShown) {
                    prefs.edit().putBoolean(KEY_LAUNCHING_CRASH_SCREEN, true).commit()
                    val intent = Intent(this, CrashActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                    startActivity(intent)
                    android.os.Process.killProcess(android.os.Process.myPid())
                    return@setDefaultUncaughtExceptionHandler
                }
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val reviews = NotificationChannel(
            CHANNEL_REVIEWS,
            "Auto-Logged Payments",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Silent 1-tap review notification after capturing a payment"
        }
        val alerts = NotificationChannel(
            CHANNEL_APP_ALERTS,
            "App Usage & Daily Greetings",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Personalized app limit nudges and evening wrap-up summaries"
        }
        nm.createNotificationChannel(reviews)
        nm.createNotificationChannel(alerts)
    }

    companion object {
        const val CHANNEL_REVIEWS = "lume_payment_reviews"
        const val CHANNEL_APP_ALERTS = "lume_app_alerts"
        const val CRASH_PREFS = "lume_crash_prefs"
        const val KEY_LAST_CRASH = "last_crash"
        const val KEY_LAUNCHING_CRASH_SCREEN = "launching_crash_screen"

        fun recordThrowable(context: Context, throwable: Throwable) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val trace = sw.toString().take(6000)
            context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_CRASH, trace)
                .commit()
        }

        fun getLastCrash(context: Context): String? =
            context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_LAST_CRASH, null)

        fun clearCrash(context: Context) {
            context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAST_CRASH)
                .putBoolean(KEY_LAUNCHING_CRASH_SCREEN, false)
                .apply()
        }
    }
}
