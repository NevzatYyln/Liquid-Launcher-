package com.example.liquidlauncher

import android.app.Application
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.UserHandle
import android.os.UserManager
import android.provider.MediaStore
import android.telecom.TelecomManager
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.ceil
import kotlin.math.max

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx: Application = application
    private val launcherApps: LauncherApps = ctx.getSystemService(LauncherApps::class.java)
    private val userManager: UserManager = ctx.getSystemService(UserManager::class.java)
    private val store = Store(ctx)

    val widgets = WidgetController(ctx)

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _items = MutableStateFlow(store.loadItems())
    val items: StateFlow<List<HomeItem>> = _items.asStateFlow()

    private val _settings = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<LauncherSettings> = _settings.asStateFlow()

    /** Arayüz tarafından güncellenir: görünen sayfa ve hücre ölçüleri (piksel). */
    var currentPage = 0
    private var cellWidthPx = 0f
    private var cellHeightPx = 0f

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

    fun setCellMetrics(widthPx: Float, heightPx: Float) {
        cellWidthPx = widthPx
        cellHeightPx = heightPx
    }

    // ───────────────────────── Uygulama listesi ─────────────────────────

    private fun reload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch(Dispatchers.Default) {
            val sizePx = (64 * ctx.resources.displayMetrics.density).toInt()
            val list = launcherApps.profiles // iş profili dahil
                .flatMap { user -> launcherApps.getActivityList(null, user) }
                .filter { it.componentName.packageName != ctx.packageName }
                .map { info ->
                    AppEntry(
                        label = info.label.toString(),
                        component = info.componentName,
                        user = info.user,
                        serial = userManager.getSerialNumberForUser(info.user),
                        icon = info.getBadgedIcon(0).toBitmap(sizePx, sizePx).asImageBitmap(),
                    )
                }
                .sortedBy { it.label.lowercase() }
            _apps.value = list
            sync(list)
        }
    }

    /** Silinen uygulamaları düzenden çıkarır, yeni yüklenenleri ilk boş yere ekler. */
    private fun sync(apps: List<AppEntry>) {
        val keys = apps.map { it.key }.toSet()
        val s = _settings.value
        val firstRun = !store.seeded
        val known = store.knownKeys()

        mutate { current ->
            var list = current.filter { it.type != ItemType.APP || it.appKey in keys }
            if (firstRun) {
                list = seed(apps, s)
            } else {
                for (app in apps) {
                    if (app.key !in known) list = addFirstFree(list, app, s)
                }
            }
            GridLogic.compactPages(list)
        }
        store.setKnownKeys(keys)
        store.seeded = true
    }

    private fun nextId(list: List<HomeItem>): Long = (list.maxOfOrNull { it.id } ?: 0L) + 1L

    private fun newAppItem(list: List<HomeItem>, app: AppEntry, page: Int, x: Int, y: Int) = HomeItem(
        id = nextId(list),
        type = ItemType.APP,
        page = page,
        x = x,
        y = y,
        pkg = app.component.packageName,
        cls = app.component.className,
        userSerial = app.serial,
    )

    private fun addFirstFree(list: List<HomeItem>, app: AppEntry, s: LauncherSettings): List<HomeItem> {
        val spot = GridLogic.firstFree(list, 1, 1, s, 0) ?: return list
        return list + newAppItem(list, app, spot.first, spot.second, spot.third)
    }

    /** İlk açılış: dock'a varsayılan uygulamalar, geri kalan her şey ana ekrana. */
    private fun seed(apps: List<AppEntry>, s: LauncherSettings): List<HomeItem> {
        var list = emptyList<HomeItem>()
        val dock = defaultDock(apps)
        dock.forEachIndexed { i, app -> list = list + newAppItem(list, app, DOCK, i, 0) }
        val dockKeys = dock.map { it.key }.toSet()
        for (app in apps) {
            if (app.key !in dockKeys) list = addFirstFree(list, app, s)
        }
        return list
    }

    // Dock: telefon, mesaj, tarayıcı, kamera için sistemin varsayılan uygulamaları
    private fun defaultDock(apps: List<AppEntry>): List<AppEntry> {
        val pm = ctx.packageManager
        val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())

        val dialerPkg = ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        val dialer = apps.firstOrNull { it.component.packageName == dialerPkg }

        val intents = listOf(
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE),
        )
        val others = intents.mapNotNull { intent ->
            val pkg = pm.resolveActivity(intent, flags)?.activityInfo?.packageName
            apps.firstOrNull { it.component.packageName == pkg }
        }
        return (listOfNotNull(dialer) + others).distinct().take(DOCK_SLOTS)
    }

    // ───────────────────────── Düzen işlemleri ─────────────────────────

    private fun mutate(transform: (List<HomeItem>) -> List<HomeItem>) {
        _items.update { transform(it) }
        store.saveItems(_items.value)
    }

    fun launchApp(app: AppEntry) {
        try {
            launcherApps.startMainActivity(app.component, app.user, null, null)
        } catch (e: Exception) {
            // uygulama açılamadı, sessizce geç
        }
    }

    fun appInfo(app: AppEntry) {
        try {
            launcherApps.startAppDetailsActivity(app.component, app.user, null, null)
        } catch (e: Exception) {
            // ignore
        }
    }

    fun uninstall(app: AppEntry) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.component.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            // ignore
        }
    }

    /** Çekmeceden ana ekrana ekler. Kullanıcıya gösterilecek mesajı döndürür. */
    fun addAppToHome(app: AppEntry): String {
        val s = _settings.value
        if (_items.value.any { it.type == ItemType.APP && it.page != DOCK && it.appKey == app.key }) {
            return "Zaten ana ekranda"
        }
        var added = false
        mutate { list ->
            val spot = GridLogic.firstFree(list, 1, 1, s, currentPage)
            if (spot == null) {
                list
            } else {
                added = true
                list + newAppItem(list, app, spot.first, spot.second, spot.third)
            }
        }
        return if (added) "Ana ekrana eklendi" else "Ana ekranda boş yer yok"
    }

    /** Öğeyi (sayfa, x, y) konumuna taşır; doluysa yer değiştirir veya en yakın boşa koyar. */
    fun placeItem(id: Long, page: Int, x: Int, y: Int) {
        val s = _settings.value
        mutate { list ->
            val item = list.firstOrNull { it.id == id } ?: return@mutate list
            if (page == DOCK && item.type != ItemType.APP) return@mutate list

            val (cols, rows) = GridLogic.dims(page, s)
            val sx = if (page == DOCK) 1 else item.spanX
            val sy = if (page == DOCK) 1 else item.spanY
            val tx = x.coerceIn(0, max(cols - sx, 0))
            val ty = y.coerceIn(0, max(rows - sy, 0))
            val occupants = GridLogic.occupants(list, page, tx, ty, sx, sy, id)

            val result: List<HomeItem> = when {
                GridLogic.isFree(list, page, tx, ty, sx, sy, cols, rows, id) ->
                    list.map {
                        if (it.id == id) it.copy(page = page, x = tx, y = ty, spanX = sx, spanY = sy) else it
                    }

                item.type == ItemType.APP && occupants.size == 1 &&
                    occupants[0].type == ItemType.APP &&
                    occupants[0].spanX == 1 && occupants[0].spanY == 1 -> {
                    // iki uygulama yer değiştirir
                    val other = occupants[0]
                    list.map {
                        when (it.id) {
                            id -> it.copy(page = page, x = tx, y = ty)
                            other.id -> it.copy(page = item.page, x = item.x, y = item.y)
                            else -> it
                        }
                    }
                }

                else -> {
                    val near = GridLogic.nearestFree(list, page, tx, ty, sx, sy, cols, rows, id)
                    if (near == null) {
                        list
                    } else {
                        list.map {
                            if (it.id == id) {
                                it.copy(page = page, x = near.first, y = near.second, spanX = sx, spanY = sy)
                            } else {
                                it
                            }
                        }
                    }
                }
            }
            GridLogic.compactPages(result)
        }
    }

    fun removeItem(id: Long) {
        val item = _items.value.firstOrNull { it.id == id } ?: return
        if (item.type == ItemType.WIDGET) widgets.host.deleteAppWidgetId(item.widgetId)
        mutate { list -> GridLogic.compactPages(list.filter { it.id != id }) }
    }

    // ───────────────────────── Widget ─────────────────────────

    /** Bağlanmış bir widget'ı ana ekrana yerleştirir. Yer yoksa false döner. */
    fun addWidget(widgetId: Int): Boolean {
        val info = widgets.manager.getAppWidgetInfo(widgetId) ?: return false
        val s = _settings.value
        val screenW = ctx.resources.displayMetrics.widthPixels.toFloat()
        val cw = if (cellWidthPx > 0f) cellWidthPx else screenW / s.columns
        val ch = if (cellHeightPx > 0f) cellHeightPx else cw * 1.2f

        var sx = if (info.targetCellWidth > 0) info.targetCellWidth else ceil(info.minWidth / cw).toInt()
        var sy = if (info.targetCellHeight > 0) info.targetCellHeight else ceil(info.minHeight / ch).toInt()
        sx = sx.coerceIn(1, s.columns)
        sy = sy.coerceIn(1, s.rows)

        var added = false
        mutate { list ->
            val spot = GridLogic.firstFree(list, sx, sy, s, currentPage)
            if (spot == null) {
                list
            } else {
                added = true
                list + HomeItem(
                    id = nextId(list),
                    type = ItemType.WIDGET,
                    page = spot.first,
                    x = spot.second,
                    y = spot.third,
                    spanX = sx,
                    spanY = sy,
                    widgetId = widgetId,
                )
            }
        }
        return added
    }

    // ───────────────────────── Ayarlar ─────────────────────────

    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        val old = _settings.value
        val new = transform(old)
        _settings.value = new
        store.saveSettings(new)
        if (new.columns != old.columns || new.rows != old.rows) {
            mutate { normalize(it, new) }
        }
    }

    /** Izgara küçülünce taşan öğeleri boş yerlere dağıtır. */
    private fun normalize(list: List<HomeItem>, s: LauncherSettings): List<HomeItem> {
        val kept = ArrayList<HomeItem>()
        kept.addAll(list.filter { it.page == DOCK })
        val home = list.filter { it.page != DOCK }
            .sortedWith(compareBy<HomeItem>({ it.page }, { it.y }, { it.x }))
        for (item in home) {
            val sx = item.spanX.coerceAtMost(s.columns)
            val sy = item.spanY.coerceAtMost(s.rows)
            if (GridLogic.isFree(kept, item.page, item.x, item.y, sx, sy, s.columns, s.rows)) {
                kept.add(item.copy(spanX = sx, spanY = sy))
            } else {
                val spot = GridLogic.firstFree(kept, sx, sy, s, item.page)
                if (spot != null) {
                    kept.add(item.copy(page = spot.first, x = spot.second, y = spot.third, spanX = sx, spanY = sy))
                }
            }
        }
        return GridLogic.compactPages(kept)
    }

    fun resetLayout() {
        val s = _settings.value
        _items.value.filter { it.type == ItemType.WIDGET }.forEach { widgets.host.deleteAppWidgetId(it.widgetId) }
        mutate { seed(_apps.value, s) }
    }

    /** Galeriden seçilen resmi küçültüp duvar kağıdı olarak kaydeder. */
    fun setWallpaper(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val resolver = ctx.contentResolver
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / sample > 2600) sample *= 2

                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                if (bitmap != null) {
                    File(ctx.filesDir, "wallpaper.jpg").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)
                    }
                    updateSettings { it.copy(customWallpaper = true, wallpaperVersion = it.wallpaperVersion + 1) }
                }
            } catch (e: Exception) {
                // okunamadı, mevcut duvar kağıdı kalır
            }
        }
    }
}
