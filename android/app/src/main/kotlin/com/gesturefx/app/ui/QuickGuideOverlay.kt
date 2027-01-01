package com.gesturefx.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gesturefx.app.model.InteractionMode
import com.gesturefx.app.ui.theme.CyberCyan
import com.gesturefx.app.ui.theme.EmeraldLive
import com.gesturefx.app.ui.theme.NeonMagenta
import com.gesturefx.app.ui.theme.SignalGold

object GestureGuideTexts {
    fun modeHint(mode: InteractionMode): String = when (mode) {
        InteractionMode.PORTAL -> "دو دست بیار جلو ← پنجره بین شست و اشاره باز می‌شه (یا Demo Frame بزن)"
        InteractionMode.FREEZE -> "روی تصویر کادر بکش یا ✋ نشون بده ← اون تیکه فریز می‌شه و می‌تونی بری پشتش"
        InteractionMode.CLOAK -> "برو کنار و Capture Plate بزن ← غیب‌شدن، شنل شیشه‌ای یا کلون‌سازی"
        InteractionMode.WARP -> "H-Scan یا V-Scan بزن ← خط اسکن زمان تصویر را منجمد می‌کنه"
        InteractionMode.FX -> "مایع نئونی، ذوب تصویر (Datamosh)، رعدوبرق بین دست‌ها و حساس به صدا"
        InteractionMode.LAB -> "هولوگرام ۳بعدی، نقاشی با انگشت (AirDraw) و پریست‌های آماده"
    }

    fun gestureLabelFa(raw: String): String = when (raw) {
        "Victory" -> "✌️ ضبط/توقف"
        "Open_Palm" -> "✋ اکشن هوشمند"
        "Thumb_Up" -> "👍 پاک‌کردن"
        "Thumb_Down" -> "👎 برگشت"
        "Pointing_Up" -> "☝️ افکت بعدی"
        "ILoveYou" -> "🤘 تب بعدی"
        "Closed_Fist" -> "✊ مشت (ذرات)"
        else -> raw
    }
}

@Composable
fun QuickGuideOverlay(
    remoteGesturesEnabled: Boolean,
    showHandOverlay: Boolean,
    cameraDiagnostics: String,
    mlDiagnostics: String,
    segmenterDiagnostics: String,
    lastError: String?,
    onCopyDiagnostics: (String) -> Unit,
    onToggleRemoteGestures: () -> Unit,
    onToggleHandOverlay: () -> Unit,
    onDismiss: () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xBB05070B))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xF2101622))
                    .border(1.dp, CyberCyan.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                    .clickable(enabled = false) {}
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "راهنمای سریع GestureFX",
                    color = CyberCyan,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "برای کنترل بدون لمس، گوشی را جایی ثابت کن و دستت را طوری نگه دار که اسکلت دست روی تصویر دیده شود.",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp
                )

                // Quick switches
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x26FFFFFF))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "کنترل با حرکت دست از راه دور",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Switch(
                        checked = remoteGesturesEnabled,
                        onCheckedChange = { onToggleRemoteGestures() },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = EmeraldLive)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x26FFFFFF))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "نمایش اسکلت دست (توی ویدیو ضبط نمی‌شه)",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Switch(
                        checked = showHandOverlay,
                        onCheckedChange = { onToggleHandOverlay() },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = CyberCyan)
                    )
                }

                Spacer(Modifier.height(2.dp))
                Text(
                    text = "ژست‌های از راه دور (بدون لمس صفحه)",
                    color = SignalGold,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                GuideRow("✌️", "شروع یا توقف ضبط ویدیو (با صدا)")
                GuideRow("✋", "اکشن هوشمند: در Portal/Freeze فریز می‌کنه، در Cloak کلون می‌گیره، در Warp اسکن رو ریست می‌کنه")
                GuideRow("🤏🤏", "نیشگون هم‌زمان هر دو دست ← تغییر فیلتر داخل پورتال (حتی ۱.۵ ثانیه گذشته!)")
                GuideRow("☝️", "تغییر فیلتر پس‌زمینه (Thermal / Neon / VHS / …)")
                GuideRow("🤘", "رفتن به تب بعدی (Portal ← Freeze ← Cloak ← …)")
                GuideRow("👍", "پاک‌کردن فریزها / کلون‌ها / نقاشی‌ها در تب فعلی")
                GuideRow("👎", "لغو آخرین تیکه‌ی فریز‌شده (Undo)")
                GuideRow("✊", "در حالت Neon Scan افکت ذرات فعال می‌شه")

                Spacer(Modifier.height(2.dp))
                Text(
                    text = "هر تب چیکار می‌کنه؟",
                    color = NeonMagenta,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                GuideRow("Portal", "پنجره‌ی زنده بین دو دست با فیلتر متفاوت یا تصویر ۱.۵ ثانیه قبل")
                GuideRow("Freeze", "یک تیکه از کادر رو فریز کن تا بتونی پشتش غیب بشی")
                GuideRow("Cloak", "ابتدا پس‌زمینه‌ی خالی بگیر (Capture Plate)، بعد غیب شو یا کلون بذار")
                GuideRow("Warp", "اسکن خطی زمان (افقی یا عمودی)")
                GuideRow("FX", "جوهر مایع، ذوب تصویر (Datamosh)، رعدوبرق و گوی پلاسما بین دو دست")
                GuideRow("Lab", "هولوگرام ۳بعدی، نقاشی نئونی در هوا (AirDraw) و پریست‌های آماده")

                // Live ML / Camera diagnostics so any device issue can be spotted or copied in 1 tap.
                val reportText = buildString {
                    appendLine("GestureFX v1.1.1 diagnostics")
                    appendLine("Camera: $cameraDiagnostics")
                    appendLine("HandML: $mlDiagnostics")
                    appendLine("SegML: $segmenterDiagnostics")
                    if (!lastError.isNullOrBlank()) {
                        append("Error: $lastError")
                    }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x33000000))
                            .border(
                                1.dp,
                                if (lastError != null) NeonMagenta.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.16f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Diagnostics",
                            color = if (lastError != null) NeonMagenta else EmeraldLive,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(text = cameraDiagnostics, color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
                        Text(text = mlDiagnostics, color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
                        Text(text = segmenterDiagnostics, color = Color.White.copy(alpha = 0.75f), fontSize = 10.sp)
                        if (!lastError.isNullOrBlank()) {
                            Text(text = "ERR: $lastError", color = NeonMagenta, fontSize = 10.sp)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onCopyDiagnostics(reportText) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0x33FFFFFF),
                            contentColor = Color.White
                        )
                    ) {
                        Text("کپی گزارش", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = Color.Black)
                    ) {
                        Text("فهمیدم!", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideRow(badge: String, desc: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = badge,
            color = CyberCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = desc,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 12.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
