package com.chesskit.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowInsets
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

class MainActivity : Activity() {

    companion object {
        private const val TAG = "ChessKit"

        /**
         * Virtual https origin backed by app assets. Serving the web app from
         * an https origin (instead of file://) is required for fetch() of the
         * Stockfish engines, sounds and locales, exactly like the https web
         * version of the app.
         */
        const val VIRTUAL_HOST = "appassets.androidplatform.net"
        const val BASE_URL = "https://$VIRTUAL_HOST/"

        private const val BACKGROUND_COLOR = "#121212"
    }

    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this)
        setupWebView()
        setContentView(webView)
        applyWindowInsets()

        if (savedInstanceState != null && webView.restoreState(savedInstanceState) != null) {
            // Navigation history restored.
        } else {
            webView.loadUrl(BASE_URL)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onPause() {
        webView.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (this::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.parseColor(BACKGROUND_COLOR))

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            // The app content comes from assets via the virtual https origin.
            allowFileAccess = false
            allowContentAccess = false
            // Let move/capture sounds play without a user gesture.
            mediaPlaybackRequiresUserGesture = false
        }

        val assetServer = AssetWebServer(this)

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url
                return when (url.scheme?.lowercase()) {
                    // Keep the app itself inside the WebView.
                    "http", "https" -> {
                        if (url.host == VIRTUAL_HOST) {
                            false
                        } else {
                            openExternally(url)
                            true
                        }
                    }
                    // Open external links (GitHub, mail, etc.) in the browser.
                    "mailto", "tel" -> {
                        openExternally(url)
                        true
                    }
                    // blob:, data:, about: — handled by the WebView itself.
                    else -> false
                }
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                // Only serve the app origin from assets; everything else
                // (Chess.com/Lichess APIs, Firebase, Sentry) goes to the network.
                if (request.url.host != VIRTUAL_HOST) return null
                return assetServer.serve(request)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                Log.d(
                    TAG,
                    "[web] ${message.message()} — ${message.sourceId()}:${message.lineNumber()}"
                )
                return true
            }
        }
    }

    /**
     * Edge-to-edge support: pad the WebView by system bars and cutouts
     * (mandatory behaviour when targeting Android 15+).
     */
    private fun applyWindowInsets() {
        webView.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                view.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom
                )
            }
            insets
        }
    }

    private fun openExternally(url: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No activity found to handle $url", e)
        }
    }
}
