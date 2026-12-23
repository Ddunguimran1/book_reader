package com.bookreader.app.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.ui.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val W = 400
private const val H = 600

/** Ground and text colours of the covers on the design board. */
private val PAIRS = listOf(
    0x123A5C to 0xE8F1F7, 0x5D2140 to 0xFBE9F0, 0x2F5A3C to 0xEDF5E4, 0x7C1620 to 0xFDEBEA, 0xF0C05A to 0x3B2404, 0x0F5C55 to 0xE2F6F1,
    0x3F3685 to 0xEFEDFE, 0xA84424 to 0xFFF0E6, 0x1F6072 to 0xEEFAFC, 0x4A4A52 to 0xF3F1EC, 0x8A9B5C to 0x1F260C, 0xB9CBE0 to 0x14263C,
).map { (ground, ink) -> (0xFF000000.toInt() or ground) to (0xFF000000.toInt() or ink) }

fun generatedCover(context: Context, title: String, author: String?): Bitmap {
    val (ground, ink) = PAIRS[title.hashCode().mod(PAIRS.size)]
    val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(ground)
    fun text(words: String, font: Int, size: Float, lines: Int) = StaticLayout.Builder.obtain(
        words, 0, words.length,
        TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = size; typeface = ResourcesCompat.getFont(context, font) },
        W - 64,
    ).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
    canvas.translate(32f, 40f)
    val heading = text(title, R.font.instrument_serif, 60f, 6)
    heading.draw(canvas)
    if (!author.isNullOrBlank()) {
        canvas.translate(0f, heading.height + 14f)
        text(author, R.font.instrument_sans, 26f, 2).draw(canvas)
    }
    return bitmap
}

/** Any picture, cut to the 2:3 shape the carousel needs, with rounded corners. */
private fun Bitmap.toCoverShape(): Bitmap {
    val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, W.toFloat(), H.toFloat()), 16f, 16f, Path.Direction.CW) })
    val scale = maxOf(W / width.toFloat(), H / height.toFloat())
    val w = (W / scale).toInt().coerceIn(1, width)
    val h = (H / scale).toInt().coerceIn(1, height)
    canvas.drawBitmap(this, Rect((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2), Rect(0, 0, W, H), TextPaint(TextPaint.FILTER_BITMAP_FLAG))
    return out
}

private val covers = object : LruCache<String, ImageBitmap>(32 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

suspend fun loadCover(context: Context, book: Book): ImageBitmap {
    val key = book.fingerprint
    covers[key]?.let { return it }
    return withContext(Dispatchers.IO) {
        val stored = book.coverPath?.let(BitmapFactory::decodeFile)
        (stored ?: generatedCover(context, book.title, book.author)).toCoverShape().asImageBitmap().also { covers.put(key, it) }
    }
}

/** A cover that is only decoration: the words beside it name the book. */
@Composable
fun Cover(book: Book, modifier: Modifier = Modifier, corner: Dp = 6.dp) {
    val context = LocalContext.current.applicationContext
    val image by produceState(covers[book.fingerprint], book.fingerprint) { value = loadCover(context, book) }
    Box(modifier.aspectRatio(2f / 3f).clip(RoundedCornerShape(corner)).background(Palette.control)) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
