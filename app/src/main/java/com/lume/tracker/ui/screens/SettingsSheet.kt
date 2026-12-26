package com.lume.tracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lume.tracker.data.LumeSettings
import com.lume.tracker.data.TxKind
import com.lume.tracker.tracking.PaymentNotificationListener
import com.lume.tracker.tracking.UsageTracker
import com.lume.tracker.ui.components.GlassChip
import com.lume.tracker.ui.theme.LocalGlass
import com.lume.tracker.ui.theme.LumePalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: LumeSettings,
    hasUsagePerm: Boolean,
    hasNotifPerm: Boolean,
    ruleCount: Int,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit,
    onToggleAppAlerts: (Boolean) -> Unit,
    onSendTestAlert: () -> Unit,
    onToggleDark: (Boolean) -> Unit,
    onChangeAlpha: (Float) -> Unit,
    onChangeCurrency: (String) -> Unit,
    onToggleTransfers: (Boolean) -> Unit,
    onToggleDedup: (Boolean) -> Unit,
    onToggleCooldown: (Boolean) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onLockNow: () -> Unit,
    onTestPayment: (String, Double, String, String, Boolean) -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit
) {
    val g = LocalGlass.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nameDraft by remember(settings.userName) { mutableStateOf(settings.userName) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = g.sheetFill
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Settings & Privacy", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = g.text)

            // Personalized Greeting & Name
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PROFILE & GREETING", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = g.muted)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it },
                        placeholder = { Text("Enter your name (e.g. Teja)", color = g.subtle, fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = g.text,
                            unfocusedTextColor = g.text,
                            focusedBorderColor = g.accent,
                            unfocusedBorderColor = g.divider
                        )
                    )
                    Button(
                        onClick = { onSaveName(nameDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = LumePalette.MyrtleGreen)
                    ) {
                        Text("Save", color = Color.White, fontSize = 12.sp)
                    }
                }
                ToggleRow("App-based notifications & evening wrap-up", settings.appAlertsEnabled, onToggleAppAlerts)
                Button(
                    onClick = onSendTestAlert,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = LumePalette.Wintergreen)
                ) {
                    Text("Send Test Greeting Notification", color = LumePalette.DarkJungleGreen, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }

            HorizontalDivider(color = g.divider)

            // Permissions
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SYSTEM PERMISSIONS", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = g.muted)
                PermRow("Usage Access (Every app + real icons)", hasUsagePerm) { UsageTracker.openUsageAccessSettings(context) }
                PermRow("Notification Access (Auto payment log)", hasNotifPerm) { PaymentNotificationListener.openSettings(context) }
            }

            HorizontalDivider(color = g.divider)

            // Appearance
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("APPEARANCE", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = g.muted)
                ToggleRow("Dark Glass (#071E22)", settings.darkGlass, onToggleDark)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Currency", fontSize = 13.sp, color = g.text)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("₹", "$", "€", "£").forEach { c ->
                            GlassChip(c, settings.currency == c) { onChangeCurrency(c) }
                        }
                    }
                }
                Column {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("Frost Opacity", fontSize = 13.sp, color = g.text)
                        Text("${(settings.glassAlpha * 100).toInt()}%", fontSize = 12.sp, color = g.muted)
                    }
                    Slider(
                        value = settings.glassAlpha,
                        onValueChange = onChangeAlpha,
                        valueRange = 0.25f..0.85f,
                        colors = SliderDefaults.colors(
                            thumbColor = LumePalette.PeachCrayola,
                            activeTrackColor = LumePalette.MyrtleGreen
                        )
                    )
                }
            }

            HorizontalDivider(color = g.divider)

            // Rules
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("AUTO-TRACKING RULES", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = g.muted)
                ToggleRow("Ignore self-transfers in totals", settings.excludeTransfers, onToggleTransfers)
                ToggleRow("Payment deduplication (5 min)", settings.dedupEnabled, onToggleDedup)
                ToggleRow("App limit cooldown nudge", settings.cooldownEnabled, onToggleCooldown)
                Text("$ruleCount learned merchant → sector rules active", fontSize = 12.sp, color = g.subtle)
            }

            HorizontalDivider(color = g.divider)

            // Security
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SECURITY & TEST", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = g.muted)
                ToggleRow("Biometric / PIN App Lock", settings.appLockEnabled, onToggleAppLock)
                if (settings.appLockEnabled) {
                    Button(
                        onClick = { onDismiss(); onLockNow() },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = LumePalette.MyrtleGreen)
                    ) {
                        Text("Lock Lume Now", color = Color.White)
                    }
                }
                Button(
                    onClick = {
                        onTestPayment("Swiggy Lunch", 350.0, TxKind.EXPENSE, "Auto · UPI", false)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = LumePalette.PeachCrayola)
                ) {
                    Text("Test Auto-Payment (Swiggy ₹350)", color = LumePalette.DarkJungleGreen, fontWeight = FontWeight.SemiBold)
                }
            }

            HorizontalDivider(color = g.divider)

            // Backup / Export
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LOCAL BACKUP & EXPORT", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = g.muted)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onExportCsv,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = LumePalette.MyrtleGreen)
                    ) { Text("Export CSV", color = Color.White, fontSize = 12.sp) }
                    Button(
                        onClick = onExportJson,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = LumePalette.Wintergreen)
                    ) { Text("JSON Backup", color = LumePalette.DarkJungleGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
            Box(Modifier.padding(bottom = 22.dp))
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val g = LocalGlass.current
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = g.text, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = LumePalette.PeachCrayola,
                checkedTrackColor = LumePalette.MyrtleGreen
            )
        )
    }
}

@Composable
private fun PermRow(label: String, granted: Boolean, onClick: () -> Unit) {
    val g = LocalGlass.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 12.sp, color = g.text, modifier = Modifier.weight(1f))
        Text(
            if (granted) "Active" else "Enable →",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (granted) LumePalette.SageMyrtle else LumePalette.PeachCrayola
        )
    }
}
