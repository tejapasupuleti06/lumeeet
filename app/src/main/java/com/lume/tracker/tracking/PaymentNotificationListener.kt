package com.lume.tracker.tracking

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.lume.tracker.LumeApp
import com.lume.tracker.R
import com.lume.tracker.data.LumeDatabase
import com.lume.tracker.data.LumePrefs
import com.lume.tracker.data.TransactionEntity
import com.lume.tracker.data.TxKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PaymentNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        scope.launch {
            runCatching {
                val db = LumeDatabase.get(applicationContext)
                val prefs = LumePrefs(applicationContext).current()
                val rules = db.dao().getAllRules()

                val parsed = PaymentParser.parseNotification(
                    packageName = sbn.packageName,
                    title = title,
                    text = text,
                    timestampMs = sbn.postTime,
                    rules = rules
                ) ?: return@runCatching

                if (prefs.dedupEnabled && db.dao().countByFingerprint(parsed.fingerprint) > 0) {
                    return@runCatching
                }

                val id = db.dao().insertTransaction(
                    TransactionEntity(
                        timestampMs = sbn.postTime,
                        merchant = parsed.merchant,
                        amount = parsed.amount,
                        sector = parsed.sector,
                        source = parsed.source,
                        kind = parsed.kind,
                        fingerprint = parsed.fingerprint
                    )
                )
                if (id <= 0L) return@runCatching

                postReviewNotification(id, parsed, prefs.currency, prefs.userName)
            }
        }
    }

    private fun postReviewNotification(txId: Long, parsed: ParsedPayment, currency: String, userName: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val prefix = when (parsed.kind) {
            TxKind.REFUND -> "+"
            TxKind.SELF_TRANSFER -> "(Excluded) "
            else -> "-"
        }
        val who = userName.trim().let { if (it.isNotEmpty()) "$it · " else "" }
        val subtitle = "${parsed.source} → ${parsed.sector}. Tap below to fix sector."

        fun sectorAction(sector: String, reqCode: Int): NotificationCompat.Action {
            val intent = Intent(this, ReviewActionReceiver::class.java).apply {
                putExtra(ReviewActionReceiver.EXTRA_TX_ID, txId)
                putExtra(ReviewActionReceiver.EXTRA_SECTOR, sector)
                putExtra(ReviewActionReceiver.EXTRA_NOTIF_ID, txId.toInt())
            }
            val pi = PendingIntent.getBroadcast(
                this,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Action(0, sector, pi)
        }

        val notif = NotificationCompat.Builder(this, LumeApp.CHANNEL_REVIEWS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$who${parsed.merchant} · $prefix$currency${"%.0f".format(parsed.amount)}")
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .addAction(sectorAction("Food", (txId * 10 + 1).toInt()))
            .addAction(sectorAction("Transport", (txId * 10 + 2).toInt()))
            .addAction(sectorAction("Bills", (txId * 10 + 3).toInt()))
            .build()

        runCatching { nm.notify(txId.toInt(), notif) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun isEnabled(context: Context): Boolean = runCatching {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return@runCatching false
            val cn = ComponentName(context, PaymentNotificationListener::class.java).flattenToString()
            flat.contains(cn)
        }.getOrDefault(false)

        fun openSettings(context: Context) {
            runCatching {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        }
    }
}
