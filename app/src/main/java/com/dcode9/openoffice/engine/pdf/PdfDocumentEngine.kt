package com.dcode9.openoffice.engine.pdf

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.dcode9.openoffice.MemoryTrimBus
import com.dcode9.openoffice.nativecore.RustCoreBridge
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

data class PdfOutlineItem(
    val title: String,
    val pageIndex: Int,
    val level: Int
)

data class PdfSearchHit(
    val pageIndex: Int,
    val snippet: String
)

/**
 * Hardware-native Android PdfRenderer + bounded LRU bitmap cache (connected to ComponentCallbacks2)
 * paired with Rust `lopdf` for metadata, TOC/outline extraction, and full-text search.
 */
class PdfDocumentEngine private constructor(
    private val file: File,
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    val pageMetrics: List<PdfPageMetric>,
    val title: String?,
    val author: String?,
    val outline: List<PdfOutlineItem>,
    val hasExtractableText: Boolean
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

    private val unregisterTrim = MemoryTrimBus.register { level ->
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            bitmapCache.evictAll()
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            bitmapCache.trimToSize(bitmapCache.maxSize() / 3)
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

    suspend fun searchText(query: String): List<PdfSearchHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val arr = RustCoreBridge.searchPdf(file.absolutePath, query, 80) ?: return@withContext emptyList()
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    PdfSearchHit(
                        pageIndex = obj.optInt("page_index", 0),
                        snippet = obj.optString("snippet", "")
                    )
                )
            }
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        unregisterTrim()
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
                val meta = RustCoreBridge.inspectPdf(file.absolutePath)
                val title = meta?.optString("title", "")?.takeIf { it.isNotBlank() }
                val author = meta?.optString("author", "")?.takeIf { it.isNotBlank() }
                val hasText = meta?.optBoolean("has_extractable_text", true) ?: true
                val outlineArr = meta?.optJSONArray("outline")
                val outline = buildList {
                    if (outlineArr != null) {
                        for (i in 0 until outlineArr.length()) {
                            val item = outlineArr.optJSONObject(i) ?: continue
                            add(
                                PdfOutlineItem(
                                    title = item.optString("title", ""),
                                    pageIndex = item.optInt("page_index", 0),
                                    level = item.optInt("level", 0)
                                )
                            )
                        }
                    }
                }
                PdfDocumentEngine(file, pfd, renderer, metrics, title, author, outline, hasText)
            } catch (e: Throwable) {
                runCatching { pfd.close() }
                throw e
            }
        }
    }
}
