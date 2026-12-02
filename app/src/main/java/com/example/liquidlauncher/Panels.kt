package com.example.liquidlauncher

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop

// ───────────────────────── Ortak düğme ─────────────────────────

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = if (highlighted) 0.32f else 0.16f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = BodyStyle.copy(fontSize = 15.sp))
    }
}

// ───────────────────────── Alttan açılan menü ─────────────────────────

data class MenuAction(val label: String, val onClick: () -> Unit)

@Composable
fun MenuSheet(
    title: String,
    actions: List<MenuAction>,
    backdrop: Backdrop,
    s: LauncherSettings,
    onDismiss: () -> Unit,
) {
    val bars = WindowInsets.systemBars.asPaddingValues()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.25f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = bars.calculateBottomPadding() + 16.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .frost(backdrop, 28.dp, s, 0.40f)
                .padding(vertical = 10.dp),
        ) {
            BasicText(
                text = title,
                style = DimStyle.copy(fontSize = 14.sp),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            actions.forEach { action ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = action.onClick)
                        .padding(horizontal = 20.dp, vertical = 15.dp),
                ) {
                    BasicText(action.label, style = BodyStyle.copy(fontSize = 17.sp))
                }
            }
        }
    }
}

// ───────────────────────── Ayarlar ─────────────────────────

@Composable
private fun SectionTitle(title: String) {
    BasicText(
        text = title,
        style = DimStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun StepperRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = BodyStyle, modifier = Modifier.weight(1f))
        PillButton("-", onMinus)
        BasicText(
            text = value,
            style = BodyStyle.copy(textAlign = TextAlign.Center),
            modifier = Modifier.widthIn(min = 64.dp),
        )
        PillButton("+", onPlus)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = BodyStyle, modifier = Modifier.weight(1f))
        PillButton(
            text = if (checked) "Açık" else "Kapalı",
            onClick = { onChange(!checked) },
            highlighted = checked,
        )
    }
}

@Composable
fun SettingsPanel(
    vm: LauncherViewModel,
    s: LauncherSettings,
    backdrop: Backdrop,
    onPickWallpaper: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val bars = WindowInsets.systemBars.asPaddingValues()
    var confirmReset by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
    ) {
        // Panel üstte durur; alttaki dock görünür kalır, cam ayarlarının etkisi canlı izlenir.
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.64f)
                .padding(top = bars.calculateTopPadding() + 8.dp, start = 12.dp, end = 12.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .frost(backdrop, 28.dp, s, 0.50f)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    "Ayarlar",
                    style = BodyStyle.copy(fontSize = 22.sp, fontWeight = FontWeight.Medium),
                    modifier = Modifier.weight(1f),
                )
                PillButton("Kapat", onClose)
            }

            SectionTitle("IZGARA")
            StepperRow(
                label = "Sütun sayısı",
                value = "${s.columns}",
                onMinus = { vm.updateSettings { it.copy(columns = (it.columns - 1).coerceAtLeast(3)) } },
                onPlus = { vm.updateSettings { it.copy(columns = (it.columns + 1).coerceAtMost(5)) } },
            )
            StepperRow(
                label = "Satır sayısı",
                value = "${s.rows}",
                onMinus = { vm.updateSettings { it.copy(rows = (it.rows - 1).coerceAtLeast(4)) } },
                onPlus = { vm.updateSettings { it.copy(rows = (it.rows + 1).coerceAtMost(7)) } },
            )
            StepperRow(
                label = "İkon boyutu",
                value = "${s.iconSizeDp} dp",
                onMinus = { vm.updateSettings { it.copy(iconSizeDp = (it.iconSizeDp - 4).coerceAtLeast(44)) } },
                onPlus = { vm.updateSettings { it.copy(iconSizeDp = (it.iconSizeDp + 4).coerceAtMost(72)) } },
            )
            ToggleRow("Uygulama adları", s.showLabels) { v -> vm.updateSettings { it.copy(showLabels = v) } }
            ToggleRow("Ana ekranda saat", s.showClock) { v -> vm.updateSettings { it.copy(showClock = v) } }

            SectionTitle("CAM EFEKTİ")
            StepperRow(
                label = "Bulanıklık",
                value = "${s.blurDp}",
                onMinus = { vm.updateSettings { it.copy(blurDp = (it.blurDp - 2).coerceAtLeast(0)) } },
                onPlus = { vm.updateSettings { it.copy(blurDp = (it.blurDp + 2).coerceAtMost(30)) } },
            )
            StepperRow(
                label = "Işık kırılması",
                value = "%${s.lensPct}",
                onMinus = { vm.updateSettings { it.copy(lensPct = (it.lensPct - 25).coerceAtLeast(0)) } },
                onPlus = { vm.updateSettings { it.copy(lensPct = (it.lensPct + 25).coerceAtMost(150)) } },
            )
            StepperRow(
                label = "Beyaz film",
                value = "%${s.tintPct}",
                onMinus = { vm.updateSettings { it.copy(tintPct = (it.tintPct - 4).coerceAtLeast(0)) } },
                onPlus = { vm.updateSettings { it.copy(tintPct = (it.tintPct + 4).coerceAtMost(40)) } },
            )

            SectionTitle("DUVAR KAĞIDI")
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PALETTE_NAMES.forEachIndexed { index, name ->
                    PillButton(
                        text = name,
                        onClick = { vm.updateSettings { it.copy(palette = index, customWallpaper = false) } },
                        highlighted = !s.customWallpaper && s.palette == index,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton("Galeriden seç", onPickWallpaper, highlighted = s.customWallpaper)
            }

            SectionTitle("SİSTEM")
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton("Varsayılan ana ekranı seç", {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } catch (e: Exception) {
                        // ayar sayfası açılamadı
                    }
                })
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                PillButton(
                    text = if (confirmReset) "Emin misin? Tekrar dokun" else "Ana ekran düzenini sıfırla",
                    onClick = {
                        if (confirmReset) {
                            vm.resetLayout()
                            confirmReset = false
                        } else {
                            confirmReset = true
                        }
                    },
                    highlighted = confirmReset,
                )
            }
        }
    }
}
