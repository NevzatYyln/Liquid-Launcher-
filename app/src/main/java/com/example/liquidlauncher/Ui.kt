package com.example.liquidlauncher

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import java.io.File

val BodyStyle = TextStyle(color = Color.White, fontSize = 16.sp)
val DimStyle = TextStyle(color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)

// ───────────────────────── Cam efektleri ─────────────────────────

/**
 * Liquid Glass yüzeyi: arkayı bulanıklaştırır, doygunluğu artırır,
 * kenarlarda ışığı kırar ve üstüne ince bir beyaz film çizer.
 */
fun Modifier.glass(backdrop: Backdrop, corner: Dp, s: LauncherSettings): Modifier {
    val lensAmount = s.lensPct / 100f
    val blurDp = s.blurDp
    val tint = s.tintPct / 100f
    return drawBackdrop(
        backdrop = backdrop,
        shape = { RoundedCornerShape(corner) },
        effects = {
            vibrancy()
            if (blurDp > 0) {
                blur(blurDp.dp.toPx())
            }
            if (lensAmount > 0f) {
                lens(
                    refractionHeight = (16f * lensAmount).dp.toPx(),
                    refractionAmount = (32f * lensAmount).dp.toPx(),
                )
            }
        },
        onDrawSurface = { drawRect(Color.White.copy(alpha = tint)) },
    )
}

/** Büyük paneller için: güçlü bulanıklık + koyu perde (kırılma yok). */
fun Modifier.frost(backdrop: Backdrop, corner: Dp, s: LauncherSettings, scrim: Float): Modifier {
    val blurDp = s.blurDp * 2 + 8
    return drawBackdrop(
        backdrop = backdrop,
        shape = { RoundedCornerShape(corner) },
        effects = {
            vibrancy()
            blur(blurDp.dp.toPx())
        },
        onDrawSurface = { drawRect(Color.Black.copy(alpha = scrim)) },
    )
}

// ───────────────────────── Duvar kağıdı ─────────────────────────

private class Palette(val base: Color, val a: Color, val b: Color, val c: Color)

private val palettes = listOf(
    Palette(Color(0xFF0A0F1F), Color(0xFF3D5AFE), Color(0xFF00BFA6), Color(0xFFFF6E4A)),
    Palette(Color(0xFF14091F), Color(0xFFFF5E7E), Color(0xFFFFB86B), Color(0xFF7C4DFF)),
    Palette(Color(0xFF06130F), Color(0xFF00C2A8), Color(0xFF2E7D32), Color(0xFFB2FF59)),
)

val PALETTE_NAMES = listOf("Gece", "Gün batımı", "Orman")

fun loadWallpaper(context: Context): ImageBitmap? {
    val file = File(context.filesDir, "wallpaper.jpg")
    if (!file.exists()) return null
    return BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
}

@Composable
fun Wallpaper(s: LauncherSettings, custom: ImageBitmap?, modifier: Modifier = Modifier) {
    if (custom != null) {
        Box(modifier) {
            Image(
                bitmap = custom,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
        }
    } else {
        val p = palettes[s.palette.coerceIn(0, palettes.lastIndex)]
        Box(
            modifier
                .background(p.base)
                .drawBehind {
                    fun blob(color: Color, cx: Float, cy: Float, r: Float) = drawRect(
                        Brush.radialGradient(
                            colors = listOf(color, Color.Transparent),
                            center = Offset(size.width * cx, size.height * cy),
                            radius = size.width * r,
                        ),
                    )
                    blob(p.a.copy(alpha = 0.70f), 0.15f, 0.12f, 0.90f)
                    blob(p.b.copy(alpha = 0.55f), 0.95f, 0.45f, 0.80f)
                    blob(p.c.copy(alpha = 0.50f), 0.20f, 0.95f, 0.85f)
                },
        )
    }
}

// ───────────────────────── Uygulama ikonu ─────────────────────────

/** Sadece görüntü: ikon + isteğe bağlı etiket. */
@Composable
fun AppIconBody(
    app: AppEntry,
    iconSizeDp: Int,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            bitmap = app.icon,
            contentDescription = app.label,
            modifier = Modifier.size(iconSizeDp.dp),
        )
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
                modifier = Modifier.padding(top = 4.dp).widthIn(max = 80.dp),
            )
        }
    }
}

/** Dokunulabilir ikon: basınca yaylanarak küçülür. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIcon(
    app: AppEntry,
    iconSizeDp: Int,
    showLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "press",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AppIconBody(app, iconSizeDp, showLabel)
    }
}
