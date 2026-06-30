package com.example.powerbuttonassistant.avatar

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.IOException

const val AVATAR_WEB_HOST = "avatar.local"
const val AVATAR_WEB_URL = "https://$AVATAR_WEB_HOST/index.html"

class AvatarAssetWebViewClient(
    context: Context,
    private val onAvatarPageFinished: (() -> Unit)? = null,
) : WebViewClient() {
    private val appContext = context.applicationContext

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?,
    ): WebResourceResponse? {
        val url = request?.url ?: return null
        if (url.host != AVATAR_WEB_HOST) return null

        val requestedPath = url.path?.removePrefix("/")?.ifBlank { "index.html" } ?: "index.html"
        if (requestedPath == "favicon.ico") {
            return WebResourceResponse(
                "image/x-icon",
                null,
                204,
                "No Content",
                mapOf("Cache-Control" to "no-store"),
                ByteArray(0).inputStream(),
            )
        }

        if (requestedPath.startsWith("user-model/")) {
            val stream = AvatarModelStore.openImportedFile(appContext, requestedPath)
            return if (stream != null) {
                WebResourceResponse(
                    mimeTypeFor(requestedPath),
                    null,
                    stream,
                ).apply {
                    responseHeaders = mapOf(
                        "Access-Control-Allow-Origin" to "*",
                        "Cache-Control" to "no-store",
                    )
                }
            } else {
                notFound("Missing imported model $requestedPath")
            }
        }

        val assetPath = "avatar/$requestedPath"
        return try {
            val stream = appContext.assets.open(assetPath)
            WebResourceResponse(
                mimeTypeFor(assetPath),
                if (assetPath.endsWith(".vrm")) null else "UTF-8",
                stream,
            ).apply {
                responseHeaders = mapOf(
                    "Access-Control-Allow-Origin" to "*",
                    "Cache-Control" to "no-store",
                )
            }
        } catch (error: IOException) {
            notFound("Missing $assetPath")
        }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        onAvatarPageFinished?.invoke()
    }

    private fun mimeTypeFor(assetPath: String): String =
        when {
            assetPath.endsWith(".html") -> "text/html"
            assetPath.endsWith(".js") -> "application/javascript"
            assetPath.endsWith(".css") -> "text/css"
            assetPath.endsWith(".vrm") -> "model/gltf-binary"
            assetPath.endsWith(".glb") -> "model/gltf-binary"
            assetPath.endsWith(".gltf") -> "model/gltf+json"
            assetPath.endsWith(".bin") -> "application/octet-stream"
            assetPath.endsWith(".png") -> "image/png"
            assetPath.endsWith(".jpg") || assetPath.endsWith(".jpeg") -> "image/jpeg"
            assetPath.endsWith(".json") -> "application/json"
            else -> "application/octet-stream"
        }

    private fun notFound(message: String): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "UTF-8",
            404,
            "Not Found",
            mapOf("Cache-Control" to "no-store"),
            message.byteInputStream(),
        )
}
