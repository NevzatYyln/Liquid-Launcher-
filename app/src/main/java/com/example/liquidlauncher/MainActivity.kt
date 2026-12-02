package com.example.liquidlauncher

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.UserHandle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// ───────────────────────── Activity ─────────────────────────

class MainActivity : ComponentActivity() {

    private val vm: AppsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        setContent { LauncherScreen(vm) }
    }

    // TODO: Home tuşuna basılınca (onNewIntent) aramayı kapat ve listeyi başa sar.
}

// ───────────────────────── Veri katmanı ─────────────────────────

data class AppEntry(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val icon: ImageBitmap,
)

data class HomeState(
    val apps: List<AppEntry> = emptyList(),
    val dock: List<AppEntry> = emptyList(),
)

class AppsViewModel(application: Application) : AndroidViewModel(application) {

    private val launcherApps = application.getSystemService(LauncherApps::class.java)
    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state

    private var reloadJob: Job? = null

    // Uygulama yüklenince / silinince / güncellenince listeyi yenile
    private val callback = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) = reload()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload()
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()
        override fun onPackagesAvailable(
            packageNames: Array<out String>, user: UserHandle, replacing: Boolean,
        ) = reload()
        override fun onPackagesUnavailable(
            packageNames: Array<out String>, user: UserHandle, replacing: Boolean,
        ) = reload()
    }

    init {
        launcherApps.registerCallback(callback)
        reload()
    }

    override fun onCleared() {
        launcherApps.unregisterCallback(callback)
    }

    fun launch(app: AppEntry) {
        launcherApps.startMainActivity(app.component, app.user, null, null)
    }

    private fun reload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch(Dispatchers.Default) {
            val context = getApplication<Application>()
            val sizePx = (64 * context.resources.displayMetrics.density).toInt()

            val apps = launcherApps.profiles // iş profili dahil
                .flatMap { launcherApps.getActivityList(null, it) }
                .filter { it.componentName.packageName != context.packageName }
                .map { info ->
                    AppEntry(
                        label = info.label.toString(),
                        component = info.componentName,
                        user = info.user,
                        icon = info.getBadgedIcon(0).toBitmap(sizePx, sizePx).asImageBitmap(),
                    )
                }
                .sortedBy { it.label.lowercase() }

            _state.value = HomeState(apps, resolveDock(context.packageManager, apps))
        }
    }

    // Dock: telefon, mesaj, tarayıcı, kamera için sistemin varsayılan uygulamaları
    private fun resolveDock(pm: PackageManager, apps: List<AppEntry>): List<AppEntry> {
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE),
        )
        val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
        return intents.mapNotNull { intent ->
            val pkg = pm.resolveActivity(intent, flags)?.activityInfo?.packageName
            apps.firstOrNull { it.component.packageName == pkg }
        }.distinct()
    }
}

// ───────────────────────── Cam efekti ─────────────────────────

/**
 * Liquid Glass yüzeyi: arkadaki içeriği bulanıklaştırır, doygunluğunu artırır,
 * kenarlarda kırar (lens) ve üstüne ince beyaz bir film çizer.
 * Efekt ayarları için önce burayı kurcala.
 */
private fun Modifier.glass(backdrop: Backdrop, corner: Dp): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { RoundedCornerShape(corner) },
    effects = {
        vibrancy()
        blur(10.dp.toPx())
        lens(refractionHeight = 16.dp.toPx(), refractionAmount = 32.dp.toPx())
    },
    onDrawSurface = { drawRect(Color.White.copy(alpha = 0.12f)) },
)

// ───────────────────────── Ekranlar ─────────────────────────

@Composable
private fun LauncherScreen(vm: AppsViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val backdrop = rememberLayerBackdrop()
    val focus = LocalFocusManager.current
    val bars = WindowInsets.systemBars.asPaddingValues()

    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }

    val visibleApps = remember(state.apps, query) {
        val q = query.trim()
        if (q.isEmpty()) state.apps else state.apps.filter { it.label.contains(q, ignoreCase = true) }
    }

    // Ana ekranda geri tuşu hiçbir şey kapatmaz; sadece aramayı temizler
    BackHandler {
        query = ""
        focus.clearFocus()
    }

    Box(Modifier.fillMaxSize()) {

        // 1) Cam yüzeylerin örnekleyeceği katman: duvar kağıdı + uygulama ızgarası
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Wallpaper(Modifier.fillMaxSize())

            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = bars.calculateTopPadding() + 16.dp,
                    bottom = bars.calculateBottomPadding() + 200.dp, // arama + dock payı
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (query.isBlank()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { Clock() }
                }
                items(visibleApps, key = { "${it.component.flattenToString()}/${it.user}" }) { app ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        AppIcon(app) { vm.launch(app) }
                    }
                }
            }
        }

        // 2) Cam katman: arama çubuğu + dock (backdrop'un ÜSTÜNDE, kardeş olarak)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SearchPill(
                query = query,
                onQueryChange = { query = it },
                onFocusChange = { searching = it },
                backdrop = backdrop,
            )
            AnimatedVisibility(visible = !searching) {
                Dock(state.dock, backdrop) { vm.launch(it) }
            }
        }
    }
}

@Composable
private fun Wallpaper(modifier: Modifier = Modifier) {
    // Cam efektinin kıracağı renkli, yumuşak bir zemin.
    // Gerçek duvar kağıdı için bunu kendi Image'inle değiştir.
    Box(
        modifier
            .background(Color(0xFF0A0F1F))
            .drawBehind {
                fun blob(color: Color, cx: Float, cy: Float, r: Float) = drawRect(
                    Brush.radialGradient(
                        colors = listOf(color, Color.Transparent),
                        center = Offset(size.width * cx, size.height * cy),
                        radius = size.width * r,
                    ),
                )
                blob(Color(0xFF3D5AFE).copy(alpha = 0.70f), 0.15f, 0.12f, 0.90f)
                blob(Color(0xFF00BFA6).copy(alpha = 0.55f), 0.95f, 0.45f, 0.80f)
                blob(Color(0xFFFF6E4A).copy(alpha = 0.50f), 0.20f, 0.95f, 0.85f)
            },
    )
}

@Composable
private fun Clock() {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            delay(10_000)
            value = LocalDateTime.now()
        }
    }
    val timeFormat = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("d MMMM, EEEE") }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text = now.format(timeFormat),
            style = TextStyle(color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.ExtraLight),
        )
        BasicText(
            text = now.format(dateFormat),
            style = TextStyle(color = Color.White.copy(alpha = 0.75f), fontSize = 16.sp),
        )
    }
}

@Composable
private fun SearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    backdrop: Backdrop,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .glass(backdrop, 26.dp)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (query.isEmpty()) {
            BasicText(
                text = "Uygulama ara",
                style = TextStyle(color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp),
            )
        }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
            cursorBrush = SolidColor(Color.White),
            modifier = Modifier.fillMaxWidth().onFocusChanged { onFocusChange(it.isFocused) },
        )
    }
}

@Composable
private fun Dock(apps: List<AppEntry>, backdrop: Backdrop, onLaunch: (AppEntry) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
            .glass(backdrop, 36.dp)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        apps.forEach { app -> AppIcon(app, showLabel = false) { onLaunch(app) } }
    }
}

@Composable
private fun AppIcon(app: AppEntry, showLabel: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Basınca yaylanarak küçülür: "sıvı" his
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "press",
    )

    Column(
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.size(58.dp))
        if (showLabel) {
            BasicText(
                text = app.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    shadow = Shadow(Color.Black.copy(alpha = 0.35f), blurRadius = 6f),
                ),
                modifier = Modifier.padding(top = 6.dp).widthIn(max = 76.dp),
            )
        }
    }
}
