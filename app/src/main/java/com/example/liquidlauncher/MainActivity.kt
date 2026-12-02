package com.example.liquidlauncher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf

class MainActivity : ComponentActivity() {

    private val vm: LauncherViewModel by viewModels()

    /** Home tuşuna her basışta artar; arayüz buna bakıp katmanları kapatır. */
    private val homeSignal = mutableIntStateOf(0)

    private var pendingWidgetId = -1

    // Widget'ı bağlamak için sistem izin penceresi gerekirse buradan döner
    private val bindLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            configureOrFinish(pendingWidgetId)
        } else {
            cancelPending()
        }
    }

    private val wallpaperPicker = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) vm.setWallpaper(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false

        // singleTask: Home'a basınca yeni intent gelir
        addOnNewIntentListener { homeSignal.intValue++ }

        setContent {
            LauncherRoot(
                vm = vm,
                homeSignal = homeSignal.intValue,
                onAddWidget = { info -> startAddWidget(info) },
                onPickWallpaper = {
                    wallpaperPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        vm.widgets.host.startListening()
    }

    override fun onStop() {
        super.onStop()
        vm.widgets.host.stopListening()
    }

    // ───────────────────────── Widget ekleme akışı ─────────────────────────
    // 1) kimlik ayır  2) bağla (gerekirse sistem izin penceresi)
    // 3) ayar ekranı varsa aç  4) ana ekrana yerleştir

    private fun startAddWidget(provider: AppWidgetProviderInfo) {
        val widgets = vm.widgets
        val id = widgets.host.allocateAppWidgetId()
        pendingWidgetId = id

        val bound = widgets.manager.bindAppWidgetIdIfAllowed(id, provider.profile, provider.provider, null)
        if (bound) {
            configureOrFinish(id)
        } else {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, provider.profile)
            }
            bindLauncher.launch(intent)
        }
    }

    private fun configureOrFinish(id: Int) {
        val info = vm.widgets.manager.getAppWidgetInfo(id)
        if (info != null && info.configure != null) {
            vm.widgets.host.startAppWidgetConfigureActivityForResult(this, id, 0, REQUEST_CONFIGURE, null)
        } else {
            finishAddWidget(id)
        }
    }

    private fun finishAddWidget(id: Int) {
        pendingWidgetId = -1
        if (!vm.addWidget(id)) {
            vm.widgets.host.deleteAppWidgetId(id)
            Toast.makeText(this, "Ana ekranda boş yer yok", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cancelPending() {
        if (pendingWidgetId != -1) {
            vm.widgets.host.deleteAppWidgetId(pendingWidgetId)
            pendingWidgetId = -1
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CONFIGURE) {
            val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) ?: pendingWidgetId
            if (resultCode == RESULT_OK && id != -1) {
                finishAddWidget(id)
            } else {
                cancelPending()
            }
        }
    }

    private companion object {
        const val REQUEST_CONFIGURE = 4001
    }
}
