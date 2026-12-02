package com.example.liquidlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// ───────────────────────── Sürükleme durumu ─────────────────────────

class DragController {
    var item by mutableStateOf<HomeItem?>(null)
    var pointer by mutableStateOf(Offset.Zero)   // ekran (root) koordinatları
    var grab by mutableStateOf(Offset.Zero)      // tutulan nokta, öğenin içinde
    var itemSize by mutableStateOf(IntSize.Zero)

    var startPointer = Offset.Zero
    var moved = 0f

    var pagerBounds = Rect.Zero
    var dockBounds = Rect.Zero
    var removeBounds = Rect.Zero

    val active: Boolean get() = item != null

    fun start(dragged: HomeItem, origin: Offset, local: Offset, size: IntSize) {
        grab = local
        pointer = origin + local
        startPointer = pointer
        moved = 0f
        itemSize = size
        item = dragged
    }

    fun move(origin: Offset, local: Offset) {
        pointer = origin + local
        moved = maxOf(moved, (pointer - startPointer).getDistance())
    }

    fun clear() {
        item = null
    }
}

// ───────────────────────── Ana ekran içeriği ─────────────────────────

@Composable
fun HomeContent(
    vm: LauncherViewModel,
    homeItems: List<HomeItem>,
    appMap: Map<String, AppEntry>,
    settings: LauncherSettings,
    drag: DragController,
    pagerState: PagerState,
    pageCount: Int,
    onOpenDrawer: () -> Unit,
    onEmptyLongPress: () -> Unit,
    onDragEnd: () -> Unit,
) {
    val bars = WindowInsets.systemBars.asPaddingValues()
    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val edgePx = with(density) { 48.dp.toPx() }
    val latestEmptyLongPress by rememberUpdatedState(onEmptyLongPress)

    // Sürüklerken parmak ekran kenarında bekleyince sayfa değiştir
    val edge by remember {
        derivedStateOf {
            when {
                !drag.active -> 0
                drag.pointer.x < edgePx -> -1
                drag.pointer.x > screenWidthPx - edgePx -> 1
                else -> 0
            }
        }
    }
    LaunchedEffect(edge) {
        while (edge != 0 && drag.active) {
            delay(650)
            if (edge == 0 || !drag.active) break
            val target = (pagerState.currentPage + edge).coerceIn(0, pagerState.pageCount - 1)
            if (target != pagerState.currentPage) pagerState.animateScrollToPage(target)
        }
    }

    val dockSpace = 84.dp + 12.dp + bars.calculateBottomPadding() + 12.dp

    Column(
        Modifier
            .fillMaxSize()
            .padding(top = bars.calculateTopPadding())
            .swipeUp(onOpenDrawer),
    ) {
        if (settings.showClock) Clock()

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { c ->
                    drag.pagerBounds = c.boundsInRoot()
                    vm.setCellMetrics(
                        c.size.width / settings.columns.toFloat(),
                        c.size.height / settings.rows.toFloat(),
                    )
                },
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !drag.active,
                beyondViewportPageCount = MAX_PAGES,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val cw = maxWidth / settings.columns
                    val ch = maxHeight / settings.rows

                    // Boş alana uzun basınca ana ekran menüsü
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onLongPress = { latestEmptyLongPress() })
                            },
                    )

                    homeItems.filter { it.page == page }.forEach { item ->
                        key(item.id) {
                            HomeItemView(
                                item = item,
                                app = appMap[item.appKey],
                                cw = cw,
                                ch = ch,
                                showLabel = settings.showLabels,
                                iconSizeDp = settings.iconSizeDp,
                                vm = vm,
                                drag = drag,
                                onDragEnd = onDragEnd,
                            )
                        }
                    }
                }
            }
        }

        if (pageCount > 1) {
            PageDots(pageCount, pagerState.currentPage)
        } else {
            Spacer(Modifier.height(20.dp))
        }
        Spacer(Modifier.height(dockSpace))
    }
}

// ───────────────────────── Dock ─────────────────────────

@Composable
fun Dock(
    vm: LauncherViewModel,
    dockItems: List<HomeItem>,
    appMap: Map<String, AppEntry>,
    settings: LauncherSettings,
    backdrop: Backdrop,
    drag: DragController,
    onDragEnd: () -> Unit,
    onSwipeUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bars = WindowInsets.systemBars.asPaddingValues()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = bars.calculateBottomPadding() + 12.dp)
            .height(84.dp)
            .onGloballyPositioned { drag.dockBounds = it.boundsInRoot() }
            .glass(backdrop, 36.dp, settings)
            .swipeUp(onSwipeUp),
    ) {
        val slotWidth = maxWidth / DOCK_SLOTS
        dockItems.forEach { item ->
            key(item.id) {
                HomeItemView(
                    item = item,
                    app = appMap[item.appKey],
                    cw = slotWidth,
                    ch = 84.dp,
                    showLabel = false,
                    iconSizeDp = settings.iconSizeDp,
                    vm = vm,
                    drag = drag,
                    onDragEnd = onDragEnd,
                )
            }
        }
    }
}

// ───────────────────────── Tek bir öğe (uygulama veya widget) ─────────────────────────

@Composable
private fun HomeItemView(
    item: HomeItem,
    app: AppEntry?,
    cw: Dp,
    ch: Dp,
    showLabel: Boolean,
    iconSizeDp: Int,
    vm: LauncherViewModel,
    drag: DragController,
    onDragEnd: () -> Unit,
) {
    val currentItem by rememberUpdatedState(item)
    var origin by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    // Uygulaması kaldırılmış öğeyi çizme
    if (item.type == ItemType.APP && app == null) return

    val hidden = drag.item?.id == item.id

    Box(
        modifier = Modifier
            .offset(cw * item.x, ch * item.y)
            .size(cw * item.spanX, ch * item.spanY)
            .alpha(if (hidden) 0f else 1f)
            .onGloballyPositioned {
                origin = it.positionInRoot()
                size = it.size
            }
            .longPressDrag(
                onStart = { local -> drag.start(currentItem, origin, local, size) },
                onMove = { local -> drag.move(origin, local) },
                onEnd = onDragEnd,
                onCancel = { drag.clear() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (item.type == ItemType.APP && app != null) {
            AppIcon(
                app = app,
                iconSizeDp = iconSizeDp,
                showLabel = showLabel,
                onClick = { vm.launchApp(app) },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            WidgetView(
                controller = vm.widgets,
                widgetId = item.widgetId,
                widthDp = (cw * item.spanX).value.toInt(),
                heightDp = (ch * item.spanY).value.toInt(),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

// ───────────────────────── Hareketler ─────────────────────────

/**
 * Uzun basıp sürükleme. Olayları "Initial" aşamasında izler; böylece içindeki widget
 * dokunuşları almaya devam eder, ama uzun basma gerçekleşince olaylar bizde kalır.
 * onMove, parmağın bu bileşene göre yerel konumunu verir.
 */
@Composable
fun Modifier.longPressDrag(
    onStart: (Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
): Modifier {
    val haptic = LocalHapticFeedback.current
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)

    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop

            // Süre dolmadan parmak kalkar veya kayarsa "erken çıkış" (true) döner
            val earlyExit = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var done = false
                while (!done) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed ||
                        (change.position - down.position).getDistance() > slop
                    ) {
                        done = true
                    }
                }
                true
            }

            if (earlyExit == null) {
                // süre doldu: uzun basma
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                start(down.position)
                var finished = false
                while (!finished) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        cancel()
                        finished = true
                    } else if (!change.pressed) {
                        change.consume()
                        end()
                        finished = true
                    } else {
                        change.consume()
                        move(change.position)
                    }
                }
            }
        }
    }
}

/** Yukarı kaydırınca çekmeceyi aç. */
@Composable
fun Modifier.swipeUp(onSwipeUp: () -> Unit): Modifier {
    val latest by rememberUpdatedState(onSwipeUp)
    return pointerInput(Unit) {
        var total = 0f
        val threshold = 56.dp.toPx()
        detectVerticalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                if (total < -threshold) latest()
                total = 0f
            },
            onDragCancel = { total = 0f },
            onVerticalDrag = { _, amount -> total += amount },
        )
    }
}

// ───────────────────────── Küçük parçalar ─────────────────────────

@Composable
private fun Clock() {
    val now by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            delay(15_000)
            value = LocalDateTime.now()
        }
    }
    val timeFormat = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("d MMMM, EEEE") }

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text = now.format(timeFormat),
            style = TextStyle(color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.ExtraLight),
        )
        BasicText(
            text = now.format(dateFormat),
            style = TextStyle(color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp),
        )
    }
}

@Composable
private fun PageDots(count: Int, current: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().height(20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val active = i == current
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(if (active) 7.dp else 5.dp)
                    .background(Color.White.copy(alpha = if (active) 0.95f else 0.4f), CircleShape),
            )
        }
    }
}
