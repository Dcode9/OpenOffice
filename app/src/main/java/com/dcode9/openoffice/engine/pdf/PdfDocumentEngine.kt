package com.dcode9.openoffice.engine.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

data class PdfPageMetric(
    val index: Int,
    val widthPt: Int,
    val heightPt: Int
) {
    val aspectRatio: Float get() = if (heightPt > 0) widthPt.toFloat() / heightPt.toFloat() else 0.707f
}

/**
 * Thread-safe, hardware-native Android PdfRenderer wrapper with bounded LRU bitmap caching.
 */
class PdfDocumentEngine private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    val pageMetrics: List<PdfPageMetric>
) : Closeable {

    val pageCount: Int get() = pageMetrics.size
    private val renderMutex = Mutex()
    @Volatile
    private var isClosed = false

    private val bitmapCache: LruCache<String, Bitmap> = run {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val cacheSizeKb = (maxKb / 6).coerceIn(16 * 1024, 96 * 1024)
        object : LruCache<String, Bitmap>(cacheSizeKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed || pageIndex !in 0 until pageCount) return@withContext null
        val clampedWidth = targetWidthPx.coerceIn(240, 2400)
        val cacheKey = "${pageIndex}_$clampedWidth"
        bitmapCache.get(cacheKey)?.let { if (!it.isRecycled) return@withContext it }

        renderMutex.withLock {
            if (isClosed) return@withContext null
            bitmapCache.get(cacheKey)?.let { if (!it.isRecycled) return@withContext it }

            renderer.openPage(pageIndex).use { page ->
                val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                val targetHeight = (clampedWidth * ratio).toInt().coerceIn(240, 3600)
                val bitmap = Bitmap.createBitmap(clampedWidth, targetHeight, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmapCache.put(cacheKey, bitmap)
                bitmap
            }
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        bitmapCache.evictAll()
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }

    companion object {
        suspend fun open(file: File): PdfDocumentEngine = withContext(Dispatchers.IO) {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                val renderer = PdfRenderer(pfd)
                val metrics = List(renderer.pageCount) { idx ->
                    renderer.openPage(idx).use { page ->
                        PdfPageMetric(idx, page.width, page.height)
                    }
                }
                PdfDocumentEngine(pfd, renderer, metrics)
            } catch (e: Throwable) {
                runCatching { pfd.close() }
                throw e
            }
        }
    }
}
