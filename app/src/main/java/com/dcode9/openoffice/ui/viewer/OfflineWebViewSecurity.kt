package com.dcode9.openoffice.ui.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream

/**
 * Creates a hardened, 100% offline WebView using WebViewAssetLoader.
 *
 * IMPORTANT: `blockNetworkLoads` MUST remain `false` so Chromium routes
 * `https://appassets.androidplatform.net/...` into `shouldInterceptRequest`.
 * Offline isolation is enforced strictly inside `shouldInterceptRequest` by
 * rejecting every host other than `appassets.androidplatform.net` with HTTP 403.
 */
object OfflineWebViewSecurity {

    const val ASSET_HOST = "appassets.androidplatform.net"

    @SuppressLint("SetJavaScriptEnabled")
    fun createOfflineWebView(
        context: Context,
        docPathName: String,
        docMimeType: String,
        docFile: File,
        allowZoomControls: Boolean = true
    ): WebView {
        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain(ASSET_HOST)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .addPathHandler("/doc/") { path ->
                if (path == docPathName && docFile.exists()) {
                    runCatching {
                        WebResourceResponse(
                            docMimeType,
                            null,
                            200,
                            "OK",
                            mapOf(
                                "Access-Control-Allow-Origin" to "https://$ASSET_HOST",
                                "Cache-Control" to "no-store"
                            ),
                            FileInputStream(docFile)
                        )
                    }.getOrNull()
                } else {
                    null
                }
            }
            .build()

        return WebView(context).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                blockNetworkLoads = false // Required for WebViewAssetLoader; external hosts blocked below
                builtInZoomControls = allowZoomControls
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
            }
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse {
                    val uri = request.url
                    if (uri.host != ASSET_HOST) {
                        return WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            403,
                            "Offline Blocked",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    return assetLoader.shouldInterceptRequest(uri)
                        ?: WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            404,
                            "Not Found",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0))
                        )
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean = true
            }
        }
    }
}
