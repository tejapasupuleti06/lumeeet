package com.lume.tracker.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lume.tracker.data.AppLimitEntity
import com.lume.tracker.data.HabitEntity
import com.lume.tracker.data.HabitLogEntity
import com.lume.tracker.data.LumeDatabase
import com.lume.tracker.data.LumeExport
import com.lume.tracker.data.LumePrefs
import com.lume.tracker.data.LumeSettings
import com.lume.tracker.data.MerchantRuleEntity
import com.lume.tracker.data.SleepLogEntity
import com.lume.tracker.data.TaskEntity
import com.lume.tracker.data.TransactionEntity
import com.lume.tracker.data.TxKind
import com.lume.tracker.tracking.AppAlerts
import com.lume.tracker.tracking.AppUsageInfo
import com.lume.tracker.tracking.PaymentNotificationListener
import com.lume.tracker.tracking.PaymentParser
import com.lume.tracker.tracking.UsageTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToLong

data class ToastMessage(
    val title: String,
    val subtitle: String,
    val isWarning: Boolean = false
)

class LumeViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val dao = LumeDatabase.get(context).dao()
    private val prefs = LumePrefs(context)

    val settings: StateFlow<LumeSettings> = prefs.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LumeSettings())

    val transactions: StateFlow<List<TransactionEntity>> = dao.observeTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rules: StateFlow<List<MerchantRuleEntity>> = dao.observeRules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val habits: StateFlow<List<HabitEntity>> = dao.observeHabits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val sevenDaysAgo = LocalDate.now().minusDays(6).toString()
    val habitLogs: StateFlow<List<HabitLogEntity>> = dao.observeHabitLogsSince(sevenDaysAgo)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<TaskEntity>> = dao.observeTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sleepLogs: StateFlow<List<SleepLogEntity>> = dao.observeRecentSleep()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val appLimits: StateFlow<List<AppLimitEntity>> = dao.observeAppLimits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _appUsage = MutableStateFlow<List<AppUsageInfo>>(emptyList())
    val appUsage: StateFlow<List<AppUsageInfo>> = _appUsage.asStateFlow()

    private val _hasUsagePerm = MutableStateFlow(UsageTracker.hasUsagePermission(context))
    val hasUsagePerm: StateFlow<Boolean> = _hasUsagePerm.asStateFlow()

    private val _hasNotifPerm = MutableStateFlow(PaymentNotificationListener.isEnabled(context))
    val hasNotifPerm: StateFlow<Boolean> = _hasNotifPerm.asStateFlow()

    private val _usageDaysBack = MutableStateFlow(1)
    val usageDaysBack: StateFlow<Int> = _usageDaysBack.asStateFlow()

    private val _toast = MutableStateFlow<ToastMessage?>(null)
    val toast: StateFlow<ToastMessage?> = _toast.asStateFlow()

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching {
                val s = prefs.current()
                if (s.appLockEnabled) _isLocked.value = true
                AppAlerts.scheduleDailyDigest(context, s.appAlertsEnabled)
            }
            refreshSystemState()
        }
    }

    fun refreshSystemState() {
        _hasUsagePerm.value = UsageTracker.hasUsagePermission(context)
        _hasNotifPerm.value = PaymentNotificationListener.isEnabled(context)
        if (_hasUsagePerm.value) {
            refreshUsage(_usageDaysBack.value)
        }
    }

    fun refreshUsage(daysBack: Int) {
        _usageDaysBack.value = daysBack
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val limitsMap = dao.getAllAppLimits().associate { it.packageName to it.limitMinutes }
                val list = UsageTracker.queryAppUsage(context, daysBack, limitsMap)
                _appUsage.value = list
                if (daysBack == 1) {
                    val s = prefs.current()
                    AppAlerts.checkAndNotifyAppLimits(context, list, s.userName, s.appAlertsEnabled)
                }
            }
        }
    }

    fun addAppLimitMinutes(packageName: String, currentBaseLimit: Int, extraMinutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertAppLimit(AppLimitEntity(packageName, currentBaseLimit + extraMinutes))
            refreshUsage(_usageDaysBack.value)
            showToast("+$extraMinutes min added", "Updated daily limit")
        }
    }

    fun unlock() { _isLocked.value = false }
    fun lockNow() { _isLocked.value = true }

    fun dismissToast() { _toast.value = null }
    private fun showToast(title: String, subtitle: String, isWarning: Boolean = false) {
        _toast.value = ToastMessage(title, subtitle, isWarning)
    }

    // Settings updates
    fun setUserName(v: String) = viewModelScope.launch {
        prefs.setUserName(v)
        showToast("Saved", "Hello, ${v.trim().ifEmpty { "there" }}!")
    }
    fun setAppAlertsEnabled(v: Boolean) = viewModelScope.launch {
        prefs.setAppAlertsEnabled(v)
        AppAlerts.scheduleDailyDigest(context, v)
    }
    fun sendTestAppAlert() = viewModelScope.launch {
        val s = prefs.current()
        AppAlerts.sendTestNotification(context, s.userName, _appUsage.value.firstOrNull())
        showToast("Notification sent", "Check your notification shade")
    }
    fun setDarkGlass(v: Boolean) = viewModelScope.launch { prefs.setDarkGlass(v) }
    fun setGlassBlur(v: Float) = viewModelScope.launch { prefs.setGlassBlur(v) }
    fun setGlassAlpha(v: Float) = viewModelScope.launch { prefs.setGlassAlpha(v) }
    fun setCurrency(v: String) = viewModelScope.launch { prefs.setCurrency(v) }
    fun setExcludeTransfers(v: Boolean) = viewModelScope.launch { prefs.setExcludeTransfers(v) }
    fun setDedupEnabled(v: Boolean) = viewModelScope.launch { prefs.setDedupEnabled(v) }
    fun setCooldownEnabled(v: Boolean) = viewModelScope.launch { prefs.setCooldownEnabled(v) }
    fun setAppLockEnabled(v: Boolean) = viewModelScope.launch { prefs.setAppLockEnabled(v) }

    // Transactions
    fun simulatePayment(merchant: String, amount: Double, kind: String, source: String, recurring: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val bucket = now / 300_000L
            val fp = "${merchant.lowercase().replace(Regex("[^a-z0-9]"), "").take(12)}_${amount.roundToLong()}_${kind}_$bucket"

            if (settings.value.dedupEnabled && dao.countByFingerprint(fp) > 0) {
                showToast("Duplicate skipped", "$merchant already logged", isWarning = true)
                return@launch
            }

            val sector = PaymentParser.classifySector(merchant, merchant.lowercase(), rules.value)
            dao.insertTransaction(
                TransactionEntity(
                    timestampMs = now,
                    merchant = merchant.trim(),
                    amount = amount,
                    sector = sector,
                    source = source,
                    kind = kind,
                    recurring = recurring,
                    fingerprint = fp
                )
            )
            val label = if (kind == TxKind.SELF_TRANSFER) "Excluded transfer" else "Auto-tagged → $sector"
            showToast("$merchant · ${settings.value.currency}${"%.0f".format(amount)}", label)
        }
    }

    fun updateTransactionSectorAndLearn(tx: TransactionEntity, sector: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateTransaction(tx.copy(sector = sector))
            PaymentParser.ruleToken(tx.merchant)?.let { token ->
                dao.upsertRule(MerchantRuleEntity(token, sector))
                showToast("Rule learned", "$token → $sector")
            }
        }
    }

    fun updateTransactionKind(tx: TransactionEntity, kind: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateTransaction(tx.copy(kind = kind))
        }
    }

    fun toggleTransactionRecurring(tx: TransactionEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateTransaction(tx.copy(recurring = !tx.recurring))
        }
    }

    // Habits
    fun toggleHabitToday(habitId: Long) {
        val today = LocalDate.now().toString()
        val doneNow = habitLogs.value.any { it.habitId == habitId && it.dateKey == today && it.completed }
        viewModelScope.launch(Dispatchers.IO) {
            if (doneNow) dao.deleteHabitLog(habitId, today)
            else dao.upsertHabitLog(HabitLogEntity(habitId, today, true))
        }
    }

    fun addHabit(name: String) {
        if (name.isBlank()) return
        val palette = listOf("#1D7874", "#679289", "#F4C095", "#47A396", "#2E5B61", "#EE2E31")
        val color = palette[habits.value.size % palette.size]
        viewModelScope.launch(Dispatchers.IO) {
            dao.insertHabit(HabitEntity(name = name.trim(), colorHex = color))
        }
    }

    // Sleep
    fun updateTodaySleep(hours: Float) {
        val mins = (hours * 60).toInt().coerceIn(240, 660)
        val quality = (56 + ((mins - 240) / 360.0) * 40).toInt().coerceIn(52, 98)
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertSleep(
                SleepLogEntity(
                    dateKey = LocalDate.now().toString(),
                    totalMinutes = mins,
                    qualityScore = quality,
                    source = "Manual Override"
                )
            )
        }
    }

    // Tasks
    fun addTask(title: String, category: String) {
        if (title.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.insertTask(TaskEntity(title = title.trim(), category = category))
        }
    }

    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateTask(task.copy(completed = !task.completed))
        }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { dao.deleteTask(id) }
    }

    // Exports
    fun exportCsv() {
        viewModelScope.launch(Dispatchers.IO) {
            LumeExport.shareExpensesCsv(context, settings.value.currency, dao.getAllTransactions())
        }
    }

    fun exportJson() {
        viewModelScope.launch(Dispatchers.IO) {
            LumeExport.shareJsonBackup(
                context,
                dao.getAllTransactions(),
                dao.getAllRules(),
                dao.getAllHabits(),
                dao.getAllTasks()
            )
        }
    }
}
