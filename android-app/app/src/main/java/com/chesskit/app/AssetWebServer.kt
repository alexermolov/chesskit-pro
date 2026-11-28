package com.chesskit.app

import android.content.Context
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * Serves the static Next.js export (copied to assets/web by the
 * `importWebApp` Gradle task) under the virtual https origin.
 *
 * Mirrors the Electron file protocol handler:
 *  - exact asset match,
 *  - retry without the locale prefix (/ru/play -> /play),
 *  - directory index (/play/ -> /play/index.html),
 *  - SPA fallback to index.html for document requests.
 */
class AssetWebServer(private val context: Context) {

    companion object {
        private const val ASSET_ROOT = "web"
        private const val INDEX_HTML = "/index.html"

        /** Locales supported by the web app (see next.config.ts). */
        private val LOCALE_PREFIX_REGEX = Regex("^/(?:en|ru|es|it|de|fr|nl)/")

        private val MIME_TYPES = mapOf(
            "html" to "text/html",
            "htm" to "text/html",
            "js" to "text/javascript",
            "mjs" to "text/javascript",
            "css" to "text/css",
            "json" to "application/json",
            "webmanifest" to "application/manifest+json",
            "wasm" to "application/wasm",
            "nnue" to "application/octet-stream",
            "png" to "image/png",
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "gif" to "image/gif",
            "bmp" to "image/bmp",
            "webp" to "image/webp",
            "svg" to "image/svg+xml",
            "ico" to "image/x-icon",
            "mp3" to "audio/mpeg",
            "wav" to "audio/wav",
            "ogg" to "audio/ogg",
            "woff" to "font/woff",
            "woff2" to "font/woff2",
            "ttf" to "font/ttf",
            "otf" to "font/otf",
            "txt" to "text/plain",
            "xml" to "application/xml"
        )
    }

    fun serve(request: WebResourceRequest): WebResourceResponse {
        val rawPath = request.url.path ?: "/"
        val path = if (rawPath.endsWith("/")) rawPath + INDEX_HTML else rawPath

        // 1. Exact asset match.
        openAsset(path)?.let { return respond(path, it) }

        // 2. Retry without the locale prefix (like the Electron handler).
        val withoutLocale = LOCALE_PREFIX_REGEX.replaceFirst(path, "/")
        if (withoutLocale != path) {
            openAsset(withoutLocale)?.let { return respond(withoutLocale, it) }
        }

        // 3. Directory index: /play -> /play/index.html.
        if (!hasExtension(path)) {
            val indexPath = path + INDEX_HTML
            openAsset(indexPath)?.let { return respond(indexPath, it) }
        }

        // 4. SPA fallback to index.html for document navigations.
        if (isDocumentRequest(request)) {
            openAsset(INDEX_HTML)?.let { return respond(INDEX_HTML, it) }
        }

        return notFound()
    }

    private fun openAsset(path: String): InputStream? {
        // Reject path traversal attempts early.
        if (path.contains("..")) return null
        val relative = path.trimStart('/')
        return try {
            context.assets.open("$ASSET_ROOT/$relative")
        } catch (e: FileNotFoundException) {
            null
        }
    }

    private fun respond(path: String, stream: InputStream): WebResourceResponse {
        val mime = mimeFor(path)
        val headers = mutableMapOf<String, String>()

        // NOTE: do NOT send Cross-Origin-Opener-Policy / Embedder-Policy here.
        // The WebView does not support cross-origin isolation anyway
        // (crossOriginIsolated stays false, SharedArrayBuffer is undefined),
        // but COEP require-corp does block dedicated worker scripts (the
        // Stockfish engines) with net::ERR_BLOCKED_BY_RESPONSE, silently
        // breaking the analyzer. The app falls back to single-threaded
        // engines on its own.

        // Declare that everything this server returns is same-origin only
        // (safe: the server only serves the app's own assets).
        headers["Cross-Origin-Resource-Policy"] = "same-origin"

        val encoding = if (mime.startsWith("text/") || mime == "application/json") {
            "utf-8"
        } else {
            null
        }

        // The Electron build (build:electron) rewrites absolute paths to
        // relative ones, which only work from the root document. Restore
        // absolute paths so subpages (/play/) and CSS files work as well.
        // For a plain `npm run build` export these replacements are no-ops.
        val body = if (mime == "text/html" || mime == "text/css") {
            ByteArrayInputStream(patchRelativeUrls(stream.readBytes(), mime))
        } else {
            stream
        }

        return WebResourceResponse(mime, encoding, 200, "OK", headers, body)
    }

    private fun patchRelativeUrls(bytes: ByteArray, mime: String): ByteArray {
        val text = String(bytes, Charsets.UTF_8)
        val patched = if (mime == "text/css") {
            text.replace("url(./", "url(/")
        } else {
            text.replace("=\"./", "=\"/")
        }
        return patched.toByteArray(Charsets.UTF_8)
    }

    private fun notFound(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        404,
        "Not Found",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0))
    )

    private fun isDocumentRequest(request: WebResourceRequest): Boolean {
        val accept = request.requestHeaders?.get("Accept")
        if (accept != null) return accept.contains("text/html")
        // No Accept header — treat extension-less paths as documents.
        return !hasExtension(request.url.path ?: "/")
    }

    private fun hasExtension(path: String): Boolean {
        val name = path.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        return dot > 0 && dot < name.length - 1
    }

    private fun mimeFor(path: String): String {
        val extension = path.substringAfterLast('.', "").lowercase()
        MIME_TYPES[extension]?.let { return it }
        return MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
    }
}
