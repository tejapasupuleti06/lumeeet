package com.lume.tracker.tracking

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import java.util.Calendar

data class AppUsageInfo(
    val packageName: String,
    val label: String,
    val category: String,
    val minutes: Int,
    val icon: Drawable?,
    val limitMinutes: Int
)

object UsageTracker {

    fun hasUsagePermission(context: Context): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return@runCatching false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun openUsageAccessSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    /**
     * Exact foreground screen-time calculation matching Google Digital Wellbeing.
     *
     * Why NOT queryAndAggregateUsageStats?
     * Android's pre-aggregated daily buckets overlap yesterday's UTC/rolling 24h window,
     * which inflates today's totals with hours from yesterday.
     *
     * Instead, we walk raw UsageEvents from (startMs - lookback) -> endMs, track exact
     * RESUMED -> PAUSED/STOPPED foreground sessions, pause on SCREEN_NON_INTERACTIVE /
     * KEYGUARD_SHOWN, and clamp every interval strictly inside [startMs, endMs].
     */
    fun queryAppUsage(
        context: Context,
        daysBack: Int,
        limits: Map<String, Int>
    ): List<AppUsageInfo> = runCatching {
        if (!hasUsagePermission(context)) return@runCatching emptyList()

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return@runCatching emptyList()
        val pm = context.packageManager

        val cal = Calendar.getInstance()
        val endMs = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (daysBack > 1) {
            cal.add(Calendar.DAY_OF_YEAR, -(daysBack - 1))
        }
        val startMs = cal.timeInMillis

        // Look back 4 hours to catch an app opened just before midnight, then clamp to startMs
        val queryStartMs = (startMs - 4L * 60L * 60L * 1000L).coerceAtLeast(0L)
        val events = runCatching { usm.queryEvents(queryStartMs, endMs) }.getOrNull()
            ?: return@runCatching emptyList()

        val totalMsByPkg = HashMap<String, Long>()
        // Track currently resumed package and timestamp of session start
        var activePkg: String? = null
        var activeStartMs = 0L

        // Track multi-activity transitions inside the same app cleanly
        val resumedEvents = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setOf(UsageEvents.Event.ACTIVITY_RESUMED)
        } else {
            @Suppress("DEPRECATION")
            setOf(UsageEvents.Event.MOVE_TO_FOREGROUND)
        }
        val pausedEvents = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setOf(UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED)
        } else {
            @Suppress("DEPRECATION")
            setOf(UsageEvents.Event.MOVE_TO_BACKGROUND)
        }

        // System-wide events that end screen-on foreground usage (matches Digital Wellbeing)
        val stopEvents = buildSet {
            add(UsageEvents.Event.SCREEN_NON_INTERACTIVE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add(UsageEvents.Event.KEYGUARD_SHOWN)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(UsageEvents.Event.DEVICE_SHUTDOWN)
            }
        }

        // Per-class resumed state helps avoid double-counting or prematurely closing when navigating inside an app
        var activeClass: String? = null

        fun addClampedSession(pkg: String, fromMs: Long, toMs: Long) {
            val clampedStart = maxOf(fromMs, startMs)
            val clampedEnd = minOf(toMs, endMs)
            if (clampedEnd > clampedStart) {
                val delta = clampedEnd - clampedStart
                // Guard against corrupt giant single sessions (> 12h without pause event)
                val safeDelta = delta.coerceAtMost(12L * 60L * 60L * 1000L)
                totalMsByPkg[pkg] = (totalMsByPkg[pkg] ?: 0L) + safeDelta
            }
        }

        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val ts = event.timeStamp
            val pkg = event.packageName
            val cls = event.className
            val type = event.eventType

            when {
                type in resumedEvents && !pkg.isNullOrBlank() -> {
                    if (activePkg != null && activePkg != pkg) {
                        addClampedSession(activePkg!!, activeStartMs, ts)
                        activePkg = pkg
                        activeClass = cls
                        activeStartMs = ts
                    } else if (activePkg == null) {
                        activePkg = pkg
                        activeClass = cls
                        activeStartMs = ts
                    } else {
                        // Same package, transitioned to a new activity inside the app
                        activeClass = cls
                    }
                }

                type in pausedEvents && !pkg.isNullOrBlank() -> {
                    if (activePkg == pkg && (activeClass == null || cls == null || activeClass == cls)) {
                        addClampedSession(pkg, activeStartMs, ts)
                        activePkg = null
                        activeClass = null
                        activeStartMs = 0L
                    }
                }

                type in stopEvents -> {
                    if (activePkg != null) {
                        addClampedSession(activePkg!!, activeStartMs, ts)
                        activePkg = null
                        activeClass = null
                        activeStartMs = 0L
                    }
                }
            }
        }

        // If an app is still in foreground right now and screen is interactive, close session at endMs
        val pmPower = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (activePkg != null && (pmPower?.isInteractive != false)) {
            addClampedSession(activePkg!!, activeStartMs, endMs)
        }

        // Exclude default launcher (Digital Wellbeing doesn't count home screen as an app)
        val launcherPkgs = runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.queryIntentActivities(homeIntent, 0).mapNotNull { it.activityInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())

        val defaultLimits = mapOf(
            "com.instagram.android" to 60,
            "com.google.android.youtube" to 75,
            "com.whatsapp" to 90,
            "com.android.chrome" to 60
        )

        totalMsByPkg.entries
            .filter { (pkg, ms) ->
                pkg != context.packageName &&
                    pkg !in launcherPkgs &&
                    pkg != "com.android.systemui" &&
                    ms >= 60_000L
            }
            .mapNotNull { (pkg, ms) ->
                val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
                if (runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() == null) return@mapNotNull null

                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
                val icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
                val mins = (ms / 60_000L).toInt()
                val cat = classifyCategory(pkg, appInfo)
                val baseLimit = limits[pkg] ?: defaultLimits[pkg] ?: 120
                val scaledLimit = if (daysBack <= 1) baseLimit else baseLimit * daysBack

                AppUsageInfo(
                    packageName = pkg,
                    label = label,
                    category = cat,
                    minutes = mins,
                    icon = icon,
                    limitMinutes = scaledLimit
                )
            }
            .sortedByDescending { it.minutes }
    }.getOrDefault(emptyList())

    private fun classifyCategory(pkg: String, info: ApplicationInfo): String {
        val lower = pkg.lowercase()
        return when {
            lower.contains("instagram") || lower.contains("whatsapp") || lower.contains("snapchat") ||
                lower.contains("telegram") || lower.contains("twitter") || lower.contains("facebook") ||
                lower.contains("reddit") || lower.contains("discord") -> "Social"
            lower.contains("youtube") || lower.contains("netflix") || lower.contains("spotify") ||
                lower.contains("hotstar") || lower.contains("primevideo") || lower.contains("music") -> "Media"
            lower.contains("slack") || lower.contains("teams") || lower.contains("gmail") ||
                lower.contains("docs") || lower.contains("chrome") || lower.contains("notion") ||
                lower.contains("office") || lower.contains("zoom") -> "Work"
            info.category == ApplicationInfo.CATEGORY_SOCIAL -> "Social"
            info.category == ApplicationInfo.CATEGORY_VIDEO || info.category == ApplicationInfo.CATEGORY_AUDIO -> "Media"
            info.category == ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Work"
            else -> "Utility"
        }
    }
}
