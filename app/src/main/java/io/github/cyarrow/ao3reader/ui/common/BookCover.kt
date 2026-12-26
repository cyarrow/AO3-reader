package io.github.cyarrow.ao3reader.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.data.LibraryEntry
import io.github.cyarrow.ao3reader.ui.theme.BookSerif

private const val COVER_RATIO = 480f / 704f

/** Below this width a title cannot be read, so the pattern fills the cover instead. */
private val MinTitleWidth = 72.dp

@Composable
fun BookCover(e: LibraryEntry, cloths: Map<String, Cloth>, modifier: Modifier = Modifier) = BookCover(
    title = e.title,
    design = remember(e.fandoms, e.relationships, e.authors, cloths) { coverDesign(e.fandoms, e.relationships, e.authors, cloths) },
    rating = e.rating,
    progress = when {
        e.isFinished -> 1f
        e.lastReadAt > 0 -> e.fraction
        else -> null
    },
    modifier = modifier,
)

/**
 * A cloth-bound book. The cloth is one grayscale Blender render (design/blender/cover_cloth.py) dyed at draw
 * time. The ribbon hangs as far down as the reader has read, in the color of the AO3 rating; no ribbon means
 * not started. Decorative: every screen repeats the same facts as text.
 */
@Composable
fun BookCover(title: String, design: CoverDesign, rating: String, progress: Float?, modifier: Modifier = Modifier) {
    val cloth = ImageBitmap.imageResource(R.drawable.cover_cloth)
    // Slightly dimmed on dark surfaces so a shelf of covers does not glare at night.
    val dim = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) 0.18f else 0f
    val clothColor = lerp(Color(design.cloth.color), Color.Black, dim)
    val foil = lerp(Color(design.cloth.foil), Color.Black, dim)
    val ribbon = lerp(if (rating.isBlank()) Color(0xFFE8E0D0) else ratingBadge(rating).second, Color.Black, dim)

    BoxWithConstraints(
        modifier.aspectRatio(COVER_RATIO).shadow(3.dp, RoundedCornerShape(3.dp)).clearAndSetSemantics {},
    ) {
        val width = maxWidth
        val titled = width >= MinTitleWidth
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val w = size.width
                val h = size.height
                val line = Stroke((w * 0.008f).coerceAtLeast(1f))
                val frame = Rect(w * 0.17f, h * 0.06f, w * 0.93f, h * 0.94f)
                val top = if (titled) h * 0.41f else frame.top
                val inset = w * 0.03f
                val panel = Rect(frame.left + inset, top + inset, frame.right - inset, frame.bottom - inset)
                val pattern = motifPath(design.motif, panel, columns = if (titled) 5 else 3)
                val ribbonWidth = w * 0.09f
                val ribbonLeft = w * 0.78f
                val ribbonPath = progress?.let {
                    val end = h * (0.10f + 0.86f * it.coerceIn(0f, 1f))
                    Path().apply {
                        moveTo(ribbonLeft, 0f)
                        lineTo(ribbonLeft + ribbonWidth, 0f)
                        lineTo(ribbonLeft + ribbonWidth, end)
                        lineTo(ribbonLeft + ribbonWidth / 2, end - ribbonWidth * 0.6f)
                        lineTo(ribbonLeft, end)
                        close()
                    }
                }
                onDrawBehind {
                    drawImage(
                        cloth, dstSize = IntSize(w.toInt(), h.toInt()),
                        colorFilter = ColorFilter.tint(clothColor, BlendMode.Modulate),
                    )
                    drawRect(foil, frame.topLeft, frame.size, style = line, alpha = 0.85f)
                    clipRect(panel.left, panel.top, panel.right, panel.bottom) {
                        drawPath(pattern, foil, style = line, alpha = 0.8f)
                    }
                    if (ribbonPath != null) {
                        // A dark edge keeps the ribbon visible on cloth of a similar color.
                        drawPath(ribbonPath, Color.Black, style = Stroke(line.width * 2), alpha = 0.3f)
                        drawPath(ribbonPath, ribbon)
                    }
                }
            },
        )
        if (titled) {
            // Part of the artwork: sized by the cover, not by the system font scale.
            val fontSize = with(LocalDensity.current) { (width * coverTitleScale(title)).toSp() }
            Box(
                Modifier.offset(x = width * 0.20f, y = maxHeight * 0.09f).width(width * 0.56f).height(maxHeight * 0.31f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    title, color = foil, fontFamily = BookSerif, fontWeight = FontWeight.Bold, fontSize = fontSize,
                    lineHeight = fontSize * 1.22f, letterSpacing = fontSize * 0f, textAlign = TextAlign.Center,
                    maxLines = 5, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The motif repeated over [area]; built once per size, then drawn as a single path. */
private fun motifPath(motif: Motif, area: Rect, columns: Int): Path = Path().apply {
    val cell = area.width / columns
    val rowHeight = if (motif == Motif.Waves) cell * 0.5f else cell * 0.8f
    val rows = (area.height / rowHeight).toInt() + 1
    for (r in 0 until rows) for (c in -1..columns) {
        val odd = r % 2 == 1
        val x = area.left + c * cell
        val y = area.top + r * rowHeight
        val cx = x + cell / 2
        val cy = y + rowHeight / 2
        when (motif) {
            Motif.Lattice -> {
                moveTo(x, cy); lineTo(cx, y); lineTo(x + cell, cy); lineTo(cx, y + rowHeight); close()
            }
            Motif.Rain -> {
                val s = x + if (odd) cell * 0.5f else 0f
                moveTo(s + cell * 0.3f, y + rowHeight * 0.1f); lineTo(s + cell * 0.1f, y + rowHeight * 0.85f)
            }
            Motif.Waves -> {
                val s = cx + if (odd) cell / 2 else 0f
                for (k in 1..3) {
                    val radius = cell / 2 * k / 3
                    arcTo(Rect(Offset(s, y + rowHeight), radius), 180f, 180f, forceMoveTo = true)
                }
            }
            Motif.Diamonds -> for (k in listOf(0.46f, 0.22f)) {
                moveTo(cx - cell * k, cy); lineTo(cx, cy - rowHeight * k); lineTo(cx + cell * k, cy); lineTo(cx, cy + rowHeight * k); close()
            }
            Motif.Leaves -> {
                moveTo(cx, y + rowHeight * 0.9f); lineTo(cx, y + rowHeight * 0.45f)
                for (side in listOf(-1f, 1f)) {
                    moveTo(cx, y + rowHeight * 0.6f)
                    quadraticTo(cx + side * cell * 0.05f, y + rowHeight * 0.15f, cx + side * cell * 0.32f, y + rowHeight * 0.12f)
                    quadraticTo(cx + side * cell * 0.34f, y + rowHeight * 0.55f, cx, y + rowHeight * 0.6f)
                }
            }
            Motif.Letters -> {
                val box = Rect(Offset(cx - cell * 0.36f, cy - rowHeight * 0.3f), Size(cell * 0.72f, rowHeight * 0.6f))
                addRect(box)
                moveTo(box.left, box.top); lineTo(cx, cy + rowHeight * 0.05f); lineTo(box.right, box.top)
            }
            Motif.Stars -> {
                val s = cx + if (odd) cell / 2 else 0f
                val r1 = cell * 0.3f
                val r2 = cell * 0.07f
                moveTo(s, cy - r1); lineTo(s + r2, cy - r2); lineTo(s + r1, cy); lineTo(s + r2, cy + r2)
                lineTo(s, cy + r1); lineTo(s - r2, cy + r2); lineTo(s - r1, cy); lineTo(s - r2, cy - r2); close()
            }
            Motif.Bricks -> {
                val s = x + if (odd) cell / 2 else 0f
                moveTo(x, y); lineTo(x + cell, y); moveTo(s, y); lineTo(s, y + rowHeight)
            }
        }
    }
}
