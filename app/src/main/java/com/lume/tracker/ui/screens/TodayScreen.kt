package com.lume.tracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.tracker.data.HabitEntity
import com.lume.tracker.data.HabitLogEntity
import com.lume.tracker.data.LumeSettings
import com.lume.tracker.data.Sector
import com.lume.tracker.data.SleepLogEntity
import com.lume.tracker.data.TaskEntity
import com.lume.tracker.data.TransactionEntity
import com.lume.tracker.data.TxKind
import com.lume.tracker.tracking.AppAlerts
import com.lume.tracker.tracking.AppUsageInfo
import com.lume.tracker.tracking.PaymentNotificationListener
import com.lume.tracker.tracking.UsageTracker
import com.lume.tracker.ui.components.GlassProgressBar
import com.lume.tracker.ui.components.LumeScreenHeader
import com.lume.tracker.ui.components.PulseRing
import com.lume.tracker.ui.components.RealAppIcon
import com.lume.tracker.ui.components.fmtMins
import com.lume.tracker.ui.components.fmtMoney
import com.lume.tracker.ui.theme.GlassCard
import com.lume.tracker.ui.theme.LocalGlass
import com.lume.tracker.ui.theme.LumePalette
import java.time.LocalDate

@Composable
fun TodayScreen(
    settings: LumeSettings,
    hasUsagePerm: Boolean,
    hasNotifPerm: Boolean,
    appUsage: List<AppUsageInfo>,
    transactions: List<TransactionEntity>,
    habits: List<HabitEntity>,
    habitLogs: List<HabitLogEntity>,
    tasks: List<TaskEntity>,
    sleepLogs: List<SleepLogEntity>,
    onJumpTab: (Int) -> Unit,
    onOpenSettings: () -> Unit
) {
    val g = LocalGlass.current
    val context = LocalContext.current
    val today = LocalDate.now().toString()
    val startOfDayMs = LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    val totalMins = appUsage.sumOf { it.minutes }
    val topApp = appUsage.firstOrNull()
    val todaySpend = transactions
        .filter { it.timestampMs >= startOfDayMs }
        .sumOf {
            when (it.kind) {
                TxKind.SELF_TRANSFER -> if (settings.excludeTransfers) 0.0 else it.amount
                TxKind.REFUND -> -it.amount
                else -> it.amount
            }
        }.coerceAtLeast(0.0)
    val totalBudget = Sector.entries.sumOf { it.defaultBudgetInr }
    val monthSpend = transactions.sumOf {
        when (it.kind) {
            TxKind.SELF_TRANSFER -> if (settings.excludeTransfers) 0.0 else it.amount
            TxKind.REFUND -> -it.amount
            else -> it.amount
        }
    }.coerceAtLeast(0.0)

    val habitsDone = habits.count { h -> habitLogs.any { it.habitId == h.id && it.dateKey == today && it.completed } }
    val tasksDone = tasks.count { it.completed }
    val latestSleep = sleepLogs.firstOrNull()
    val sleepHours = (latestSleep?.totalMinutes ?: 444) / 60f

    val screenScore = (100 - ((totalMins - 150).coerceAtLeast(0) * 0.25f)).coerceIn(0f, 100f)
    val habitScore = if (habits.isEmpty()) 100f else (habitsDone.toFloat() / habits.size) * 100f
    val taskScore = if (tasks.isEmpty()) 100f else (tasksDone.toFloat() / tasks.size) * 100f
    val sleepScore = (sleepHours / 8f * 100f).coerceIn(0f, 100f)
    val pulse = (screenScore * 0.2f + habitScore * 0.3f + taskScore * 0.25f + sleepScore * 0.25f).toInt()

    val latestExp = transactions.firstOrNull { it.kind == TxKind.EXPENSE }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            LumeScreenHeader(
                eyebrow = AppAlerts.greeting(settings.userName),
                title = "Lume",
                onOpenSettings = onOpenSettings,
                trailing = {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(g.glassFill)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (hasUsagePerm && hasNotifPerm) LumePalette.MyrtleGreen else LumePalette.PeachCrayola)
                        )
                        Text(
                            if (hasUsagePerm && hasNotifPerm) "Auto-sync" else "Setup",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = g.text
                        )
                    }
                }
            )
        }

        // First-run permission helper banner
        if (!hasUsagePerm || !hasNotifPerm) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Enable Automatic Tracking", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = g.text)
                        Text("Grant permissions once — everything stays 100% on your phone.", fontSize = 12.sp, color = g.muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!hasUsagePerm) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(LumePalette.MyrtleGreen)
                                        .clickable { UsageTracker.openUsageAccessSettings(context) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text("Usage Access", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = g.text)
                                }
                            }
                            if (!hasNotifPerm) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(LumePalette.PeachCrayola)
                                        .clickable { PaymentNotificationListener.openSettings(context) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text("Payment Alerts", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LumePalette.DarkJungleGreen)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Hero Daily Pulse card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), strong = true, cornerRadius = 26.dp) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    PulseRing(score = pulse)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Balanced rhythm today", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = g.text)
                        Text(
                            "$habitsDone/${habits.size} habits · $tasksDone/${tasks.size} tasks · ${fmtMoney(settings.currency, monthSpend, true)} spent this month.",
                            fontSize = 12.sp,
                            color = g.muted,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        }

        // 2x2 Bento Quick Jump Cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    GlassCard(
                        modifier = Modifier.weight(1f).clickable { onJumpTab(1) },
                        cornerRadius = 22.dp
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text("Screen Time", fontSize = 12.sp, color = g.muted)
                                if (topApp != null) RealAppIcon(topApp.icon, topApp.label, size = 22.dp)
                            }
                            Text(if (hasUsagePerm) fmtMins(totalMins) else "Tap to enable", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = g.text)
                            GlassProgressBar(totalMins / 360f, LumePalette.MyrtleGreen)
                            Text(topApp?.let { "Top: ${it.label}" } ?: "Live app tracker", fontSize = 11.sp, color = g.subtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    GlassCard(
                        modifier = Modifier.weight(1f).clickable { onJumpTab(2) },
                        cornerRadius = 22.dp
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text("Spent Today", fontSize = 12.sp, color = g.muted)
                                Box(
                                    modifier = Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(LumePalette.PeachCrayola.copy(alpha = 0.28f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(settings.currency, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = g.accent)
                                }
                            }
                            Text(fmtMoney(settings.currency, todaySpend), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = g.text)
                            GlassProgressBar((monthSpend / totalBudget).toFloat(), LumePalette.PeachCrayola)
                            Text("${((monthSpend / totalBudget) * 100).toInt()}% of budget", fontSize = 11.sp, color = g.subtle)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    GlassCard(
                        modifier = Modifier.weight(1f).clickable { onJumpTab(3) },
                        cornerRadius = 22.dp
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Sleep", fontSize = 12.sp, color = g.muted)
                            Text(fmtMins(latestSleep?.totalMinutes ?: 444), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = g.text)
                            Text("$habitsDone/${habits.size} habits · Q ${latestSleep?.qualityScore ?: 88}", fontSize = 11.sp, color = g.subtle)
                        }
                    }

                    GlassCard(
                        modifier = Modifier.weight(1f).clickable { onJumpTab(4) },
                        cornerRadius = 22.dp
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("To-Do", fontSize = 12.sp, color = g.muted)
                            Text("$tasksDone/${tasks.size} Done", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = g.text)
                            Text(
                                tasks.firstOrNull { !it.completed }?.title ?: "All caught up!",
                                fontSize = 11.sp,
                                color = g.subtle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Recent auto-captured timeline
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("RECENT AUTO-CAPTURED", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = g.muted)
                        Text("View all", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = g.accent, modifier = Modifier.clickable { onJumpTab(2) })
                    }

                    if (latestExp != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(LumePalette.sectorColor(latestExp.sector)))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(latestExp.merchant, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = g.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${latestExp.source} · ${latestExp.sector}", fontSize = 11.sp, color = g.subtle)
                            }
                            Text("-${fmtMoney(settings.currency, latestExp.amount)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = g.text)
                        }
                        HorizontalDivider(color = g.divider)
                    } else {
                        Text("Payments you make via UPI/Card/Bank SMS will appear here automatically.", fontSize = 12.sp, color = g.subtle)
                        HorizontalDivider(color = g.divider)
                    }

                    val overApp = appUsage.firstOrNull { it.minutes > it.limitMinutes }
                    if (overApp != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RealAppIcon(overApp.icon, overApp.label, size = 22.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${overApp.label} over daily limit", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = g.text)
                                Text("${fmtMins(overApp.minutes)} / ${fmtMins(overApp.limitMinutes)}", fontSize = 11.sp, color = g.subtle)
                            }
                            Text("Review", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LumePalette.RedPigment, modifier = Modifier.clickable { onJumpTab(1) })
                        }
                        HorizontalDivider(color = g.divider)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(LumePalette.Wintergreen))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Sleep log ready", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = g.text)
                            Text(latestSleep?.source ?: "Baseline", fontSize = 11.sp, color = g.subtle)
                        }
                        Text(fmtMins(latestSleep?.totalMinutes ?: 444), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = g.text)
                    }
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}
