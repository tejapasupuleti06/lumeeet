package com.lume.tracker.tracking

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.lume.tracker.LumeApp
import com.lume.tracker.MainActivity
import com.lume.tracker.R
import com.lume.tracker.data.LumeDatabase
import com.lume.tracker.data.LumePrefs
import com.lume.tracker.data.TxKind
import com.lume.tracker.ui.components.fmtMins
import com.lume.tracker.ui.components.fmtMoney
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Calendar

object AppAlerts {
    private const val PREFS = "lume_app_alerts_prefs"
    private const val DIGEST_REQ_CODE = 9001

    /**
     * Returns time-appropriate greeting personalized with userName when set.
     * e.g. "Good morning, Teja", "Good afternoon, Teja", "Good evening, Teja".
     */
    fun greeting(userName: String): String {
        val hour = LocalTime.now().hour
        val base = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..20 -> "Good evening"
            else -> "Good night"
        }
        val clean = userName.trim()
        return if (clean.isNotEmpty()) "$base, $clean" else base
    }

    /**
     * Sends a notification once per app per day when an app crosses its daily limit.
     */
    fun checkAndNotifyAppLimits(
        context: Context,
        usage: List<AppUsageInfo>,
        userName: String,
        enabled: Boolean
    ) {
        if (!enabled) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val todayKey = LocalDate.now().toString()
        val greet = greeting(userName)

        usage.filter { it.minutes > it.limitMinutes }.forEach { app ->
            val sentKey = "limit_${todayKey}_${app.packageName}"
            if (prefs.getBoolean(sentKey, false)) return@forEach

            val title = "$greet · ${app.label} limit reached"
            val body = "You've used ${app.label} for ${fmtMins(app.minutes)} today (limit ${fmtMins(app.limitMinutes)})."
            val notifId = ("limit_" + app.packageName).hashCode()

            postNotification(context, nm, notifId, title, body)
            prefs.edit().putBoolean(sentKey, true).apply()
        }
    }

    fun sendTestNotification(context: Context, userName: String, topApp: AppUsageInfo?) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val greet = greeting(userName)
        val title = if (topApp != null) "$greet · ${topApp.label} update" else greet
        val body = if (topApp != null) {
            "You've used ${topApp.label} for ${fmtMins(topApp.minutes)} today. Lume is watching your limits quietly."
        } else {
            "App-based notifications are active! You'll get gentle nudges when apps cross limits."
        }
        postNotification(context, nm, 7770, title, body)
    }

    fun postNotification(
        context: Context,
        nm: NotificationManager,
        id: Int,
        title: String,
        body: String
    ) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, LumeApp.CHANNEL_APP_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(id, notif) }
    }

    /**
     * Schedules a gentle daily 9:00 PM summary check-in (uses inexact alarm — zero extra permissions).
     */
    fun scheduleDailyDigest(context: Context, enabled: Boolean) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, DailyDigestReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            DIGEST_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!enabled) {
            am.cancel(pi)
            return
        }
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 21)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        runCatching {
            am.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                cal.timeInMillis,
                AlarmManager.INTERVAL_DAY,
                pi
            )
        }
    }
}

class DailyDigestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = LumePrefs(context).current()
                if (!settings.appAlertsEnabled) return@launch

                val db = LumeDatabase.get(context)
                val limits = db.dao().getAllAppLimits().associate { it.packageName to it.limitMinutes }
                val usage = UsageTracker.queryAppUsage(context, 1, limits)
                val totalMins = usage.sumOf { it.minutes }
                val topApp = usage.firstOrNull()

                val startOfDayMs = LocalDate.now()
                    .atStartOfDay(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
                val spentToday = db.dao().getAllTransactions()
                    .filter { it.timestampMs >= startOfDayMs }
                    .sumOf {
                        when (it.kind) {
                            TxKind.SELF_TRANSFER -> if (settings.excludeTransfers) 0.0 else it.amount
                            TxKind.REFUND -> -it.amount
                            else -> it.amount
                        }
                    }.coerceAtLeast(0.0)

                val tasksLeft = db.dao().getAllTasks().count { !it.completed }
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return@launch

                val title = "${AppAlerts.greeting(settings.userName)} · Daily wrap-up"
                val topText = topApp?.let { " (top: ${it.label} ${fmtMins(it.minutes)})" }.orEmpty()
                val body = "Screen time: ${fmtMins(totalMins)}$topText · Spent: ${fmtMoney(settings.currency, spentToday)} · Tasks left: $tasksLeft."
                AppAlerts.postNotification(context, nm, 9001, title, body)
            } catch (_: Throwable) {
                // Keep receiver silent if OEM restricts background query
            } finally {
                pending.finish()
            }
        }
    }
}
