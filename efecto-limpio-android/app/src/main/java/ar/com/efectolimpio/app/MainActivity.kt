package ar.com.efectolimpio.app

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.webkit.*
import android.widget.*
import android.graphics.Typeface
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private var pendingGeoOrigin: String? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null
    private val geoPermissionRequestCode = 7301
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val fileChooserRequestCode = 7101
    private lateinit var status: LinearLayout
    private lateinit var message: TextView
    private lateinit var retry: Button
    private val appUrl = "https://daniramirez0979-rgb.github.io/mi-iptv-efecto/efecto-limpio/?appver=20261128-gps2"

    private inner class ShareBridge {
        @JavascriptInterface
        fun sharePdf(base64: String, filename: String): Boolean {
            return try {
                val dir = File(cacheDir, "shared").apply { mkdirs() }
                val safeName = filename.replace(Regex("[^A-Za-z0-9._-]"), "-").let { if (it.endsWith(".pdf")) it else "$it.pdf" }
                val file = File(dir, safeName)
                file.writeBytes(Base64.decode(base64, Base64.DEFAULT))
                val uri = FileProvider.getUriForFile(this@MainActivity, "ar.com.efectolimpio.app.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = android.content.ClipData.newUri(contentResolver, "Catálogo Efecto Limpio", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runOnUiThread { startActivity(Intent.createChooser(send, "Compartir catálogo por WhatsApp")) }
                true
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this@MainActivity, "No se pudo abrir el menú para compartir: ${e.message ?: "error Android"}", Toast.LENGTH_LONG).show() }
                false
            }
        }

        @JavascriptInterface
        fun downloadPdf(base64: String, filename: String): Boolean {
            return try {
                val safeName = filename.replace(Regex("[^A-Za-z0-9._-]"), "-").let { if (it.endsWith(".pdf")) it else "$it.pdf" }
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("No se pudo crear el archivo en Descargas")
                contentResolver.openOutputStream(uri)?.use { it.write(Base64.decode(base64, Base64.DEFAULT)) }
                    ?: throw IllegalStateException("No se pudo guardar el PDF")
                values.clear()
                values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
                runOnUiThread { Toast.makeText(this@MainActivity, "Catálogo guardado en Descargas", Toast.LENGTH_LONG).show() }
                true
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this@MainActivity, "No se pudo guardar el catálogo: ${e.message ?: "error Android"}", Toast.LENGTH_LONG).show() }
                false
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        webView = WebView(this)
        webView.settings.javaScriptEnabled = true
        webView.addJavascriptInterface(ShareBridge(), "EfectoNative")
        webView.settings.domStorageEnabled = true
        webView.settings.databaseEnabled = true
        webView.settings.setGeolocationEnabled(true)
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.javaScriptCanOpenWindowsAutomatically = false
        webView.settings.loadsImagesAutomatically = true
        webView.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        webView.clearCache(true)
        webView.webChromeClient = object : WebChromeClient() {
            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                val trusted = origin == "https://daniramirez0979-rgb.github.io"
                if (!trusted) { callback.invoke(origin, false, false); return }
                val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (fine || coarse) { callback.invoke(origin, true, false); return }
                pendingGeoOrigin = origin
                pendingGeoCallback = callback
                requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), geoPermissionRequestCode)
            }
            override fun onShowFileChooser(view: WebView, filePathCallback: ValueCallback<Array<Uri>>, fileChooserParams: FileChooserParams): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                return try { startActivityForResult(fileChooserParams.createIntent(), fileChooserRequestCode); true }
                catch (e: Exception) { this@MainActivity.filePathCallback?.onReceiveValue(null); this@MainActivity.filePathCallback = null; Toast.makeText(this@MainActivity, "No se pudo abrir la galería.", Toast.LENGTH_LONG).show(); false }
            }
        }
        status = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(32,32,32,32); setBackgroundColor(Color.rgb(239,249,255)) }
        val brand = TextView(this).apply { text = "EFECTO LIMPIO"; textSize = 27f; setTextColor(Color.rgb(5,65,125)); typeface = Typeface.create("sans-serif",Typeface.BOLD_ITALIC); gravity = Gravity.CENTER }
        message = TextView(this).apply { text = "Abriendo el panel de administración…"; textSize = 16f; setTextColor(Color.rgb(30,75,100)); gravity = Gravity.CENTER; setPadding(0,18,0,18) }
        retry = Button(this).apply { text = "Volver a intentar"; visibility = View.GONE; setOnClickListener { showLoading(); webView.loadUrl(appUrl) } }
        status.addView(brand); status.addView(message); status.addView(ProgressBar(this).apply { isIndeterminate = true }); status.addView(retry)
        root.addView(webView,FrameLayout.LayoutParams(-1,-1)); root.addView(status,FrameLayout.LayoutParams(-1,-1)); setContentView(root)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) { showLoading() }
            override fun onPageCommitVisible(view: WebView, url: String) { status.visibility = View.GONE }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) { if (request.isForMainFrame) showFailure("No se pudo abrir el panel. Revisá tu conexión a internet y volvé a intentar.") }
            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) { if (request.isForMainFrame) showFailure("El servidor respondió con error (${response.statusCode}). Probá nuevamente en unos instantes.") }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri=request.url; val host=uri.host ?: return true
                if (host == "daniramirez0979-rgb.github.io" || host.endsWith(".supabase.co") || host == "cdn.jsdelivr.net") return false
                if (uri.scheme == "https") { startActivity(Intent(Intent.ACTION_VIEW,uri)); return true }
                return true
            }
        }
        webView.clearHistory()
        webView.loadUrl(appUrl)
    }
    private fun showLoading() { status.visibility=View.VISIBLE; message.text="Abriendo el panel de administración…"; retry.visibility=View.GONE }
    private fun showFailure(text:String) { status.visibility=View.VISIBLE; message.text=text; retry.visibility=View.VISIBLE }
    @Deprecated("Deprecated in Android API; retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == fileChooserRequestCode) { val callback=filePathCallback; filePathCallback=null; callback?.onReceiveValue(if(resultCode==Activity.RESULT_OK) WebChromeClient.FileChooserParams.parseResult(resultCode,data) else null); return }
        super.onActivityResult(requestCode,resultCode,data)
    }
    @Deprecated("Deprecated in Android API; retained for compatibility")
    override fun onBackPressed() { if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed() }
    override fun onSaveInstanceState(outState:Bundle) { if (::webView.isInitialized) webView.saveState(outState); super.onSaveInstanceState(outState) }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == geoPermissionRequestCode) {
            val granted = grantResults.any { it == PackageManager.PERMISSION_GRANTED }
            pendingGeoCallback?.invoke(pendingGeoOrigin ?: "", granted, false)
            pendingGeoCallback = null
            pendingGeoOrigin = null
            if (!granted) Toast.makeText(this, "Habilitá el permiso de ubicación para guardar el domicilio con GPS.", Toast.LENGTH_LONG).show()
            return
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }
    override fun onDestroy() { pendingGeoCallback?.invoke(pendingGeoOrigin ?: "", false, false); pendingGeoCallback=null; pendingGeoOrigin=null; filePathCallback?.onReceiveValue(null); filePathCallback=null; if (::webView.isInitialized) webView.destroy(); super.onDestroy() }
}
