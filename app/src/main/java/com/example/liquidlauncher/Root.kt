package com.example.liquidlauncher

import android.appwidget.AppWidgetProviderInfo
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.roundToInt

/** Ekranda aynı anda yalnızca bir katman (menü, panel) açık olur. */
sealed interface Overlay {
    data object None : Overlay
    data object HomeMenu : Overlay
    data object Widgets : Overlay
    data object Settings : Overlay
    data class ItemMenu(val item: HomeItem) : Overlay
    data class AppMenu(val app: AppEntry) : Overlay
}

@Composable
fun LauncherRoot(
    vm: LauncherViewModel,
    homeSignal: Int,
    onAddWidget: (AppWidgetProviderInfo) -> Unit,
    onPickWallpaper: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val bars = WindowInsets.systemBars.asPaddingValues()

    val settings by vm.settings.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()

    val backdrop = rememberLayerBackdrop()
    val drag = remember { DragController() }
    var drawerOpen by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf<Overlay>(Overlay.None) }

    val appMap = remember(apps) { apps.associateBy { it.key } }
    val homeItems = remember(items, appMap) {
        items.filter { it.type == ItemType.WIDGET || appMap.containsKey(it.appKey) }
    }
    val dockItems = remember(homeItems) { homeItems.filter { it.page == DOCK } }

    val maxPage = homeItems.filter { it.page != DOCK }.maxOfOrNull { it.page } ?: 0
    // Sürüklerken sona boş bir sayfa eklenir, öğe oraya bırakılarak yeni sayfa açılır
    val pageCount = maxPage + 1 + if (drag.active) 1 else 0
    val pagerState = rememberPagerState(pageCount = { pageCount })

    val wallpaper = remember(settings.customWallpaper, settings.wallpaperVersion) {
        if (settings.customWallpaper) loadWallpaper(context) else null
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    // Görünen sayfayı ViewModel'e bildir (widget/uygulama ekleme buraya yapılır)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { vm.currentPage = it }
    }
    // Sayfa sayısı azalınca geçerli sayfayı sınırda tut
    LaunchedEffect(pageCount) {
        if (pagerState.currentPage >= pageCount) pagerState.scrollToPage(pageCount - 1)
    }
    // Home tuşuna basınca: katmanları kapat, ilk sayfaya dön
    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            drawerOpen = false
            overlay = Overlay.None
            drag.clear()
            pagerState.animateScrollToPage(0)
        }
    }

    BackHandler {
        when {
            overlay != Overlay.None -> overlay = Overlay.None
            drawerOpen -> drawerOpen = false
            drag.active -> drag.clear()
            else -> Unit
        }
    }

    // Sürükleme bitince bırakılan yeri çöz
    val finishDrag: () -> Unit = {
        val dragged = drag.item
        if (dragged != null) {
            val p = drag.pointer
            val tapSlop = with(density) { 14.dp.toPx() }
            val b = drag.pagerBounds
            when {
                // neredeyse hiç kıpırdamadıysa: uzun basma menüsü
                drag.moved < tapSlop -> overlay = Overlay.ItemMenu(dragged)

                drag.removeBounds.contains(p) -> vm.removeItem(dragged.id)

                dragged.type == ItemType.APP && drag.dockBounds.contains(p) -> {
                    val slotWidth = drag.dockBounds.width / DOCK_SLOTS
                    val slot = ((p.x - drag.dockBounds.left) / slotWidth).toInt().coerceIn(0, DOCK_SLOTS - 1)
                    vm.placeItem(dragged.id, DOCK, slot, 0)
                }

                b.contains(p) -> {
                    val cw = b.width / settings.columns
                    val ch = b.height / settings.rows
                    val cx: Int
                    val cy: Int
                    if (dragged.type == ItemType.APP) {
                        cx = ((p.x - b.left) / cw).toInt()
                        cy = ((p.y - b.top) / ch).toInt()
                    } else {
                        // widget: sol üst köşeye göre en yakın hücre
                        val topLeft = p - drag.grab
                        cx = ((topLeft.x - b.left) / cw).roundToInt()
                        cy = ((topLeft.y - b.top) / ch).roundToInt()
                    }
                    vm.placeItem(dragged.id, pagerState.currentPage, cx, cy)
                }
            }
            drag.clear()
        }
    }

    Box(Modifier.fillMaxSize()) {

        // 1) Cam yüzeylerin örnekleyeceği katman: duvar kağıdı + ana ekran
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Wallpaper(settings, wallpaper, Modifier.fillMaxSize())
            HomeContent(
                vm = vm,
                homeItems = homeItems,
                appMap = appMap,
                settings = settings,
                drag = drag,
                pagerState = pagerState,
                pageCount = pageCount,
                onOpenDrawer = { drawerOpen = true },
                onEmptyLongPress = { overlay = Overlay.HomeMenu },
                onDragEnd = finishDrag,
            )
        }

        // 2) Dock (backdrop'un üstünde, kardeş olarak)
        Dock(
            vm = vm,
            dockItems = dockItems,
            appMap = appMap,
            settings = settings,
            backdrop = backdrop,
            drag = drag,
            onDragEnd = finishDrag,
            onSwipeUp = { drawerOpen = true },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // 3) Sürüklerken üstte "kaldır" bölgesi
        AnimatedVisibility(
            visible = drag.active,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = bars.calculateTopPadding() + 8.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            val hot = drag.removeBounds.contains(drag.pointer)
            Box(
                Modifier
                    .width(240.dp)
                    .height(52.dp)
                    .onGloballyPositioned { drag.removeBounds = it.boundsInRoot() }
                    .glass(backdrop, 26.dp, settings),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = if (hot) "Bırak: kaldır" else "Buraya sürükle: kaldır",
                    style = BodyStyle,
                )
            }
        }

        // 4) Sürüklenen öğenin parmağı izleyen kopyası
        val dragged = drag.item
        if (dragged != null) {
            val ghostApp = appMap[dragged.appKey]
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (drag.pointer.x - drag.grab.x).roundToInt(),
                            (drag.pointer.y - drag.grab.y).roundToInt(),
                        )
                    }
                    .size(
                        with(density) { drag.itemSize.width.toDp() },
                        with(density) { drag.itemSize.height.toDp() },
                    )
                    .graphicsLayer {
                        scaleX = 1.12f
                        scaleY = 1.12f
                        alpha = 0.92f
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (dragged.type == ItemType.APP && ghostApp != null) {
                    AppIconBody(
                        app = ghostApp,
                        iconSizeDp = settings.iconSizeDp,
                        showLabel = settings.showLabels && dragged.page != DOCK,
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText("Widget", style = BodyStyle)
                    }
                }
            }
        }

        // 5) Uygulama çekmecesi
        AnimatedVisibility(
            visible = drawerOpen,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 },
        ) {
            AppDrawer(
                apps = apps,
                backdrop = backdrop,
                s = settings,
                onLaunch = { app ->
                    drawerOpen = false
                    vm.launchApp(app)
                },
                onLongPress = { app -> overlay = Overlay.AppMenu(app) },
                onClose = { drawerOpen = false },
            )
        }

        // 6) Menüler ve paneller
        when (val o = overlay) {
            Overlay.None -> Unit

            Overlay.HomeMenu -> MenuSheet(
                title = "Ana ekran",
                actions = listOf(
                    MenuAction("Widget ekle") { overlay = Overlay.Widgets },
                    MenuAction("Tüm uygulamalar") {
                        overlay = Overlay.None
                        drawerOpen = true
                    },
                    MenuAction("Duvar kağıdı seç") {
                        overlay = Overlay.None
                        onPickWallpaper()
                    },
                    MenuAction("Ayarlar") { overlay = Overlay.Settings },
                ),
                backdrop = backdrop,
                s = settings,
                onDismiss = { overlay = Overlay.None },
            )

            Overlay.Widgets -> WidgetPicker(
                controller = vm.widgets,
                backdrop = backdrop,
                s = settings,
                onPick = { info ->
                    overlay = Overlay.None
                    onAddWidget(info)
                },
                onClose = { overlay = Overlay.None },
            )

            Overlay.Settings -> SettingsPanel(
                vm = vm,
                s = settings,
                backdrop = backdrop,
                onPickWallpaper = onPickWallpaper,
                onClose = { overlay = Overlay.None },
            )

            is Overlay.ItemMenu -> {
                val item = o.item
                val app = appMap[item.appKey]
                val actions = ArrayList<MenuAction>()
                if (item.type == ItemType.APP && app != null) {
                    actions.add(MenuAction("Uygulama bilgisi") {
                        overlay = Overlay.None
                        vm.appInfo(app)
                    })
                    actions.add(MenuAction("Uygulamayı sil") {
                        overlay = Overlay.None
                        vm.uninstall(app)
                    })
                }
                actions.add(MenuAction("Ana ekrandan kaldır") {
                    overlay = Overlay.None
                    vm.removeItem(item.id)
                })
                MenuSheet(
                    title = app?.label ?: "Widget",
                    actions = actions,
                    backdrop = backdrop,
                    s = settings,
                    onDismiss = { overlay = Overlay.None },
                )
            }

            is Overlay.AppMenu -> {
                val app = o.app
                MenuSheet(
                    title = app.label,
                    actions = listOf(
                        MenuAction("Ana ekrana ekle") {
                            overlay = Overlay.None
                            toast(vm.addAppToHome(app))
                        },
                        MenuAction("Uygulama bilgisi") {
                            overlay = Overlay.None
                            vm.appInfo(app)
                        },
                        MenuAction("Uygulamayı sil") {
                            overlay = Overlay.None
                            vm.uninstall(app)
                        },
                    ),
                    backdrop = backdrop,
                    s = settings,
                    onDismiss = { overlay = Overlay.None },
                )
            }
        }
    }
}
