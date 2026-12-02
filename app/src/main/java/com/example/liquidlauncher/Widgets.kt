package com.example.liquidlauncher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import com.kyant.backdrop.Backdrop

/** Sistemin widget altyapısına erişim: host + manager. */
class WidgetController(context: Context) {

    val host = AppWidgetHost(context, HOST_ID)
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)

    fun providers(): List<AppWidgetProviderInfo> =
        manager.installedProviders.filter {
            (it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0
        }

    companion object {
        const val HOST_ID = 1024
    }
}

/** Ana ekrana yerleştirilmiş bir widget'ın canlı görünümü. */
@Composable
fun WidgetView(
    controller: WidgetController,
    widgetId: Int,
    widthDp: Int,
    heightDp: Int,
    modifier: Modifier = Modifier,
) {
    val info = remember(widgetId) { controller.manager.getAppWidgetInfo(widgetId) }
    if (info == null) {
        Box(
            modifier.background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center,
        ) {
            BasicText("Widget yüklenemedi", style = DimStyle)
        }
        return
    }
    AndroidView(
        modifier = modifier.clip(RoundedCornerShape(20.dp)),
        factory = { ctx -> controller.host.createView(ctx, widgetId, info) },
        update = { view -> view.updateAppWidgetSize(null, widthDp, heightDp, widthDp, heightDp) },
    )
}

// ───────────────────────── Widget seçici ─────────────────────────

private class WidgetEntry(
    val info: AppWidgetProviderInfo,
    val label: String,
    val appLabel: String,
)

private fun appLabelOf(pm: PackageManager, pkg: String): String = try {
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString()
} catch (e: Exception) {
    pkg
}

private fun loadPreview(context: Context, info: AppWidgetProviderInfo): ImageBitmap? = try {
    val d = info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0)
    val w = d.intrinsicWidth.coerceAtLeast(1)
    val h = d.intrinsicHeight.coerceAtLeast(1)
    val scale = 320f / maxOf(w, h)
    d.toBitmap(
        (w * scale).toInt().coerceAtLeast(1),
        (h * scale).toInt().coerceAtLeast(1),
    ).asImageBitmap()
} catch (e: Exception) {
    null
}

@Composable
fun WidgetPicker(
    controller: WidgetController,
    backdrop: Backdrop,
    s: LauncherSettings,
    onPick: (AppWidgetProviderInfo) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val bars = WindowInsets.systemBars.asPaddingValues()

    val entries = remember {
        val pm = context.packageManager
        controller.providers()
            .map { WidgetEntry(it, it.loadLabel(pm).toString(), appLabelOf(pm, it.provider.packageName)) }
            .sortedWith(compareBy<WidgetEntry>({ it.appLabel.lowercase() }, { it.label.lowercase() }))
    }

    Box(Modifier.fillMaxSize().frost(backdrop, 0.dp, s, 0.5f)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = bars.calculateTopPadding())
                .padding(horizontal = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    "Widget ekle",
                    style = BodyStyle.copy(fontSize = 22.sp),
                    modifier = Modifier.weight(1f),
                )
                PillButton("Kapat", onClose)
            }
            LazyColumn(
                contentPadding = PaddingValues(bottom = bars.calculateBottomPadding() + 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(entries) { entry ->
                    WidgetRow(entry) { onPick(entry.info) }
                }
            }
        }
    }
}

@Composable
private fun WidgetRow(entry: WidgetEntry, onClick: () -> Unit) {
    val context = LocalContext.current
    val preview = remember(entry) { loadPreview(context, entry.info) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 96.dp, height = 72.dp), contentAlignment = Alignment.Center) {
            if (preview != null) {
                Image(
                    bitmap = preview,
                    contentDescription = entry.label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(Modifier.padding(start = 14.dp)) {
            BasicText(entry.label, style = BodyStyle)
            BasicText(entry.appLabel, style = DimStyle, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
