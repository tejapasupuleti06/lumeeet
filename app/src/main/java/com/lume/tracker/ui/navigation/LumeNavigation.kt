package com.lume.tracker.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.tracker.R
import com.lume.tracker.ui.screens.HabitsScreen
import com.lume.tracker.ui.screens.ScreenTimeScreen
import com.lume.tracker.ui.screens.SettingsSheet
import com.lume.tracker.ui.screens.SpendScreen
import com.lume.tracker.ui.screens.TasksScreen
import com.lume.tracker.ui.screens.TodayScreen
import com.lume.tracker.ui.theme.GlassBackdrop
import com.lume.tracker.ui.theme.LocalGlass
import com.lume.tracker.ui.theme.LumePalette
import com.lume.tracker.ui.theme.LumeTheme
import com.lume.tracker.viewmodel.LumeViewModel
import kotlinx.coroutines.delay

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
fun LumeRoot(
    vm: LumeViewModel,
    onRequestBiometric: () -> Unit
) {
    val settings by vm.settings.collectAsState()
    val transactions by vm.transactions.collectAsState()
    val rules by vm.rules.collectAsState()
    val habits by vm.habits.collectAsState()
    val habitLogs by vm.habitLogs.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val sleepLogs by vm.sleepLogs.collectAsState()
    val appUsage by vm.appUsage.collectAsState()
    val hasUsagePerm by vm.hasUsagePerm.collectAsState()
    val hasNotifPerm by vm.hasNotifPerm.collectAsState()
    val usageDaysBack by vm.usageDaysBack.collectAsState()
    val toast by vm.toast.collectAsState()
    val isLocked by vm.isLocked.collectAsState()

    var currentTab by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }

    val tabs = remember {
        listOf(
            NavTab("Today", Icons.Outlined.Home),
            NavTab("Apps", Icons.Outlined.PhoneAndroid),
            NavTab("Spend", Icons.Outlined.CreditCard),
            NavTab("Habits", Icons.Outlined.DarkMode),
            NavTab("To-Do", Icons.Outlined.CheckBox)
        )
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(3600)
            vm.dismissToast()
        }
    }

    LumeTheme(darkGlass = settings.darkGlass, glassAlpha = settings.glassAlpha) {
        val g = LocalGlass.current
        val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val botPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        GlassBackdrop {
            if (isLocked) {
                // Minimal Frosted-Glass Lock Overlay
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.lume_icon),
                        contentDescription = "Lume",
                        modifier = Modifier.size(84.dp).clip(RoundedCornerShape(22.dp))
                    )
                    Text("Lume Locked", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = g.text, modifier = Modifier.padding(top = 18.dp))
                    Text("Verify your identity to view your private records.", fontSize = 13.sp, color = g.muted, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
                    Button(
                        onClick = onRequestBiometric,
                        colors = ButtonDefaults.buttonColors(containerColor = LumePalette.MyrtleGreen),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = Color.White, modifier = Modifier.padding(end = 8.dp))
                        Text("Unlock with Fingerprint", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize().padding(top = topPad)) {
                    when (currentTab) {
                        0 -> TodayScreen(
                            settings = settings,
                            hasUsagePerm = hasUsagePerm,
                            hasNotifPerm = hasNotifPerm,
                            appUsage = appUsage,
                            transactions = transactions,
                            habits = habits,
                            habitLogs = habitLogs,
                            tasks = tasks,
                            sleepLogs = sleepLogs,
                            onJumpTab = { currentTab = it },
                            onOpenSettings = { showSettings = true }
                        )
                        1 -> ScreenTimeScreen(
                            hasUsagePerm = hasUsagePerm,
                            appUsage = appUsage,
                            daysBack = usageDaysBack,
                            cooldownEnabled = settings.cooldownEnabled,
                            onChangeRange = { vm.refreshUsage(it) },
                            onAddLimit = { pkg, base, extra -> vm.addAppLimitMinutes(pkg, base, extra) },
                            onOpenSettings = { showSettings = true }
                        )
                        2 -> SpendScreen(
                            settings = settings,
                            transactions = transactions,
                            onUpdateSector = { tx, sec -> vm.updateTransactionSectorAndLearn(tx, sec) },
                            onUpdateKind = { tx, kind -> vm.updateTransactionKind(tx, kind) },
                            onToggleRecurring = { tx -> vm.toggleTransactionRecurring(tx) },
                            onOpenSettings = { showSettings = true }
                        )
                        3 -> HabitsScreen(
                            habits = habits,
                            habitLogs = habitLogs,
                            sleepLogs = sleepLogs,
                            onToggleHabit = { vm.toggleHabitToday(it) },
                            onAddHabit = { vm.addHabit(it) },
                            onUpdateSleep = { vm.updateTodaySleep(it) },
                            onOpenSettings = { showSettings = true }
                        )
                        else -> TasksScreen(
                            tasks = tasks,
                            onAddTask = { title, cat -> vm.addTask(title, cat) },
                            onToggleTask = { vm.toggleTask(it) },
                            onDeleteTask = { vm.deleteTask(it) },
                            onOpenSettings = { showSettings = true }
                        )
                    }

                    // Toast Notification Banner
                    AnimatedVisibility(
                        visible = toast != null,
                        enter = slideInVertically { -it } + fadeIn(),
                        exit = slideOutVertically { -it } + fadeOut(),
                        modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        toast?.let { t ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(g.sheetFill)
                                    .border(1.dp, g.glassBorder, RoundedCornerShape(18.dp))
                                    .clickable { vm.dismissToast() }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    Modifier.size(9.dp).clip(CircleShape)
                                        .background(if (t.isWarning) LumePalette.RedPigment else LumePalette.MyrtleGreen)
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(t.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = g.text)
                                    Text(t.subtitle, fontSize = 11.sp, color = g.muted)
                                }
                            }
                        }
                    }

                    // Floating Frosted-Glass Bottom Dock
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = botPad + 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(26.dp))
                                .background(g.dockFill)
                                .border(1.dp, g.glassBorder, RoundedCornerShape(26.dp))
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            tabs.forEachIndexed { idx, tab ->
                                val active = currentTab == idx
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(if (active) g.activePillFill else Color.Transparent)
                                        .then(
                                            if (active) Modifier.border(1.dp, g.activePillBorder, RoundedCornerShape(20.dp))
                                            else Modifier
                                        )
                                        .clickable { currentTab = idx }
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (active) g.accent else g.muted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = tab.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (active) g.accent else g.muted
                                    )
                                }
                            }
                        }
                    }
                }

                if (showSettings) {
                    SettingsSheet(
                        settings = settings,
                        hasUsagePerm = hasUsagePerm,
                        hasNotifPerm = hasNotifPerm,
                        ruleCount = rules.size,
                        onDismiss = { showSettings = false },
                        onSaveName = { vm.setUserName(it) },
                        onToggleAppAlerts = { vm.setAppAlertsEnabled(it) },
                        onSendTestAlert = { vm.sendTestAppAlert() },
                        onToggleDark = { vm.setDarkGlass(it) },
                        onChangeAlpha = { vm.setGlassAlpha(it) },
                        onChangeCurrency = { vm.setCurrency(it) },
                        onToggleTransfers = { vm.setExcludeTransfers(it) },
                        onToggleDedup = { vm.setDedupEnabled(it) },
                        onToggleCooldown = { vm.setCooldownEnabled(it) },
                        onToggleAppLock = { vm.setAppLockEnabled(it) },
                        onLockNow = { vm.lockNow() },
                        onTestPayment = { m, a, k, s, r -> vm.simulatePayment(m, a, k, s, r) },
                        onExportCsv = { vm.exportCsv() },
                        onExportJson = { vm.exportJson() }
                    )
                }
            }
        }
    }
}
