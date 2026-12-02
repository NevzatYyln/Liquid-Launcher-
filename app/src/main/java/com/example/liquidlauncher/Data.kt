package com.example.liquidlauncher

import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import androidx.compose.ui.graphics.ImageBitmap
import org.json.JSONArray
import org.json.JSONObject

/** Dock'taki öğelerin page değeri. */
const val DOCK = -1
const val DOCK_SLOTS = 4
const val MAX_PAGES = 10

enum class ItemType { APP, WIDGET }

data class AppEntry(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val serial: Long,
    val icon: ImageBitmap,
) {
    val key: String get() = "${component.packageName}/${component.className}#$serial"
}

/** Ana ekrandaki veya dock'taki bir öğe (uygulama ya da widget). */
data class HomeItem(
    val id: Long,
    val type: ItemType,
    val page: Int,
    val x: Int,
    val y: Int,
    val spanX: Int = 1,
    val spanY: Int = 1,
    val pkg: String = "",
    val cls: String = "",
    val userSerial: Long = 0L,
    val widgetId: Int = -1,
) {
    val appKey: String get() = "$pkg/$cls#$userSerial"
}

data class LauncherSettings(
    val columns: Int = 4,
    val rows: Int = 5,
    val iconSizeDp: Int = 56,
    val showLabels: Boolean = true,
    val showClock: Boolean = true,
    val blurDp: Int = 10,
    val lensPct: Int = 100,
    val tintPct: Int = 12,
    val palette: Int = 0,
    val customWallpaper: Boolean = false,
    val wallpaperVersion: Int = 0,
)

// ───────────────────────── Kalıcı depolama ─────────────────────────

class Store(context: Context) {

    private val prefs = context.getSharedPreferences("launcher_state", Context.MODE_PRIVATE)

    var seeded: Boolean
        get() = prefs.getBoolean("seeded", false)
        set(value) {
            prefs.edit().putBoolean("seeded", value).apply()
        }

    fun knownKeys(): Set<String> = prefs.getStringSet("known", emptySet()) ?: emptySet()

    fun setKnownKeys(keys: Set<String>) {
        prefs.edit().putStringSet("known", keys.toSet()).apply()
    }

    fun loadItems(): List<HomeItem> {
        val raw = prefs.getString("items", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.getJSONObject(i).toItem() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveItems(items: List<HomeItem>) {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("items", arr.toString()).apply()
    }

    fun loadSettings(): LauncherSettings {
        val d = LauncherSettings()
        return LauncherSettings(
            columns = prefs.getInt("columns", d.columns),
            rows = prefs.getInt("rows", d.rows),
            iconSizeDp = prefs.getInt("iconSizeDp", d.iconSizeDp),
            showLabels = prefs.getBoolean("showLabels", d.showLabels),
            showClock = prefs.getBoolean("showClock", d.showClock),
            blurDp = prefs.getInt("blurDp", d.blurDp),
            lensPct = prefs.getInt("lensPct", d.lensPct),
            tintPct = prefs.getInt("tintPct", d.tintPct),
            palette = prefs.getInt("palette", d.palette),
            customWallpaper = prefs.getBoolean("customWallpaper", d.customWallpaper),
            wallpaperVersion = prefs.getInt("wallpaperVersion", d.wallpaperVersion),
        )
    }

    fun saveSettings(s: LauncherSettings) {
        prefs.edit()
            .putInt("columns", s.columns)
            .putInt("rows", s.rows)
            .putInt("iconSizeDp", s.iconSizeDp)
            .putBoolean("showLabels", s.showLabels)
            .putBoolean("showClock", s.showClock)
            .putInt("blurDp", s.blurDp)
            .putInt("lensPct", s.lensPct)
            .putInt("tintPct", s.tintPct)
            .putInt("palette", s.palette)
            .putBoolean("customWallpaper", s.customWallpaper)
            .putInt("wallpaperVersion", s.wallpaperVersion)
            .apply()
    }
}

private fun HomeItem.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("type", type.name)
    put("page", page)
    put("x", x)
    put("y", y)
    put("sx", spanX)
    put("sy", spanY)
    put("pkg", pkg)
    put("cls", cls)
    put("user", userSerial)
    put("wid", widgetId)
}

private fun JSONObject.toItem(): HomeItem = HomeItem(
    id = getLong("id"),
    type = ItemType.valueOf(getString("type")),
    page = getInt("page"),
    x = getInt("x"),
    y = getInt("y"),
    spanX = optInt("sx", 1),
    spanY = optInt("sy", 1),
    pkg = optString("pkg"),
    cls = optString("cls"),
    userSerial = optLong("user", 0L),
    widgetId = optInt("wid", -1),
)

// ───────────────────────── Izgara mantığı ─────────────────────────

object GridLogic {

    private fun overlaps(o: HomeItem, x: Int, y: Int, sx: Int, sy: Int): Boolean =
        o.x < x + sx && x < o.x + o.spanX && o.y < y + sy && y < o.y + o.spanY

    fun dims(page: Int, s: LauncherSettings): Pair<Int, Int> =
        if (page == DOCK) DOCK_SLOTS to 1 else s.columns to s.rows

    fun isFree(
        items: List<HomeItem>, page: Int, x: Int, y: Int, sx: Int, sy: Int,
        cols: Int, rows: Int, ignoreId: Long = -1L,
    ): Boolean {
        if (x < 0 || y < 0 || x + sx > cols || y + sy > rows) return false
        return items.none { it.page == page && it.id != ignoreId && overlaps(it, x, y, sx, sy) }
    }

    fun occupants(
        items: List<HomeItem>, page: Int, x: Int, y: Int, sx: Int, sy: Int, ignoreId: Long,
    ): List<HomeItem> =
        items.filter { it.page == page && it.id != ignoreId && overlaps(it, x, y, sx, sy) }

    /** Hedef hücreye en yakın boş alan (aynı sayfada). */
    fun nearestFree(
        items: List<HomeItem>, page: Int, px: Int, py: Int, sx: Int, sy: Int,
        cols: Int, rows: Int, ignoreId: Long = -1L,
    ): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestDist = Int.MAX_VALUE
        for (y in 0..(rows - sy)) {
            for (x in 0..(cols - sx)) {
                if (isFree(items, page, x, y, sx, sy, cols, rows, ignoreId)) {
                    val d = (x - px) * (x - px) + (y - py) * (y - py)
                    if (d < bestDist) {
                        bestDist = d
                        best = x to y
                    }
                }
            }
        }
        return best
    }

    /** İlk boş yer: (sayfa, x, y). Önce startPage'den başlar, sonra baştan dener. */
    fun firstFree(
        items: List<HomeItem>, sx: Int, sy: Int, s: LauncherSettings, startPage: Int = 0,
    ): Triple<Int, Int, Int>? {
        val start = startPage.coerceIn(0, MAX_PAGES - 1)
        val order = (start until MAX_PAGES).toList() + (0 until start).toList()
        for (page in order) {
            for (y in 0..(s.rows - sy)) {
                for (x in 0..(s.columns - sx)) {
                    if (isFree(items, page, x, y, sx, sy, s.columns, s.rows)) {
                        return Triple(page, x, y)
                    }
                }
            }
        }
        return null
    }

    /** Boş kalan sayfaları kapatıp sayfa numaralarını ardışık yapar. */
    fun compactPages(list: List<HomeItem>): List<HomeItem> {
        val used = list.filter { it.page != DOCK }.map { it.page }.distinct().sorted()
        val remap = HashMap<Int, Int>()
        used.forEachIndexed { index, page -> remap[page] = index }
        return list.map { if (it.page == DOCK) it else it.copy(page = remap[it.page] ?: it.page) }
    }
}
