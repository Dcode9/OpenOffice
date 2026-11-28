package com.dcode9.openoffice.nativecore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * JNI bridge into the compiled Rust `openoffice-core` native library
 * (`calamine` + `csv` + `lopdf` + `zip` + `quick-xml`).
 */
object RustCoreBridge {

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    init {
        isNativeLoaded = runCatching {
            System.loadLibrary("openoffice_core")
            true
        }.getOrDefault(false)
    }

    @JvmStatic
    external fun nativeVersion(): String

    @JvmStatic
    external fun nativeInspectExcel(path: String): String

    @JvmStatic
    external fun nativeLoadExcelSheet(path: String, sheetIndex: Int, maxRows: Int): String

    @JvmStatic
    external fun nativeInspectPdf(path: String): String

    @JvmStatic
    external fun nativeSearchPdf(path: String, query: String, maxHits: Int): String

    @JvmStatic
    external fun nativeParseWord(path: String): String

    @JvmStatic
    external fun nativeParsePptx(path: String): String

    fun engineInfo(): String = if (isNativeLoaded) {
        runCatching { nativeVersion() }.getOrDefault("openoffice-core 2.0.0 (Rust)")
    } else {
        "JVM Fallback Engine"
    }

    suspend fun inspectExcel(path: String): JSONObject? = withContext(Dispatchers.IO) {
        if (!isNativeLoaded) return@withContext null
        unwrapJson(nativeInspectExcel(path))
    }

    suspend fun loadExcelSheet(path: String, sheetIndex: Int, maxRows: Int = 4000): JSONObject? =
        withContext(Dispatchers.IO) {
            if (!isNativeLoaded) return@withContext null
            unwrapJson(nativeLoadExcelSheet(path, sheetIndex, maxRows))
        }

    suspend fun inspectPdf(path: String): JSONObject? = withContext(Dispatchers.IO) {
        if (!isNativeLoaded) return@withContext null
        unwrapJson(nativeInspectPdf(path))
    }

    suspend fun searchPdf(path: String, query: String, maxHits: Int = 80): org.json.JSONArray? =
        withContext(Dispatchers.IO) {
            if (!isNativeLoaded) return@withContext null
            runCatching {
                val root = JSONObject(nativeSearchPdf(path, query, maxHits))
                if (root.optBoolean("ok", false)) root.optJSONArray("data") else null
            }.getOrNull()
        }

    suspend fun parseWord(path: String): JSONObject? = withContext(Dispatchers.IO) {
        if (!isNativeLoaded) return@withContext null
        unwrapJson(nativeParseWord(path))
    }

    suspend fun parsePptx(path: String): JSONObject? = withContext(Dispatchers.IO) {
        if (!isNativeLoaded) return@withContext null
        unwrapJson(nativeParsePptx(path))
    }

    private fun unwrapJson(raw: String): JSONObject? = runCatching {
        val root = JSONObject(raw)
        if (root.optBoolean("ok", false)) root.optJSONObject("data") else null
    }.getOrNull()
}
