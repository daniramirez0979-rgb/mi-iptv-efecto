package com.efectolimpio.miiptvefecto

import android.net.Uri
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Intent
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.IOException
import java.io.File
import java.io.FileOutputStream
import android.content.pm.ActivityInfo
import android.view.View
import android.view.WindowManager
import android.os.Bundle
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.common.MimeTypes
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

private val Navy = Color(0xFF071827)
private val Panel = Color(0xFF102A40)
private val Panel2 = Color(0xFF15364F)
private val Cyan = Color(0xFF27C4D9)
private val White = Color(0xFFF4F8FB)
private val Muted = Color(0xFF9BB2C2)

/**
 * Usa el DNS normal del dispositivo y, si falla, consulta Cloudflare mediante
 * DNS-over-HTTPS. Las conexiones HTTPS mantienen la validación TLS habitual.
 */
private object ResilientHttp {
    private val dohDns: Dns by lazy {
        DnsOverHttps.Builder()
            .client(OkHttpClient())
            .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1)),
                InetAddress.getByAddress(byteArrayOf(1, 0, 0, 1))
            )
            .build()
    }

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return try {
                        Dns.SYSTEM.lookup(hostname)
                    } catch (_: UnknownHostException) {
                        dohDns.lookup(hostname)
                    }
                }
            })
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Reintenta cortes transitorios (incluido Connection reset) al abrir la
     * conexión o al recibir el cuerpo. Las respuestas HTTP no se ocultan.
     */
    fun executeText(request: Request): Pair<Int, String> {
        var lastError: IOException? = null
        for (attempt in 1..3) {
            try {
                return client.newCall(request).execute().use { response ->
                    response.code to (response.body?.string() ?: "")
                }
            } catch (e: IOException) {
                lastError = e
                if (attempt < 3) {
                    try { Thread.sleep(700L * attempt) } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw IOException("Se interrumpió la conexión.", e)
                    }
                }
            }
        }
        throw IOException("No se pudo completar la descarga después de 3 intentos: ${lastError?.message ?: "error de conexión"}", lastError)
    }

    fun request(
        url: String,
        method: String = "GET",
        body: String? = null,
        headers: Map<String, String> = emptyMap()
    ): Pair<Int, String> {
        val builder = Request.Builder().url(url)
        headers.forEach { (name, value) -> builder.header(name, value) }
        val request = if (method == "POST") {
            builder.post((body ?: "").toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        } else {
            builder.get().build()
        }
        return executeText(request)
    }
}

private fun safePrefString(prefs: SharedPreferences, key: String, fallback: String = ""): String =
    try { prefs.getString(key, fallback) ?: fallback } catch (_: Exception) { fallback }

private fun safePrefBoolean(prefs: SharedPreferences, key: String, fallback: Boolean): Boolean =
    try { prefs.getBoolean(key, fallback) } catch (_: Exception) { fallback }

private fun safePrefStringSet(prefs: SharedPreferences, key: String): Set<String> =
    try { prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet() } catch (_: Exception) { emptySet() }

private inline fun safePrefWrite(action: () -> Unit) {
    try { action() } catch (_: Exception) { /* Preferencias dañadas: no cerrar la aplicación. */ }
}

private fun createPlaybackMediaItem(url: String): MediaItem {
    val path = url.substringBefore('?').lowercase()
    val mimeType = when {
        path.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
        path.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
        else -> null
    }
    return MediaItem.Builder().setUri(url).apply {
        if (mimeType != null) setMimeType(mimeType)
    }.build()
}


// Limita el consumo de memoria al iniciar sesión en TV Box con poca RAM.

data class Channel(val name: String, val url: String, val group: String = "Canales")
data class CatalogItem(val id: String, val name: String, val category: String, val image: String = "", val extension: String = "mp4", val url: String = "")
data class PlaylistProfile(
    val id: String, val name: String, val type: String,
    val address: String, val username: String = "", val password: String = ""
)
enum class Section(val label: String) { HOME("Inicio"), LIVE("TV en vivo"), MOVIES("Películas"), SERIES("Series"), FAVORITES("Favoritos"), SETTINGS("Configuración") }

private fun isArgentineChannel(channel: Channel): Boolean {
    val raw = (channel.name + " " + channel.group).uppercase()
    val normalized = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
    if (listOf("🇦🇷", "ARGENTINA", "ARGENTINO", "ARGENTINOS", "TV ARG").any { normalized.contains(it) }) return true
    if (Regex("""(^|[^A-Z0-9])AR(?:G)?([^A-Z0-9]|$)""").containsMatchIn(normalized)) return true
    val known = listOf(
        "TELEFE", "EL TRECE", "EL NUEVE", "AMERICA TV", "TV PUBLICA", "TELEVISION PUBLICA",
        "TVP", "C5N", "TODO NOTICIAS", "A24", "CRONICA TV", "CRONICA", "NET TV", "CANAL 26",
        "LN+", "LA NACION+", "IP NOTICIAS", "CANAL 9 LITORAL", "CANAL 3 ROSARIO",
        "CANAL 10 CORDOBA", "CANAL 7 MENDOZA", "CANAL 12 MISIONES", "CANAL 12 POSADAS",
        "CANAL 12 CORDOBA", "CANAL 8 MAR DEL PLATA", "ENCUENTRO", "PAKA PAKA",
        "DEPORTV", "TYC SPORTS", "T Y C SPORTS", "CIUDAD MAGAZINE", "CM MUSICA",
        "QUIERO MUSICA", "GARAGE TV", "TELEMAX", "CANAL RURAL", "ARGENTINISIMA",
        "CANAL DE LA CIUDAD"
    )
    return known.any { normalized.contains(it) }
}

// Mostrar únicamente canales argentinos. No usar drop(start): eso también
// incorporaba canales de otros países ubicados después del bloque Argentina.
private fun argentineChannelsInPlaylistOrder(source: List<Channel>): List<Channel> =
    source.filter { isArgentineChannel(it) }


class MainActivity : ComponentActivity() {
    // Intercepta OK antes de que PlayerView o sus controles internos consuman la tecla.
    var onTvMediaKey: ((android.view.KeyEvent) -> Boolean)? = null

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (onTvMediaKey?.invoke(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MiIptvApp() }
    }
}

@Composable
fun MiIptvApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isTvLayout = context.resources.configuration.smallestScreenWidthDp >= 600
    // Si Android no puede abrir las preferencias cifradas (por ejemplo, una
    // clave dañada tras una actualización/restauración), no dejar que la app se cierre.
    // El respaldo local se usa solo para ajustes no sensibles; nunca guarda contraseñas.
    val (securePrefs, secureStorageAvailable) = remember {
        try {
            val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                context, "mi_iptv_efecto_secure", masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            ) to true
        } catch (_: Exception) {
            context.getSharedPreferences("mi_iptv_efecto_safe_fallback", android.content.Context.MODE_PRIVATE) to false
        }
    }
    // Credenciales del cliente en un almacén cifrado independiente del resto de ajustes.
    // Así, una clave dañada de preferencias generales no desactiva "Recordar acceso".
    val customerLoginPrefs: SharedPreferences? = remember {
        try {
            val customerMasterKey = MasterKey.Builder(context, "efecto_tv_customer_login_master_key")
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                context, "efecto_tv_customer_login_secure", customerMasterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            // Si falla el almacén independiente, reutilizar solo el almacén general
            // cuando también está cifrado. Nunca guardar credenciales en texto plano.
            if (secureStorageAvailable) securePrefs else null
        }
    }

    val installationDeviceId = remember(securePrefs) {
        safePrefString(securePrefs, "installation_device_id", "").ifBlank {
            java.util.UUID.randomUUID().toString().also { id ->
                safePrefWrite { securePrefs.edit().putString("installation_device_id", id).apply() }
            }
        }
    }
    val deviceLabel = remember {
        "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim().take(80)
    }
    val scope = rememberCoroutineScope()
    var playlistUrl by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Agregá tu lista M3U/M3U8 o conectá tu cuenta.") }
    var channels by remember { mutableStateOf(emptyList<Channel>()) }
    var selected by remember { mutableStateOf<Channel?>(null) }
    var playingMovie by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var section by remember { mutableStateOf(Section.HOME) }
    var loading by remember { mutableStateOf(false) }
    var showXtream by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    // Preparar los canales argentinos y sus textos de búsqueda una sola vez por lista.
    // Así, al escribir cada letra no se vuelven a ejecutar normalizaciones y regex sobre toda la lista.
    val argentineChannels = remember(channels) { argentineChannelsInPlaylistOrder(channels) }
    val searchableChannels = remember(argentineChannels) {
        argentineChannels.map { channel ->
            channel to (channel.name.lowercase() + " " + channel.group.lowercase())
        }
    }
    val filteredChannels = remember(searchableChannels, search) {
        val query = search.trim().lowercase()
        if (query.isBlank()) searchableChannels.map { it.first }
        else searchableChannels.filter { it.second.contains(query) }.map { it.first }
    }
    var favorites by remember { mutableStateOf(setOf<String>()) }
    var movies by remember { mutableStateOf(emptyList<CatalogItem>()) }
    var moviesLoaded by remember { mutableStateOf(false) }
    var movieRetry by remember { mutableStateOf(0) }
    var catalogLoading by remember { mutableStateOf(false) }
    var series by remember { mutableStateOf(emptyList<CatalogItem>()) }
    var episodes by remember { mutableStateOf(emptyList<Channel>()) }
    var selectedSeries by remember { mutableStateOf<CatalogItem?>(null) }
    var rememberAccess by remember { mutableStateOf(true) }
    var prefsLoaded by remember { mutableStateOf(false) }
    var profiles by remember { mutableStateOf(emptyList<PlaylistProfile>()) }
    var activeProfileId by remember { mutableStateOf("") }
    var autoBackup by remember { mutableStateOf(true) }
    var failoverBusy by remember { mutableStateOf(false) }
    var retriedChannelUrl by remember { mutableStateOf<String?>(null) }
    var authenticated by remember { mutableStateOf(false) }
    var loginBusy by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf("") }
    var customerUsername by remember { mutableStateOf("") }
    var customerPassword by remember { mutableStateOf("") }
    var rememberCustomerLogin by remember { mutableStateOf(false) }
    var updateDialog by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var updateInstalling by remember { mutableStateOf(false) }
    var previewChannel by remember { mutableStateOf<Channel?>(null) }
    var adConfig by remember { mutableStateOf(TvAdConfig()) }
    var adBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showAd by remember { mutableStateOf(false) }
    // El catálogo VOD usa su propio estado de carga: no queda bloqueado
    // si el usuario entra a Películas mientras otra operación está ocupada.
    LaunchedEffect(section, authenticated, customerUsername, customerPassword, movieRetry) {
        if (authenticated && section == Section.MOVIES && !moviesLoaded && !catalogLoading) {
            moviesLoaded = true
            catalogLoading = true
            status = "Cargando catálogo de películas…"
            try {
                val json = withContext(Dispatchers.IO) {
                    customerCatalog(customerUsername, customerPassword, "get_vod_streams", installationDeviceId, deviceLabel)
                }
                movies = parseCatalog(json)
                status = if (movies.isEmpty()) "El proveedor respondió, pero no se pudieron interpretar las películas." else "Películas cargadas: ${movies.size}"
            } catch (e: Exception) {
                status = "Error al cargar películas: ${e.message ?: "intentá nuevamente"}"
            } finally { catalogLoading = false }
        }
    }


    LaunchedEffect(Unit) {
        playlistUrl = safePrefString(securePrefs, "playlist_url")
        host = safePrefString(securePrefs, "host")
        username = if (secureStorageAvailable) safePrefString(securePrefs, "username") else ""
        password = if (secureStorageAvailable) safePrefString(securePrefs, "password") else ""
        favorites = safePrefStringSet(securePrefs, "favorites")
        profiles = try {
            val array = org.json.JSONArray(if (secureStorageAvailable) safePrefString(securePrefs, "profiles", "[]") else "[]")
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                PlaylistProfile(o.optString("id"), o.optString("name"), o.optString("type"),
                    o.optString("address"), o.optString("username"), o.optString("password"))
            }.take(1)
        } catch (_: Exception) { emptyList() }
        activeProfileId = safePrefString(securePrefs, "active_profile")
        autoBackup = safePrefBoolean(securePrefs, "auto_backup", true)
        rememberCustomerLogin = try { customerLoginPrefs?.getBoolean("remember_customer_login", false) == true } catch (_: Exception) { false }
        if (rememberCustomerLogin && customerLoginPrefs != null) {
            customerUsername = try { customerLoginPrefs.getString("customer_username", "") ?: "" } catch (_: Exception) { "" }
            customerPassword = try { customerLoginPrefs.getString("customer_password", "") ?: "" } catch (_: Exception) { "" }
            if (customerUsername.isBlank() || customerPassword.isBlank()) {
                loginError = "No se encontraron credenciales guardadas. Ingresá una vez y volvé a activar Recordar usuario y contraseña."
            }
        } else if (customerLoginPrefs == null) {
            loginError = "El almacenamiento seguro de este televisor no está disponible. No se pueden conservar las credenciales."
        }
        prefsLoaded = true
    }
    LaunchedEffect(playlistUrl, host, username, password, favorites, rememberAccess, prefsLoaded, profiles, activeProfileId, autoBackup) {
        if (prefsLoaded && rememberAccess && secureStorageAvailable) {
            val array = org.json.JSONArray()
            profiles.forEach { profile ->
                array.put(org.json.JSONObject().put("id", profile.id).put("name", profile.name)
                    .put("type", profile.type).put("address", profile.address)
                    .put("username", profile.username).put("password", profile.password))
            }
            safePrefWrite {
                securePrefs.edit().putString("playlist_url", playlistUrl)
                    .putString("host", host).putString("username", username).putString("password", password)
                    .putStringSet("favorites", favorites).putString("profiles", array.toString())
                    .putString("active_profile", activeProfileId).putBoolean("auto_backup", autoBackup).apply()
            }
        }
    }


    // Sincronización única: consulta el servidor y descarga el contenido aunque
    // la URL no cambie, para reflejar ediciones de canales hechas por el administrador.
    LaunchedEffect(authenticated, customerUsername, customerPassword) {
        if (authenticated && customerUsername.isNotBlank() && customerPassword.isNotBlank()) {
            while (true) {
                delay(60_000L)
                try {
                    val latestSession = withContext(Dispatchers.IO) {
                        customerLogin(customerUsername, customerPassword, installationDeviceId, deviceLabel)
                    }
                    val latestProfiles = latestSession.playlists.mapIndexed { index, address ->
                        PlaylistProfile("server_$index", if (index == 0) "Lista principal" else "Lista secundaria", "M3U", address)
                    }
                    var replacement: Pair<PlaylistProfile, Pair<List<Channel>, List<CatalogItem>>>? = null
                    for (profile in latestProfiles) {
                        try {
                            val content = withContext(Dispatchers.IO) { loadProfileContent(profile) }
                            if (content.first.isNotEmpty()) {
                                replacement = profile to content
                                break
                            }
                        } catch (_: Exception) { }
                    }
                    replacement?.let { (profile, content) ->
                        val oldSignature = channels.map { it.url to it.name }
                        val newSignature = content.first.map { it.url to it.name }
                        profiles = latestProfiles
                        activeProfileId = profile.id
                        playlistUrl = profile.address
                        if (oldSignature != newSignature || movies != content.second) {
                            val previousSelectedUrl = selected?.url
                            channels = content.first
                            movies = content.second
                            moviesLoaded = true
                            selected = if (playingMovie) selected else previousSelectedUrl?.let { url -> content.first.firstOrNull { it.url == url } }
                            status = "Lista sincronizada automáticamente · ${content.first.size} canales"
                        }
                    }
                } catch (e: CustomerAuthException) {
                    if (e.httpCode == 401 || e.httpCode == 403) {
                        selected = null
                        channels = emptyList()
                        authenticated = false
                        loginError = "Tu acceso fue bloqueado o venció. Contactá al administrador."
                        status = loginError
                        break
                    }
                } catch (_: Exception) {
                    // Si la red o el proveedor falla, conservar la lista activa y reintentar.
                }
            }
        }
    }

    // Configuración remota de publicidad administrada desde el panel.
    LaunchedEffect(authenticated) {
        if (authenticated) { while (true) { try { val latest = withContext(Dispatchers.IO) { fetchTvAdConfig() }; adConfig = latest; if (!latest.enabled) showAd = false } catch (_: Exception) { }; delay(60 * 1000L) } }
        else { adConfig = TvAdConfig(); adBitmap = null; showAd = false }
    }
    LaunchedEffect(adConfig.imageUrl) {
        adBitmap = if (adConfig.enabled && adConfig.imageUrl.isNotBlank()) withContext(Dispatchers.IO) { try { URL(adConfig.imageUrl).openStream().use { BitmapFactory.decodeStream(it) } } catch (_: Exception) { null } } else null
    }
    // La publicidad puede aparecer en Inicio o superpuesta al video cuando está en pantalla completa.
    LaunchedEffect(authenticated) {
        if (authenticated) {
            var scheduled = false; var nextAt = 0L
            while (true) {
                delay(1000)
                if (!adConfig.enabled || adBitmap == null) { scheduled = false; continue }
                if (!scheduled) { nextAt = System.currentTimeMillis() + adConfig.initialDelayMinutes * 60_000L; scheduled = true }
                if (System.currentTimeMillis() >= nextAt && ((section == Section.HOME && selected == null) || (selected != null && !playingMovie)) && !showAd) { showAd = true; nextAt = System.currentTimeMillis() + adConfig.intervalMinutes * 60_000L }
            }
        } else { showAd = false }
    }
    LaunchedEffect(showAd) { if (showAd) { delay(adConfig.durationSeconds * 1000L); showAd = false } }

    // Comprueba al abrir y vuelve a consultar cada cinco minutos para detectar avisos remotos.
    LaunchedEffect(Unit) {
        while (true) {
            try {
                val info = withContext(Dispatchers.IO) { fetchAuthorizedAppUpdate() }
                if (info != null && info.first > BuildConfig.VERSION_CODE && updateDialog == null) {
                    updateDialog = Triple(info.second, info.third, info.fourth)
                }
            } catch (_: Exception) { /* reintenta en la próxima consulta */ }
            delay(60 * 1000L)
        }
    }

    val httpFactory = remember {
        DefaultHttpDataSource.Factory()
            .setUserAgent("VLC/3.0.20 LibVLC/3.0.20")
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(30000)
            .setAllowCrossProtocolRedirects(true)
    }
    val player = remember {
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(20000, 90000, 3000, 10000)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(httpFactory))
            .setSeekBackIncrementMs(10000)
            .setSeekForwardIncrementMs(10000)
            .build()
    }
    var moviePlayerView by remember { mutableStateOf<PlayerView?>(null) }
    // El foco del control remoto debe permanecer en el reproductor; los valores
    // actualizados se leen desde el listener sin reinstalarlo en cada recomposición.
    val latestPlayingMovie by rememberUpdatedState(playingMovie)
    val latestFullscreen by rememberUpdatedState(isFullscreen)
    val latestChannels by rememberUpdatedState(channels)
    val latestSelectedUrl by rememberUpdatedState(selected?.url)

    // El OK se captura en la Activity: PlayerView puede perder el foco cuando
    // oculta su barra automática, pero la Activity sigue recibiendo el mando.
    val tvActivity = remember(context) {
        var current: android.content.Context? = context
        while (current != null && current !is MainActivity) {
            current = if (current is android.content.ContextWrapper) current.baseContext else null
        }
        current as? MainActivity
    }
    DisposableEffect(tvActivity, player) {
        tvActivity?.onTvMediaKey = { event ->
            val isOk = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                event.keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                event.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
            val isLeft = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT ||
                event.keyCode == android.view.KeyEvent.KEYCODE_MEDIA_REWIND
            val isRight = event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ||
                event.keyCode == android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            // En pantalla completa el foco de Android puede salir del PlayerView
            // cuando se ocultan los controles. La Activity recibe las teclas antes
            // que las vistas: no depender de hasFocus() para mantener el mando activo.
            // En ventana chica no interceptar, así Pantalla completa conserva su OK.
            if (!latestPlayingMovie || !latestFullscreen || (!isOk && !isLeft && !isRight)) {
                false
            } else {
                if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                    moviePlayerView?.showController()
                    when {
                        isOk && event.repeatCount == 0 -> {
                            if (player.playWhenReady) player.pause() else player.play()
                        }
                        isLeft -> player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L))
                        isRight -> {
                            val target = player.currentPosition + 10_000L
                            val duration = player.duration
                            player.seekTo(if (duration > 0L) target.coerceAtMost(duration) else target)
                        }
                    }
                }
                true
            }
        }
        onDispose { tvActivity?.onTvMediaKey = null }
    }

    // Mantener activa la ventana y la vista Compose mientras hay contenido seleccionado.
    // LocalView evita depender de que LocalContext sea directamente una Activity envuelta.
    val playbackHostView = LocalView.current
    DisposableEffect(selected?.url) {
        val keepAwake = selected != null
        playbackHostView.keepScreenOn = keepAwake
        val activityWindow = (context as? android.app.Activity)?.window
        if (keepAwake) activityWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            playbackHostView.keepScreenOn = false
            activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // La Activity declara configChanges para conservar sesión y reproductor al girar.
    LaunchedEffect(isFullscreen) {
        val activity = context as? android.app.Activity
        activity?.requestedOrientation = if (isFullscreen) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.window?.decorView?.systemUiVisibility = if (isFullscreen) (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        ) else View.SYSTEM_UI_FLAG_VISIBLE
    }
    DisposableEffect(Unit) { onDispose { player.release() } }


    // Reinicia el contador únicamente cuando el usuario cambia de contenido.
    LaunchedEffect(selected?.url) { retriedChannelUrl = null }

    // Si falla un canal, intenta el mismo canal en la siguiente lista guardada.
    DisposableEffect(player, selected, activeProfileId, profiles, autoBackup) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val failedChannel = selected ?: return
                val detail = error.errorCodeName + (error.cause?.message?.let { ": " + it } ?: "")
                if (retriedChannelUrl != failedChannel.url) {
                    retriedChannelUrl = failedChannel.url
                    status = "Reintentando ${failedChannel.name}…"
                    scope.launch {
                        delay(800)
                        if (selected?.url == failedChannel.url) {
                            player.setMediaItem(createPlaybackMediaItem(failedChannel.url))
                            player.prepare()
                            player.playWhenReady = true
                        }
                    }
                    return
                }
                if (!autoBackup || failoverBusy || profiles.size < 2) {
                    status = "No se pudo reproducir (" + detail + "). Revisá el enlace o el servidor."
                    return
                }
                scope.launch {
                    failoverBusy = true
                    status = "La lista actual falló. Buscando una lista de respaldo…"
                    try {
                        val ordered = profiles.dropWhile { it.id != activeProfileId }.drop(1) + profiles.takeWhile { it.id != activeProfileId }
                        var replacement: Pair<PlaylistProfile, Channel>? = null
                        for (profile in ordered) {
                            try {
                                val loaded = withContext(Dispatchers.IO) { loadProfileContent(profile) }
                                val match = loaded.first.firstOrNull { normalizeChannelName(it.name) == normalizeChannelName(failedChannel.name) }
                                if (match != null) { replacement = profile to match; break }
                            } catch (_: Exception) { /* probar la siguiente fuente */ }
                        }
                        if (replacement != null) {
                            val (profile, channel) = replacement!!
                            val content = withContext(Dispatchers.IO) { loadProfileContent(profile) }
                            channels = content.first
                            movies = content.second
                            moviesLoaded = true
                            activeProfileId = profile.id
                            selected = channel
                            status = "Respaldo activado: ${profile.name}"
                        } else {
                            status = "No se encontró ese canal en las otras listas guardadas."
                        }
                    } finally { failoverBusy = false }
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            loading = true; status = "Leyendo archivo…"
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("No se pudo abrir el archivo")
                }
                val content = parseM3uCatalog(text)
                player.stop()
                selected = null
                channels = content.first
                movies = content.second
                moviesLoaded = true
                series = emptyList()
                selectedSeries = null
                episodes = emptyList()
                status = "Lista separada automáticamente: ${channels.size} canales y ${movies.size} películas."
                section = Section.LIVE
            } catch (e: Exception) { status = "No se pudo leer: ${e.message ?: "error"}" }
            loading = false
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Cyan, background = Navy, surface = Panel, onPrimary = Navy,
        onBackground = White, onSurface = White, secondary = Cyan
    )) {

        BackHandler(enabled = authenticated && (updateDialog != null || showSubtitleDialog || selected != null || selectedSeries != null || episodes.isNotEmpty() || isFullscreen || section != Section.HOME)) {
            when {
                updateDialog != null -> updateDialog = null
                showSubtitleDialog -> showSubtitleDialog = false
                // Desde cualquier canal o película, Atrás vuelve a la lista para elegir otro.
                selected != null -> {
                    player.stop()
                    selected = null
                    playingMovie = false
                    showSubtitleDialog = false
                    isFullscreen = false
                }
                selectedSeries != null || episodes.isNotEmpty() -> {
                    selectedSeries = null
                    episodes = emptyList()
                }
                isFullscreen -> isFullscreen = false
                section != Section.HOME -> section = Section.HOME
            }
        }

        if (updateDialog != null) {
            AlertDialog(
                onDismissRequest = { updateDialog = null },
                title = { Text("Nueva actualización de EFECTO TV") },
                text = { Text(updateDialog!!.second.ifBlank { "El administrador autorizó una nueva versión." }) },
                confirmButton = {
                    TextButton(enabled = !updateInstalling, onClick = {
                        val pending = updateDialog
                        if (pending != null) {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                                !context.packageManager.canRequestPackageInstalls()) {
                                try {
                                    context.startActivity(Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${context.packageName}")
                                    ))
                                } catch (_: Exception) {
                                    android.widget.Toast.makeText(context, "Permití instalar aplicaciones para actualizar Efecto TV.", android.widget.Toast.LENGTH_LONG).show()
                                }
                            } else {
                                scope.launch {
                                    updateInstalling = true
                                    try {
                                        val apk = withContext(Dispatchers.IO) { downloadUpdateApk(pending.third, context) }
                                        val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
                                        val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(apkUri, "application/vnd.android.package-archive")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(installIntent)
                                        updateDialog = null
                                    } catch (e: Exception) {
                                        android.widget.Toast.makeText(context, "No se pudo descargar la actualización: ${e.message ?: "error"}", android.widget.Toast.LENGTH_LONG).show()
                                    } finally {
                                        updateInstalling = false
                                    }
                                }
                            }
                        }
                    }) { Text(if (updateInstalling) "DESCARGANDO..." else "DESCARGAR E INSTALAR") }
                },
                dismissButton = { TextButton(onClick = { updateDialog = null }) { Text("Ahora no") } }
            )
        }
        Row(
            Modifier.fillMaxSize().background(Navy).onPreviewKeyEvent { event ->
                if (isFullscreen && !playingMovie && event.type == KeyEventType.KeyDown) {
                    val currentIndex = channels.indexOfFirst { it.url == selected?.url }
                    when (event.key) {
                        // Flecha arriba / CH+ = canal siguiente.
                        Key(android.view.KeyEvent.KEYCODE_DPAD_UP),
                        Key(android.view.KeyEvent.KEYCODE_CHANNEL_UP) -> {
                            if (currentIndex >= 0 && currentIndex < channels.lastIndex) selected = channels[currentIndex + 1]
                            true
                        }
                        // Flecha abajo / CH- = canal anterior.
                        Key(android.view.KeyEvent.KEYCODE_DPAD_DOWN),
                        Key(android.view.KeyEvent.KEYCODE_CHANNEL_DOWN) -> {
                            if (currentIndex > 0) selected = channels[currentIndex - 1]
                            true
                        }
                        else -> false
                    }
                } else false
            }
        ) {
            if (authenticated) {

            // Navigation rail works well on wide Android TV screens and tablets.
            if (!isFullscreen) Column(
                Modifier.width(if (isTvLayout) 104.dp else 68.dp).fillMaxHeight().background(Color(0xFF06131F)).padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.LiveTv, null, tint = Color(0xFFFFD54A), modifier = Modifier.size(if (isTvLayout) 38.dp else 30.dp))
                Spacer(Modifier.height(8.dp))
                Section.values().filter { it != Section.SETTINGS }.forEach { item ->
                    val active = section == item
                    var focused by remember(item) { mutableStateOf(false) }
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp)
                            .onFocusChanged { focused = it.isFocused }
                            .border(
                                width = if (focused) 4.dp else if (active) 2.dp else 0.dp,
                                color = if (focused || active) Color(0xFFFFE600) else Color.Transparent,
                                shape = RoundedCornerShape(13.dp)
                            )
                            .background(
                                color = if (focused || active) Color(0xFFFFE600) else Color.Transparent,
                                shape = RoundedCornerShape(13.dp)
                            )
                            .clickable { section = item; selected = null; playingMovie = false }
                            .focusable()
                            .padding(vertical = 13.dp, horizontal = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(sectionIcon(item), null, tint = if (focused || active) Navy else Muted, modifier = Modifier.size(if (active || focused) 29.dp else 27.dp))
                        Spacer(Modifier.height(5.dp))
                        Text(
                            item.label,
                            color = if (focused || active) Navy else Muted,
                            fontSize = if (isTvLayout) 12.sp else 9.sp,
                            fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 2,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(BuildConfig.VERSION_NAME, color = Muted, fontSize = 10.sp)
            }

            Column(Modifier.fillMaxSize().then(if (isFullscreen) Modifier else Modifier.padding(horizontal = if (isTvLayout) 22.dp else 10.dp, vertical = if (isTvLayout) 18.dp else 10.dp))) {
                if (!isFullscreen) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("MI IPTV", color = White, fontSize = 24.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                        Text("EFECTO", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                        Text("CONTRATÁ LA MEJOR TV DIGITAL", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        Text("WHATSAPP 3765-149583", color = White, fontSize = 19.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (channels.isEmpty()) "SIN LISTA CARGADA" else "${channels.size} CANALES", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        TextButton(onClick = {
                            scope.launch {
                                loading = true
                                status = "Actualizando canales desde el panel…"
                                try {
                                    val session = withContext(Dispatchers.IO) { customerLogin(customerUsername, customerPassword, installationDeviceId, deviceLabel) }
                                    val freshProfiles = session.playlists.mapIndexed { index, address ->
                                        PlaylistProfile("server_$index", if (index == 0) "Lista principal" else "Lista secundaria", "M3U", address)
                                    }
                                    val activeIndex = activeProfileId.substringAfterLast("_", "0").toIntOrNull() ?: 0
                                    val target = freshProfiles.getOrNull(activeIndex) ?: freshProfiles.first()
                                    val freshContent = withContext(Dispatchers.IO) { loadProfileContent(target) }
                                    val freshChannels = freshContent.first
                                    require(freshChannels.isNotEmpty()) { "La lista está vacía o no respondió." }
                                    player.stop()
                                    selected = null
                                    profiles = freshProfiles
                                    activeProfileId = target.id
                                    playlistUrl = target.address
                                    channels = freshChannels
                                    movies = freshContent.second
                                    moviesLoaded = true
                                    status = "Lista actualizada · ${freshChannels.size} canales y ${movies.size} películas"
                                } catch (e: Exception) {
                                    status = "No se pudieron actualizar los canales: ${e.message ?: "revisá internet"}"
                                } finally { loading = false }
                            }
                        }, enabled = !loading && customerUsername.isNotBlank() && customerPassword.isNotBlank(),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) { Text(if (loading) "ACTUALIZANDO…" else "↻ ACTUALIZAR CANALES", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Spacer(Modifier.height(16.dp))

                if (selected != null) {
                    if (!isFullscreen) {
                        Text(selected!!.name, color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                    }
                    val activePlayer = player
                    Box(
                        modifier = if (isFullscreen) Modifier.fillMaxSize()
                            else Modifier.fillMaxWidth().weight(1f)
                    ) {
                        AndroidView(factory = { ctx ->
                            PlayerView(ctx).apply {
                                moviePlayerView = this
                                this.player = activePlayer
                                useController = true
                                isFocusable = true
                                isFocusableInTouchMode = true
                                resizeMode = if (isFullscreen) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                                // El listener se instala una sola vez. No pedir foco en update:
                                // hacerlo en cada recomposición roba el foco de los botones del control remoto.
                                setOnKeyListener { _, keyCode, event ->
                                    if (event.action != android.view.KeyEvent.ACTION_DOWN) {
                                        false
                                    } else if (latestPlayingMovie &&
                                        (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                                         keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                                         keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                                        showController()
                                        if (activePlayer.playWhenReady) activePlayer.pause() else activePlayer.play()
                                        true
                                    } else if (latestPlayingMovie &&
                                        (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT ||
                                         keyCode == android.view.KeyEvent.KEYCODE_MEDIA_REWIND)) {
                                        showController()
                                        activePlayer.seekTo((activePlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                        true
                                    } else if (latestPlayingMovie &&
                                        (keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ||
                                         keyCode == android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)) {
                                        showController()
                                        val target = activePlayer.currentPosition + 10_000L
                                        val duration = activePlayer.duration
                                        activePlayer.seekTo(if (duration > 0L) target.coerceAtMost(duration) else target)
                                        true
                                    } else if (latestFullscreen && !latestPlayingMovie) {
                                        val index = latestChannels.indexOfFirst { it.url == latestSelectedUrl }
                                        when (keyCode) {
                                            android.view.KeyEvent.KEYCODE_DPAD_UP,
                                            android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                                            android.view.KeyEvent.KEYCODE_CHANNEL_UP -> {
                                                if (index >= 0 && index < latestChannels.lastIndex) selected = latestChannels[index + 1]
                                                true
                                            }
                                            android.view.KeyEvent.KEYCODE_DPAD_DOWN,
                                            android.view.KeyEvent.KEYCODE_DPAD_LEFT,
                                            android.view.KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                                                if (index > 0) selected = latestChannels[index - 1]
                                                true
                                            }
                                            else -> false
                                        }
                                    } else false
                                }
                                // Foco inicial una sola vez; luego PlayerView y sus controles lo administran.
                                post { requestFocus() }
                            }
                        }, update = { view ->
                            moviePlayerView = view
                            view.resizeMode = if (isFullscreen) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                            view.useController = true
                        }, modifier = if (!isFullscreen && !playingMovie && channels.isNotEmpty())
                            Modifier.fillMaxHeight().fillMaxWidth(0.68f).align(Alignment.CenterEnd)
                            else Modifier.fillMaxSize())

                        // Guía permanente al costado del video, estilo Xuper TV.
                        if (!isFullscreen && !playingMovie && channels.isNotEmpty()) {
                            val currentIndex = channels.indexOfFirst { it.url == selected?.url }
                            Column(
                                modifier = Modifier.align(Alignment.CenterStart)
                                    .fillMaxHeight().fillMaxWidth(0.32f)
                                    .background(Color(0xFF0A1B2A))
                                    .border(1.dp, Color(0xFF29445A))
                                    .padding(if (isTvLayout) 12.dp else 6.dp)
                            ) {
                                Text("EFECTO TV", color = White,
                                    fontSize = if (isTvLayout) 17.sp else 11.sp,
                                    fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                Text("${channels.size} disponibles", color = Muted,
                                    fontSize = if (isTvLayout) 12.sp else 9.sp)
                                Spacer(Modifier.height(6.dp))
                                Column(
                                    Modifier.fillMaxWidth().background(Color(0xFF102A40), RoundedCornerShape(8.dp))
                                        .padding(if (isTvLayout) 8.dp else 4.dp)
                                ) {
                                    Text("VISTA PREVIA", color = Cyan, fontSize = if (isTvLayout) 10.sp else 8.sp,
                                        fontWeight = FontWeight.Bold)
                                    Text(previewChannel?.name ?: selected?.name ?: "Elegí un canal",
                                        color = White, fontSize = if (isTvLayout) 13.sp else 9.sp,
                                        fontWeight = FontWeight.Bold, maxLines = 2)
                                    Text(previewChannel?.group ?: selected?.group ?: "",
                                        color = Muted, fontSize = if (isTvLayout) 10.sp else 8.sp, maxLines = 1)
                                }
                                Spacer(Modifier.height(6.dp))
                                LazyColumn(
                                    Modifier.weight(1f).fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(channels, key = { it.url }) { channel ->
                                        val channelIndex = channels.indexOf(channel)
                                        val active = channel.url == selected?.url
                                        val focused = channel.url == previewChannel?.url
                                        Row(
                                            modifier = Modifier.fillMaxWidth()
                                                .background(
                                                    if (active) Color(0xFF0865F5) else if (focused) Color(0xFF203D54) else Color(0xFF101F35),
                                                    RoundedCornerShape(7.dp)
                                                )
                                                .border(if (active || focused) 1.dp else 0.dp,
                                                    if (active) Color(0xFF67B7FF) else Color(0xFF29445A), RoundedCornerShape(7.dp))
                                                .onFocusChanged { state -> if (state.isFocused) previewChannel = channel }
                                                .clickable {
                                                    previewChannel = channel
                                                    playingMovie = false
                                                    selected = channel
                                                }
                                                .focusable()
                                                .padding(horizontal = if (isTvLayout) 8.dp else 4.dp,
                                                    vertical = if (isTvLayout) 9.dp else 5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text((channelIndex + 1).toString().padStart(2, '0'),
                                                color = if (active) Color(0xFFFFD54A) else Cyan,
                                                fontSize = if (isTvLayout) 12.sp else 9.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.width(if (isTvLayout) 28.dp else 20.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(channel.name, color = White,
                                                    fontSize = if (isTvLayout) 16.sp else 11.sp,
                                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 2)
                                                Text(channel.group, color = Muted,
                                                    fontSize = if (isTvLayout) 10.sp else 7.sp, maxLines = 1)
                                            }
                                            if (active) Icon(Icons.Default.GraphicEq, null, tint = Color(0xFFFFD54A),
                                                modifier = Modifier.size(if (isTvLayout) 17.dp else 12.dp))
                                        }
                                    }
                                }
                                Text("↑ ↓ recorrer · OK cambiar", color = Muted,
                                    fontSize = if (isTvLayout) 10.sp else 7.sp, maxLines = 1)
                            }
                        }

                        if (isFullscreen && !playingMovie) {
                            val currentChannelIndex = channels.indexOfFirst { it.url == selected?.url }
                            val previousEnabled = currentChannelIndex > 0
                            val nextEnabled = currentChannelIndex >= 0 && currentChannelIndex < channels.lastIndex

                            // Controles de TV compactos, alineados abajo y con jerarquía visual clara.
                            Row(
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
                                    .background(Color(0xF20A1725), RoundedCornerShape(24.dp))
                                    .border(1.dp, Color(0xFF29445A), RoundedCornerShape(24.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(width = 92.dp, height = 54.dp)
                                        .background(if (previousEnabled) Color(0xFF17364D) else Color(0xFF182532), RoundedCornerShape(15.dp))
                                        .clickable(enabled = previousEnabled) { selected = channels[currentChannelIndex - 1] }
                                        .focusable(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = if (previousEnabled) White else Muted)
                                        Text("ANT.", color = if (previousEnabled) White else Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Column(
                                    modifier = Modifier.widthIn(min = 180.dp).height(54.dp)
                                        .background(Color(0xFF102A40), RoundedCornerShape(15.dp))
                                        .focusable().padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Icon(Icons.Default.LiveTv, contentDescription = null, tint = Cyan, modifier = Modifier.size(19.dp))
                                        Text("EFECTO TV", color = White, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                                    }
                                    Text(
                                        selected?.name ?: "Elegir canal",
                                        color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                                Box(
                                    modifier = Modifier.size(width = 92.dp, height = 54.dp)
                                        .background(if (nextEnabled) Color(0xFF087FA8) else Color(0xFF182532), RoundedCornerShape(15.dp))
                                        .clickable(enabled = nextEnabled) { selected = channels[currentChannelIndex + 1] }
                                        .focusable(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text("SIG.", color = if (nextEnabled) White else Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Icon(Icons.Default.SkipNext, contentDescription = null, tint = if (nextEnabled) White else Muted)
                                    }
                                }
                            }
                            IconButton(
                                onClick = { isFullscreen = false },
                                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                                    .background(Color(0x99000000), CircleShape).size(52.dp)
                            ) {
                                Icon(Icons.Default.FullscreenExit, contentDescription = "Salir de pantalla completa",
                                    tint = Color.White, modifier = Modifier.size(32.dp))
                            }
                        }
                    }
                    LaunchedEffect(selected) {
                        selected?.let { channel ->
                            player.setMediaItem(createPlaybackMediaItem(channel.url))
                            player.prepare()
                            player.playWhenReady = true
                        }
                    }
                    if (!isFullscreen) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val currentChannelIndex = channels.indexOfFirst { it.url == selected?.url }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { isFullscreen = false; player.stop(); selected = null; playingMovie = false }, modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)) { Text("← CANALES", fontSize = 12.sp, maxLines = 1) }
                                TextButton(onClick = {
                                    if (currentChannelIndex > 0) selected = channels[currentChannelIndex - 1]
                                }, enabled = currentChannelIndex > 0, modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)) { Text("ANTERIOR", fontSize = 12.sp, maxLines = 1) }
                                TextButton(onClick = {
                                    if (currentChannelIndex >= 0 && currentChannelIndex < channels.lastIndex) selected = channels[currentChannelIndex + 1]
                                }, enabled = currentChannelIndex >= 0 && currentChannelIndex < channels.lastIndex, modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)) { Text("SIGUIENTE", fontSize = 12.sp, maxLines = 1) }
                            }
                            if (playingMovie) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(onClick = { showSubtitleDialog = true }) {
                                        Icon(Icons.Default.Subtitles, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("SUBTÍTULOS", fontSize = 12.sp)
                                    }
                                }
                                if (showSubtitleDialog) {
                                    val textGroups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
                                    AlertDialog(
                                        onDismissRequest = { showSubtitleDialog = false },
                                        title = { Text("Subtítulos de la película") },
                                        text = {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                TextButton(onClick = {
                                                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                                                    showSubtitleDialog = false
                                                }) { Text("Desactivar subtítulos") }
                                                if (textGroups.isEmpty()) Text("Esta película no ofrece pistas de subtítulos.", color = Muted)
                                                textGroups.forEach { group ->
                                                    for (i in 0 until group.length) {
                                                        val format = group.getTrackFormat(i)
                                                        val language = format.language?.takeIf { it.isNotBlank() } ?: "Idioma no identificado"
                                                        val label = format.label?.takeIf { it.isNotBlank() } ?: language
                                                        TextButton(onClick = {
                                                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                                                .addOverride(TrackSelectionOverride(group.mediaTrackGroup, listOf(i))).build()
                                                            showSubtitleDialog = false
                                                        }) { Text("$label ($language)") }
                                                    }
                                                }
                                            }
                                        },
                                        confirmButton = { TextButton(onClick = { showSubtitleDialog = false }) { Text("Cerrar") } }
                                    )
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(onClick = {
                                    player.stop()
                                    selected?.let { channel ->
                                        player.setMediaItem(createPlaybackMediaItem(channel.url)); player.prepare(); player.playWhenReady = true
                                    }
                                }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("REINTENTAR", fontSize = 12.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                IconButton(onClick = { isFullscreen = !isFullscreen }, modifier = Modifier.size(48.dp)) {
                                    Icon(
                                        if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                        contentDescription = if (isFullscreen) "Salir de pantalla completa" else "Pantalla completa",
                                        tint = Cyan,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }

                    }
                } else {
                    when (section) {
                        Section.HOME -> HomeScreen(
                            channelCount = channels.size,
                            status = status,
                            onLive = { section = Section.LIVE },
                            onSettings = { status = "Tu acceso y tus listas se administran desde EFECTO TV." },
                            onMovies = { section = Section.MOVIES },
                            onSeries = { section = Section.SERIES }
                        )
                        Section.LIVE -> {
                            SectionHeader("TV EN VIVO", "Tus canales disponibles")
                            if (profiles.size > 1) {
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    profiles.forEach { profile ->
                                        if (profile.id == activeProfileId) {
                                            Button(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) {
                                                Text(if (profile.name.contains("secund", true)) "SECUNDARIA ✓" else "PRIMARIA ✓")
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch {
                                                        loading = true
                                                        status = "Cambiando a ${profile.name}…"
                                                        try {
                                                            val content = withContext(Dispatchers.IO) { loadProfileContent(profile) }
                                                            val loaded = content.first
                                                            require(loaded.isNotEmpty()) { "La lista no contiene canales." }
                                                            player.stop()
                                                            selected = null
                                                            channels = loaded
                                                            movies = content.second
                                                            moviesLoaded = true
                                                            activeProfileId = profile.id
                                                            playlistUrl = profile.address
                                                            status = "Lista activa: ${profile.name} (${loaded.size} canales)"
                                                        } catch (e: Exception) {
                                                            status = "No se pudo activar ${profile.name}: ${e.message ?: "revisá la conexión"}"
                                                        } finally { loading = false }
                                                    }
                                                },
                                                modifier = Modifier.weight(1f),
                                                enabled = !loading
                                            ) {
                                                Text(if (profile.name.contains("secund", true)) "USAR SECUNDARIA" else "USAR PRIMARIA")
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(search, { search = it }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("Buscar canal") }, singleLine = true)
                            Spacer(Modifier.height(8.dp))
                            if (filteredChannels.isEmpty()) EmptyState("Todavía no hay canales", "Cargá una lista desde Configuración para comenzar.")
                            else LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                items(filteredChannels, key = { it.url }) { channel ->
                                    ChannelRow(channel, favorites.contains(channel.url),
                                        onClick = { playingMovie = false; selected = channel },
                                        onFavorite = { favorites = if (favorites.contains(channel.url)) favorites - channel.url else favorites + channel.url })
                                }
                            }
                        }
                        Section.MOVIES -> {
                            SectionHeader("PELÍCULAS", "Catálogo de películas")
                            if (movies.isEmpty()) {
                                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                    EmptyState("Catálogo no disponible", if (catalogLoading) "Buscando películas del proveedor…" else status)
                                    if (authenticated && !catalogLoading) {
                                        TextButton(onClick = { moviesLoaded = false; movieRetry++ }) { Text("REINTENTAR CARGA") }
                                    }
                                }
                            } else LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                items(movies, key = { it.id }) { item ->
                                    CatalogRow(item.name, item.category) {
                                        val movieUrl = item.url.ifBlank {
                                            val access = providerAccess(playlistUrl)
                                            if (access == null) "" else access.movieUrl(item.id, item.extension.ifBlank { "mp4" })
                                        }
                                        if (movieUrl.isBlank()) status = "No se pudo obtener el enlace de esta película."
                                        else { playingMovie = true; selected = Channel(item.name, movieUrl, item.category) }
                                    }
                                }
                            }
                        }
                        Section.SERIES -> {
                            SectionHeader(selectedSeries?.name ?: "SERIES", if (selectedSeries == null) "Catálogo de series" else "Elegí un episodio")
                            if (selectedSeries == null) {
                                if (series.isEmpty()) EmptyState("Catálogo no disponible", "Tu lista M3U/M3U8 carga canales de TV en vivo.")
                                else LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    items(series, key = { it.id }) { item -> CatalogRow(item.name, item.category) {
                                        selectedSeries = item
                                        scope.launch {
                                            loading = true
                                            try {
                                                val access = providerAccess(playlistUrl) ?: error("No se pudo leer el acceso de la lista principal.")
                                                val json = withContext(Dispatchers.IO) { downloadText(access.seriesInfoUrl(item.id)) }
                                                episodes = parseSeriesEpisodes(json, access.host, access.username, access.password)
                                                status = if (episodes.isEmpty()) "No se encontraron episodios para esta serie." else "Episodios cargados: ${episodes.size}"
                                            } catch (e: Exception) { status = "No se pudieron cargar episodios: ${e.message ?: "error"}" }
                                            loading = false
                                        }
                                    } }
                                }
                            } else {
                                TextButton(onClick = { selectedSeries = null; episodes = emptyList() }) { Text("← Volver a series") }
                                if (episodes.isEmpty()) EmptyState("Sin episodios disponibles", status)
                                else LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    items(episodes, key = { it.url }) { ep -> CatalogRow(ep.name, ep.group) { playingMovie = false; selected = ep } }
                                }
                            }
                        }
                        Section.FAVORITES -> {
                            SectionHeader("FAVORITOS", "Tus canales guardados")
                            val favs = channels.filter { favorites.contains(it.url) }
                            if (favs.isEmpty()) EmptyState("Aún no tenés favoritos", "Tocá la estrella de un canal para guardarlo.")
                            else LazyColumn { items(argentineChannelsInPlaylistOrder(favs), key = { it.url }) { ChannelRow(it, true, { playingMovie = false; selected = it }, { favorites = favorites - it.url }) } }
                        }
                        Section.SETTINGS -> SettingsScreen(
                            playlistUrl, { playlistUrl = it }, host, { host = it }, username, { username = it },
                            password, { password = it }, showXtream, { showXtream = it }, loading, status,
                            profiles = profiles, activeProfileId = activeProfileId, autoBackup = autoBackup,
                            onAutoBackup = { autoBackup = it },
                            onSaveProfile = { name ->
                                val address = playlistUrl.trim()
                                if (address.isBlank()) status = "Pegá primero la URL completa de tu lista M3U/M3U8."
                                else {
                                    val profile = PlaylistProfile(java.util.UUID.randomUUID().toString(), name.ifBlank { "Lista ${profiles.size + 1}" }, "M3U", address)
                                    profiles = profiles + profile
                                    activeProfileId = profile.id
                                    status = "Lista de respaldo guardada: ${profile.name}"
                                }
                            },
                            onActivateProfile = { profile ->
                                scope.launch {
                                    loading = true; status = "Cambiando a ${profile.name}…"
                                    try {
                                        val content = withContext(Dispatchers.IO) { loadProfileContent(profile) }
                                        val loaded = content.first
                                        require(loaded.isNotEmpty()) { "La lista no contiene canales." }
                                        channels = loaded; movies = content.second; moviesLoaded = true; activeProfileId = profile.id; selected = null
                                        playlistUrl = profile.address; host = ""; username = ""; password = ""
                                        status = "Lista activa: ${profile.name} (${loaded.size} canales)"; section = Section.LIVE
                                    } catch (e: Exception) { status = "No se pudo activar ${profile.name}: ${e.message ?: "error"}" }
                                    loading = false
                                }
                            },
                            onRemoveProfile = { profile -> profiles = profiles.filterNot { it.id == profile.id }; if (activeProfileId == profile.id) activeProfileId = "" },
                            onLoadUrl = {
                                if (playlistUrl.isBlank()) status = "Pegá primero el enlace de tu lista."
                                else scope.launch {
                                    loading = true; status = "Descargando lista…"
                                    try {
                                        val body = withContext(Dispatchers.IO) { downloadText(playlistUrl.trim()) }
                                        val content = withContext(Dispatchers.IO) { loadM3uContent(playlistUrl.trim()) }
                                        player.stop()
                                        selected = null
                                        channels = content.first
                                        movies = content.second
                                        moviesLoaded = true
                                        series = emptyList()
                                        selectedSeries = null
                                        episodes = emptyList()
                                        status = "Lista separada automáticamente: ${channels.size} canales y ${movies.size} películas."
                                        section = Section.LIVE
                                    } catch (e: Exception) { status = "Error al cargar: ${e.message ?: "revisá el enlace"}" }
                                    loading = false
                                }
                            },
                            onPickFile = { filePicker.launch(arrayOf("*/*")) },
                            onLoadMovies = {
                                scope.launch {
                                    loading = true; status = "Cargando películas…"
                                    try {
                                        val json = withContext(Dispatchers.IO) {
                                            if (authenticated) customerCatalog(customerUsername, customerPassword, "get_vod_streams", installationDeviceId, deviceLabel)
                                            else downloadText("$host/player_api.php?username=${Uri.encode(username)}&password=${Uri.encode(password)}&action=get_vod_streams")
                                        }
                                        movies = parseCatalog(json)
                                        status = "Películas cargadas: ${movies.size}"
                                    } catch (e: Exception) { status = "Error en películas: ${e.message ?: "verificá la cuenta"}" }
                                    loading = false
                                }
                            },
                            onLoadSeries = {
                                scope.launch {
                                    loading = true; status = "Cargando series…"
                                    try {
                                        val json = withContext(Dispatchers.IO) {
                                            if (authenticated) providerCatalog(playlistUrl, "get_series")
                                            else downloadText("$host/player_api.php?username=${Uri.encode(username)}&password=${Uri.encode(password)}&action=get_series")
                                        }
                                        series = parseCatalog(json)
                                        status = "Series cargadas: ${series.size}"
                                    } catch (e: Exception) { status = "Error en series: ${e.message ?: "verificá la cuenta"}" }
                                    loading = false
                                }
                            },
                            onXtream = {
                                scope.launch {
                                    loading = true; status = "Conectando…"
                                    try {
                                        val base = host.trim().trimEnd('/')
                                        require(base.startsWith("https://")) { "Usá una dirección HTTPS segura." }
                                        require(username.isNotBlank() && password.isNotBlank()) { "Completá usuario y contraseña." }
                                        val api = "$base/player_api.php?username=${Uri.encode(username)}&password=${Uri.encode(password)}&action=get_live_streams"
                                        val body = withContext(Dispatchers.IO) { downloadText(api) }
                                        val loadedChannels = parseXtream(body, base, username, password)
                                        val vodJson = withContext(Dispatchers.IO) {
                                            downloadText("$base/player_api.php?username=${Uri.encode(username)}&password=${Uri.encode(password)}&action=get_vod_streams")
                                        }
                                        val loadedMovies = parseCatalog(vodJson)
                                        player.stop()
                                        selected = null
                                        channels = loadedChannels
                                        movies = loadedMovies
                                        moviesLoaded = true
                                        series = emptyList()
                                        selectedSeries = null
                                        episodes = emptyList()
                                        status = "Lista separada automáticamente: ${channels.size} canales y ${movies.size} películas."
                                        section = Section.LIVE
                                    } catch (e: Exception) { status = "No se pudo conectar: ${e.message ?: "verificá los datos"}" }
                                    loading = false
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Usá únicamente listas y servicios que tengas autorización para reproducir.", color = Color.Gray, fontSize = 9.sp)
            }
            } else {
                LoginScreen(
                    busy = loginBusy,
                    error = loginError,
                    savedUsername = customerUsername,
                    savedPassword = customerPassword,
                    rememberLogin = rememberCustomerLogin,
                    onRememberLoginChange = { enabled ->
                        val loginPrefs = customerLoginPrefs
                        if (enabled && loginPrefs == null) {
                            rememberCustomerLogin = false
                            loginError = "No se pudo inicializar el almacenamiento cifrado. Cerrá y abrí la app para reintentar."
                        } else {
                            try {
                                if (enabled) {
                                    val saved = loginPrefs!!.edit().putBoolean("remember_customer_login", true).commit()
                                    if (!saved) error("No se pudieron guardar las preferencias seguras.")
                                    rememberCustomerLogin = true
                                    loginError = ""
                                } else {
                                    val saved = loginPrefs!!.edit().putBoolean("remember_customer_login", false)
                                        .remove("customer_username").remove("customer_password").commit()
                                    if (!saved) error("No se pudieron borrar las credenciales guardadas.")
                                    rememberCustomerLogin = false
                                    customerUsername = ""
                                    customerPassword = ""
                                    loginError = ""
                                }
                            } catch (e: Exception) {
                                rememberCustomerLogin = false
                                loginError = "Error en almacenamiento seguro: ${e.message ?: "no se pudo guardar"}"
                            }
                        }
                    },
                    onLogin = { user, pass ->
                        scope.launch {
                            loginBusy = true
                            loginError = ""
                            try {
                                // Guardar al enviar el formulario, no después del login exitoso:
                                // si hay un corte o un error de red, el usuario no pierde lo escrito.
                                if (rememberCustomerLogin) {
                                    val loginPrefs = customerLoginPrefs ?: error("El almacenamiento cifrado no está disponible; no se guardaron las credenciales.")
                                    val saved = loginPrefs.edit()
                                        .putBoolean("remember_customer_login", true)
                                        .putString("customer_username", user)
                                        .putString("customer_password", pass)
                                        .commit()
                                    if (!saved) error("No se pudieron guardar las credenciales de forma segura.")
                                }
                                val session = withContext(Dispatchers.IO) { customerLogin(user, pass, installationDeviceId, deviceLabel) }
                                val loaded = session.playlists.mapIndexed { index, address ->
                                    PlaylistProfile("server_$index", if (index == 0) "Lista principal" else "Lista secundaria", "M3U", address)
                                }
                                require(loaded.isNotEmpty()) { "El servicio no tiene listas configuradas." }
                                var loadedChannels = emptyList<Channel>()
                                var active: PlaylistProfile? = null
                                var lastPlaylistError: Exception? = null
                                for (profile in loaded) {
                                    try {
                                        val candidate = withContext(Dispatchers.IO) { loadProfileContent(profile) }
                                        if (candidate.first.isNotEmpty()) {
                                            loadedChannels = candidate.first
                                            movies = candidate.second
                                            moviesLoaded = true
                                            active = profile
                                            break
                                        }
                                        lastPlaylistError = IllegalStateException("La lista principal respondió vacía.")
                                    } catch (e: Exception) {
                                        lastPlaylistError = e
                                    }
                                }
                                if (active == null || loadedChannels.isEmpty()) {
                                    throw IllegalStateException(
                                        "No se pudo cargar ninguna lista. " +
                                            (lastPlaylistError?.message ?: "El proveedor no entregó canales.") +
                                            " Se reintentó la conexión automáticamente."
                                    )
                                }
                                customerUsername = user
                                customerPassword = pass
                                profiles = loaded
                                activeProfileId = active!!.id
                                playlistUrl = active!!.address
                                channels = loadedChannels
                                catalogLoading = false
                                section = Section.HOME
                                status = "Bienvenido ${user} · ${loadedChannels.size} canales y ${movies.size} películas"
                                authenticated = true
                            } catch (e: Exception) {
                                loginError = e.message ?: "No se pudo iniciar sesión."
                            } finally { loginBusy = false }
                        }
                    }
                )
            }
        }
    }
    if (showAd && adBitmap != null) {
        Dialog(onDismissRequest = { showAd = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Image(bitmap = adBitmap!!.asImageBitmap(), contentDescription = "Publicidad Efecto Limpio", modifier = Modifier.fillMaxWidth(0.78f).aspectRatio(16f / 9f), contentScale = ContentScale.Fit)
            }
        }
    }
}

@Composable private fun HomeScreen(channelCount: Int, status: String, onLive: () -> Unit, onSettings: () -> Unit, onMovies: () -> Unit, onSeries: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (wide) 20.dp else 13.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
            item {
                Box(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF17496A), Color(0xFF0C263B), Color(0xFF071827))), RoundedCornerShape(if (wide) 26.dp else 20.dp)).border(1.dp, Color(0xFF28617C), RoundedCornerShape(if (wide) 26.dp else 20.dp)).padding(if (wide) 30.dp else 20.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(if (wide) 54.dp else 42.dp).background(Color(0xFFFFD54A), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.LiveTv, null, tint = Navy, modifier = Modifier.size(if (wide) 32.dp else 25.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("EFECTO TV", color = White, fontSize = if (wide) 18.sp else 15.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                                Text("TU ENTRETENIMIENTO", color = Color(0xFFFFD54A), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                            }
                        }
                        Spacer(Modifier.height(if (wide) 24.dp else 17.dp))
                        Text("Todo lo que querés ver.", color = White, fontSize = if (wide) 32.sp else 24.sp, fontWeight = FontWeight.ExtraBold)
                        Text("En un solo lugar.", color = Color(0xFFB9D5E5), fontSize = if (wide) 25.sp else 19.sp, fontWeight = FontWeight.Light)
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.LiveTv, null, tint = Color(0xFFFFD54A), modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(if (channelCount > 0) "$channelCount canales disponibles" else "Tu entretenimiento empieza acá", color = Color(0xFFD2E4EF), fontSize = if (wide) 14.sp else 11.sp)
                        }
                        Spacer(Modifier.height(18.dp))
                        Button(onClick = if (channelCount > 0) onLive else onSettings, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD54A), contentColor = Navy), shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 20.dp, vertical = if (wide) 13.dp else 10.dp)) {
                            Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(7.dp))
                            Text(if (channelCount > 0) "VER TV EN VIVO" else "CONFIGURAR MI ACCESO", fontWeight = FontWeight.Black, fontSize = 12.sp)
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).height(20.dp).background(Color(0xFFFFD54A), RoundedCornerShape(3.dp)))
                    Spacer(Modifier.width(9.dp))
                    Text("EXPLORÁ EFECTO TV", color = White, fontWeight = FontWeight.ExtraBold, fontSize = if (wide) 16.sp else 13.sp, letterSpacing = 1.sp)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(if (wide) 14.dp else 9.dp)) {
                    HomeTile("TV EN VIVO", "Canales en directo", Icons.Default.LiveTv, Modifier.weight(1f), onLive, wide)
                    HomeTile("PELÍCULAS", "Grandes historias", Icons.Default.Movie, Modifier.weight(1f), onMovies, wide)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(if (wide) 14.dp else 9.dp)) {
                    HomeTile("SERIES", "Tus series favoritas", Icons.Default.VideoLibrary, Modifier.weight(1f), onSeries, wide)
                    HomeTile("MI CUENTA", "Tu acceso y ajustes", Icons.Default.AccountCircle, Modifier.weight(1f), onSettings, wide)
                }
            }
            item { Text(status, color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)) }
        }
    }
}

@Composable private fun HomeTile(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit, wide: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    Card(modifier.onFocusChanged { focused = it.isFocused }.clickable(onClick = onClick).focusable().border(if (focused) 2.dp else 1.dp, if (focused) Color(0xFFFFD54A) else Color(0xFF21445B), RoundedCornerShape(17.dp)), colors = CardDefaults.cardColors(containerColor = if (focused) Color(0xFF1B4058) else Color(0xFF102A40)), shape = RoundedCornerShape(17.dp)) {
        Column(Modifier.fillMaxWidth().padding(if (wide) 20.dp else 13.dp)) {
            Box(Modifier.size(if (wide) 48.dp else 36.dp).background(Color(0xFF1C526D), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color(0xFFFFD54A), modifier = Modifier.size(if (wide) 28.dp else 22.dp))
            }
            Spacer(Modifier.height(if (wide) 15.dp else 10.dp))
            Text(title, color = White, fontWeight = FontWeight.Black, fontSize = if (wide) 15.sp else 11.sp)
            Text(subtitle, color = Muted, fontSize = if (wide) 12.sp else 9.sp, maxLines = 1)
        }
    }
}

@Composable private fun SectionHeader(title: String, subtitle: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(38.dp).background(Color(0xFFFFD54A), RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = White, fontSize = 21.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable private fun EmptyState(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(30.dp).background(Panel, RoundedCornerShape(18.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.LiveTv, null, tint = Color(0xFFFFD54A), modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, color = White, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, fontSize = 11.sp)
    }
}

@Composable private fun CatalogPlaceholder(title: String, message: String) {
    Column(Modifier.fillMaxSize()) {
        SectionHeader(title, "Catálogo multimedia")
        Spacer(Modifier.height(20.dp))
        EmptyState("Sección preparada", message)
    }
}

@Composable private fun ChannelRow(channel: Channel, favorite: Boolean, onClick: () -> Unit, onFavorite: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.clickable(onClick = onClick).focusable().border(if (focused) 2.dp else 1.dp, if (focused) Color(0xFFFFD54A) else Color(0xFF1D4057), RoundedCornerShape(13.dp)), colors = CardDefaults.cardColors(containerColor = if (focused) Color(0xFF1B4058) else Panel), shape = RoundedCornerShape(13.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(Color(0xFF1B4B65), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.PlayCircle, null, tint = Color(0xFFFFD54A), modifier = Modifier.size(27.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(channel.name, color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                Text(channel.group, color = Muted, fontSize = 10.sp, maxLines = 1)
            }
            IconButton(onClick = onFavorite) { Icon(if (favorite) Icons.Default.Star else Icons.Default.StarBorder, null, tint = if (favorite) Color(0xFFFFD54A) else Muted) }
        }
    }
}

@Composable private fun CatalogRow(title: String, subtitle: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.clickable(onClick = onClick).focusable().border(if (focused) 2.dp else 1.dp, if (focused) Color(0xFFFFD54A) else Color(0xFF1D4057), RoundedCornerShape(13.dp)), colors = CardDefaults.cardColors(containerColor = if (focused) Color(0xFF1B4058) else Panel), shape = RoundedCornerShape(13.dp)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).background(Color(0xFF1B4B65), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.PlayCircle, null, tint = Color(0xFFFFD54A), modifier = Modifier.size(25.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2)
                Text(subtitle, color = Muted, fontSize = 10.sp, maxLines = 1)
            }
            Text("VER", color = Color(0xFFFFD54A), fontWeight = FontWeight.Black, fontSize = 10.sp)
        }
    }
}

@Composable private fun SettingsScreen(
    playlistUrl: String, setPlaylistUrl: (String) -> Unit, host: String, setHost: (String) -> Unit,
    username: String, setUsername: (String) -> Unit, password: String, setPassword: (String) -> Unit,
    showXtream: Boolean, setShowXtream: (Boolean) -> Unit, loading: Boolean, status: String,
    profiles: List<PlaylistProfile>, activeProfileId: String, autoBackup: Boolean,
    onAutoBackup: (Boolean) -> Unit, onSaveProfile: (String) -> Unit,
    onActivateProfile: (PlaylistProfile) -> Unit, onRemoveProfile: (PlaylistProfile) -> Unit,
    onLoadUrl: () -> Unit, onPickFile: () -> Unit,
    onLoadMovies: () -> Unit, onLoadSeries: () -> Unit, onXtream: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        item { SectionHeader("CONFIGURACIÓN", "Administrá tu acceso IPTV") }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("LISTA M3U / M3U8", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    OutlinedTextField(playlistUrl, setPlaylistUrl, label = { Text("Pegá el enlace de tu lista") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onLoadUrl, enabled = !loading, modifier = Modifier.weight(1f)) { Text("Cargar enlace") }
                        OutlinedButton(onClick = onPickFile) { Text("Abrir archivo") }
                    }
                }
            }
        }
        item {
            Text(status, color = Muted, fontSize = 11.sp)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

private fun sectionIcon(section: Section) = when (section) {
    Section.HOME -> Icons.Default.Home
    Section.LIVE -> Icons.Default.LiveTv
    Section.MOVIES -> Icons.Default.Movie
    Section.SERIES -> Icons.Default.VideoLibrary
    Section.FAVORITES -> Icons.Default.Star
    Section.SETTINGS -> Icons.Default.Settings
}


private data class CustomerSession(val playlists: List<String>, val expiresAt: String)

private class CustomerAuthException(val httpCode: Int, message: String) : Exception(message)

private fun customerCatalog(username: String, password: String, action: String, deviceId: String, deviceLabel: String): String {
    require(action == "get_vod_streams" || action == "get_series") { "Catálogo inválido." }
    val endpoint = "https://zumorvkalqehzztvosce.supabase.co/functions/v1/customer-catalog"
    val apiKey = "sb_publishable_feT-R_JGExnqwyIrJgw4TQ_H3I0PVXS"
    val body = org.json.JSONObject().put("username", username).put("password", password)
        .put("action", action).put("device_id", deviceId).put("device_label", deviceLabel).toString()
    val (code, response) = ResilientHttp.request(endpoint, "POST", body, mapOf(
        "Content-Type" to "application/json",
        "apikey" to apiKey,
        "Accept" to "application/json"
    ))
    if (code !in 200..299) {
        val message = try { org.json.JSONObject(response).optString("error") } catch (_: Exception) { "" }
        throw IllegalStateException(message.ifBlank { "No se pudo cargar el catálogo ($code)." })
    }
    return response
}

private fun customerLogin(username: String, password: String, deviceId: String, deviceLabel: String): CustomerSession {
    val endpoint = "https://zumorvkalqehzztvosce.supabase.co/functions/v1/customer-auth"
    val apiKey = "sb_publishable_feT-R_JGExnqwyIrJgw4TQ_H3I0PVXS"
    val body = org.json.JSONObject().put("username", username).put("password", password)
        .put("device_id", deviceId).put("device_label", deviceLabel).toString()
    val (code, response) = ResilientHttp.request(endpoint, "POST", body, mapOf(
        "Content-Type" to "application/json",
        "apikey" to apiKey,
        "Accept" to "application/json"
    ))
    val json = org.json.JSONObject(response)
    if (code !in 200..299 || !json.optBoolean("ok")) {
        throw CustomerAuthException(code, json.optString("error").ifBlank { "Usuario o contraseña incorrectos." })
    }
    val array = json.optJSONArray("playlists") ?: org.json.JSONArray()
    val urls = (0 until array.length()).mapNotNull { i ->
        array.optString(i).takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }
    require(urls.isNotEmpty()) { "No hay listas disponibles para tu cuenta." }
    return CustomerSession(urls, json.optString("expires_at"))
}

@Composable private fun LoginScreen(
    busy: Boolean,
    error: String,
    savedUsername: String,
    savedPassword: String,
    rememberLogin: Boolean,
    onRememberLoginChange: (Boolean) -> Unit,
    onLogin: (String, String) -> Unit
) {
    var username by remember(savedUsername) { mutableStateOf(savedUsername) }
    var password by remember(savedPassword) { mutableStateOf(savedPassword) }
    Box(Modifier.fillMaxSize().background(Navy).padding(24.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.fillMaxWidth().widthIn(max = 420.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.LiveTv, null, tint = Cyan, modifier = Modifier.size(54.dp))
                Text("EFECTO TV", color = White, fontSize = 27.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text("Presentado por Efecto Limpio", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(username, { username = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Usuario") }, singleLine = true)
                OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Contraseña") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                Row(Modifier.fillMaxWidth().clickable { onRememberLoginChange(!rememberLogin) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rememberLogin, onCheckedChange = onRememberLoginChange, colors = CheckboxDefaults.colors(checkedColor = Cyan, checkmarkColor = Navy))
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text("Recordar usuario y contraseña", color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Se guardan cifrados en este dispositivo", color = Muted, fontSize = 10.sp)
                    }
                }
                if (error.isNotBlank()) Text(error, color = Color(0xFFFF8A80), fontSize = 12.sp)
                Button(onClick = { onLogin(username.trim(), password) }, enabled = !busy && username.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Navy, strokeWidth = 2.dp)
                    else Text("INGRESAR", fontWeight = FontWeight.Bold)
                }
                Text("Contratá la mejor TV digital · WhatsApp 3765-149583", color = Muted, fontSize = 10.sp)
            }
        }
    }
}

private fun downloadText(address: String): String {
    // Todas las descargas del proveedor usan el mismo cliente con DNS resiliente.
    // URL.openConnection() omitía el respaldo DNS-over-HTTPS y hacía fallar
    // la consulta Xtream aunque el acceso a Supabase funcionara.
    val request = Request.Builder().url(address)
        .header("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
        .header("Accept", "*/*")
        .header("Cache-Control", "no-cache")
        .build()
    val (code, body) = ResilientHttp.executeText(request)
    if (code !in 200..299) error("El servidor respondió HTTP $code")
    return body.removePrefix("\uFEFF")
}

private fun normalizeChannelName(name: String): String = name.lowercase().replace(Regex("[^a-z0-9áéíóúüñ]"), "").trim()

private fun loadProfileContent(profile: PlaylistProfile): Pair<List<Channel>, List<CatalogItem>> {
    return if (profile.type == "XTREAM") {
        val base = profile.address.trim().trimEnd('/')
        require(base.startsWith("https://")) { "El servidor debe usar HTTPS." }
        val credentials = "username=${Uri.encode(profile.username)}&password=${Uri.encode(profile.password)}"
        val liveApi = "$base/player_api.php?$credentials&action=get_live_streams"
        val vodApi = "$base/player_api.php?$credentials&action=get_vod_streams"
        val live = parseXtream(downloadText(liveApi), base, profile.username, profile.password)
        val vod = parseCatalog(downloadText(vodApi))
        live to vod
    } else {
        loadM3uContent(profile.address)
    }
}

private fun loadM3uContent(address: String): Pair<List<Channel>, List<CatalogItem>> {
    // El panel administra una URL M3U Plus. Algunos proveedores dejan de entregar
    // el archivo M3U, o lo devuelven vacío, aunque su API Xtream siga funcionando.
    // Primero intentamos M3U; si no trae TV, usamos las credenciales de ESA misma
    // URL para consultar los canales en vivo por player_api.php.
    val access = providerAccess(address)
    val parsed = try {
        downloadM3uCatalog(address)
    } catch (m3uError: Exception) {
        if (access == null) throw m3uError
        emptyList<Channel>() to emptyList<CatalogItem>()
    }

    if (parsed.first.isNotEmpty()) {
        if (parsed.second.isNotEmpty() || access == null) return parsed
        val vod = try {
            parseCatalog(providerCatalog(address, "get_vod_streams"))
        } catch (_: Exception) {
            emptyList()
        }
        return parsed.first to vod
    }

    if (access == null) return parsed

    val credentials = "username=${Uri.encode(access.username)}&password=${Uri.encode(access.password)}"
    val liveUrl = "${access.host}/player_api.php?${credentials}&action=get_live_streams"
    val live = parseXtream(downloadText(liveUrl), access.host, access.username, access.password)
    val vod = if (parsed.second.isNotEmpty()) parsed.second else try {
        parseCatalog(providerCatalog(address, "get_vod_streams"))
    } catch (_: Exception) {
        emptyList()
    }

    if (live.isEmpty() && vod.isEmpty()) {
        error("El proveedor respondió, pero no entregó canales de TV.")
    }
    return live to vod
}

private fun downloadM3uCatalog(address: String): Pair<List<Channel>, List<CatalogItem>> {
    // Procesar por streaming: nunca cargar el archivo M3U completo en RAM.
    // Limitar los elementos retenidos protege TV Box con memoria reducida.
    val request = Request.Builder().url(address)
        .header("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
        .header("Accept", "*/*")
        .header("Cache-Control", "no-cache")
        .build()
    val groupRegex = Regex("""group-title="([^"]*)"""")
    var lastError: java.io.IOException? = null
    for (attempt in 1..3) {
        try {
            return ResilientHttp.client.newCall(request).execute().use { response ->
                if (response.code !in 200..299) error("El servidor respondió HTTP ${response.code}")
                val body = response.body ?: error("El servidor devolvió una lista vacía.")
                val live = ArrayList<Channel>()
                val vod = ArrayList<CatalogItem>()
                var name = "Canal"
                var group = "Canales"
                body.charStream().buffered().use { reader ->
                    while (true) {
                        val raw = reader.readLine() ?: break
                        if (raw.length > 16384) continue
                        val line = raw.trim()
                        if (line.startsWith("#EXTINF", true)) {
                            name = line.substringAfterLast(',').trim().ifBlank { "Contenido" }
                            group = groupRegex.find(line)?.groupValues?.get(1) ?: "Sin categoría"
                        } else if (line.isNotBlank() && !line.startsWith("#") &&
                            (line.startsWith("http://") || line.startsWith("https://"))) {
                            if (isLivePlaylistEntry(group, line)) {
                                if (live.size < 20000) live.add(Channel(name, line, group))
                            } else if (vod.size < 5000) {
                                val path = line.substringBefore('?').substringBefore('#')
                                val ext = path.substringAfterLast('.', "mp4").ifBlank { "mp4" }
                                vod.add(CatalogItem(id = line, name = name, category = group, extension = ext, url = line))
                            }
                            name = "Canal"
                            group = "Canales"
                        }
                    }
                }
                if (live.isEmpty() && vod.isEmpty()) error("El servidor devolvió una lista vacía.")
                live to vod
            }
        } catch (e: java.io.IOException) {
            lastError = e
            if (attempt < 3) {
                try { Thread.sleep(700L * attempt) } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw java.io.IOException("Se interrumpió la descarga de la lista.", e)
                }
            }
        }
    }
    throw java.io.IOException("No se pudo descargar la lista después de 3 intentos: ${lastError?.message ?: "error de conexión"}", lastError)
}
private fun loadProfileChannels(profile: PlaylistProfile): List<Channel> =
    loadProfileContent(profile).first

// Lee la lista M3U línea por línea para evitar cargar archivos gigantes completos
// en memoria, algo que puede cerrar la app en TV Box con poca RAM.
private fun downloadM3uChannels(address: String): List<Channel> {
    // Descarga completa con reintentos ante cortes de conexión del proveedor.
    val request = Request.Builder().url(address)
        .header("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
        .header("Accept", "*/*")
        .header("Cache-Control", "no-cache")
        .build()
    val (httpCode, bodyText) = ResilientHttp.executeText(request)
    if (httpCode !in 200..299) error("El servidor respondió HTTP $httpCode")
    if (bodyText.isBlank()) error("El servidor devolvió una lista vacía.")
    return parseM3uChannels(bodyText)
}
private fun parseM3uChannels(text: String): List<Channel> {
    val result = mutableListOf<Channel>()
    var name = "Canal"
    var group = "Canales"
    text.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.startsWith("#EXTINF", true)) {
            name = line.substringAfterLast(',').trim().ifBlank { "Canal" }
            group = Regex("""group-title="([^"]*)"""").find(line)?.groupValues?.get(1) ?: "Canales"
        } else if (line.isNotBlank() && !line.startsWith("#") &&
            (line.startsWith("http://") || line.startsWith("https://"))) {
            if (isLivePlaylistEntry(group, line)) result.add(Channel(name, line, group))
            name = "Canal"
            group = "Canales"
        }
    }
    return result
}

// Divide una lista M3U en TV en vivo y películas. Conserva el enlace VOD original.
private fun parseM3uCatalog(text: String): Pair<List<Channel>, List<CatalogItem>> {
    val live = mutableListOf<Channel>()
    val vod = mutableListOf<CatalogItem>()
    var name = "Canal"
    var group = "Canales"
    text.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.startsWith("#EXTINF", true)) {
            name = line.substringAfterLast(',').trim().ifBlank { "Contenido" }
            group = Regex("""group-title="([^"]*)"""").find(line)?.groupValues?.get(1) ?: "Sin categoría"
        } else if (line.isNotBlank() && !line.startsWith("#") &&
            (line.startsWith("http://") || line.startsWith("https://"))) {
            if (isLivePlaylistEntry(group, line)) {
                live += Channel(name, line, group)
            } else {
                val path = line.substringBefore('?').substringBefore('#')
                val ext = path.substringAfterLast('.', "mp4").ifBlank { "mp4" }
                vod += CatalogItem(id = line, name = name, category = group, extension = ext, url = line)
            }
            name = "Canal"
            group = "Canales"
        }
    }
    return live to vod
}

private fun parseM3u(text: String): List<Channel> {
    val result = mutableListOf<Channel>()
    var name = "Canal"; var group = "Canales"
    text.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.startsWith("#EXTINF", true)) {
            name = line.substringAfterLast(',').trim().ifBlank { "Canal" }
            group = Regex("""group-title="([^"]*)"""").find(line)?.groupValues?.get(1) ?: "Canales"
        } else if (line.isNotBlank() && !line.startsWith("#") &&
            (line.startsWith("http://") || line.startsWith("https://"))) {
            if (isLivePlaylistEntry(group, line)) result += Channel(name, line, group); name = "Canal"; group = "Canales"
        }
    }
    return result
}

private fun parseXtream(json: String, base: String, user: String, pass: String): List<Channel> {
    val array = org.json.JSONArray(json)
    val result = mutableListOf<Channel>()
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        val id = item.optString("stream_id")
        val name = item.optString("name", "Canal $id")
        val ext = item.optString("container_extension", "m3u8").ifBlank { "m3u8" }
        val category = item.optString("category_name", "Canales")
        if (id.isNotBlank()) result += Channel(name, "$base/live/${Uri.encode(user)}/${Uri.encode(pass)}/$id.$ext", category)
    }
    return result
}


private data class ProviderAccess(val host: String, val username: String, val password: String) {
    fun movieUrl(id: String, ext: String) = "$host/movie/${Uri.encode(username)}/${Uri.encode(password)}/$id.$ext"
    fun seriesInfoUrl(id: String) = "$host/player_api.php?username=${Uri.encode(username)}&password=${Uri.encode(password)}&action=get_series_info&series_id=${Uri.encode(id)}"
}
private fun providerCatalog(address: String, action: String): String {
    require(action == "get_vod_streams" || action == "get_series") { "Catálogo inválido." }
    val access = providerAccess(address) ?: error("No se pudieron leer las credenciales de la lista principal.")
    val api = "${access.host}/player_api.php?username=${Uri.encode(access.username)}&password=${Uri.encode(access.password)}&action=${action}"
    return downloadText(api)
}

private fun providerAccess(address: String): ProviderAccess? {
    return try {
        val uri = Uri.parse(address)
        val scheme = uri.scheme ?: return null
        val authority = uri.encodedAuthority ?: return null
        val user = uri.getQueryParameter("username") ?: return null
        val pass = uri.getQueryParameter("password") ?: return null
        if (user.isBlank() || pass.isBlank()) return null
        ProviderAccess("$scheme://$authority", user, pass)
    } catch (_: Exception) { null }
}

private fun isLivePlaylistEntry(group: String, url: String): Boolean {
    // El nombre de la categoría no determina si es VOD: muchos proveedores
    // agrupan canales lineales de cine dentro de "Películas", "Cine" o "Movies".
    // Mantener esos canales en CANALES; separar solo enlaces VOD inequívocos.
    val u = url.lowercase().substringBefore('?')
    val vodPath = listOf("/movie/", "/series/", "/vod/").any { u.contains(it) }
    val vodFile = listOf(".mkv", ".avi", ".mp4", ".mov", ".wmv").any { u.endsWith(it) }
    return !vodPath && !vodFile
}

private fun parseCatalog(json: String): List<CatalogItem> {
    val root = org.json.JSONTokener(json.trim().removePrefix("\uFEFF")).nextValue()
    val arrays = mutableListOf<org.json.JSONArray>()
    when (root) {
        is org.json.JSONArray -> arrays.add(root)
        is org.json.JSONObject -> {
            val keys = listOf("data", "items", "results", "streams", "series", "movie_data", "vod", "list", "response")
            keys.forEach { key -> root.optJSONArray(key)?.let { arrays.add(it) } }
            if (arrays.isEmpty()) {
                val values = root.keys()
                val collected = org.json.JSONArray()
                while (values.hasNext()) {
                    val value = root.opt(values.next())
                    if (value is org.json.JSONObject) collected.put(value)
                    else if (value is org.json.JSONArray) for (i in 0 until value.length()) collected.put(value.opt(i))
                }
                if (collected.length() > 0) arrays.add(collected)
            }
        }
    }
    val result = mutableListOf<CatalogItem>()
    val seen = mutableSetOf<String>()
    arrays.forEach { array ->
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val rawId = item.optString("stream_id").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("series_id").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("vod_id").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("id").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("streamId").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("seriesId").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("num").takeIf { it.isNotBlank() && it != "null" }
            val name = item.optString("name").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("title").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("series_name").takeIf { it.isNotBlank() && it != "null" }
                ?: "Contenido ${result.size + 1}"
            val id = rawId ?: "item_${name.lowercase().hashCode()}_${result.size}"
            if (!seen.add(id)) continue
            val category = item.optString("category_name").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("category").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("category_id").takeIf { it.isNotBlank() && it != "null" }
                ?: "Sin categoría"
            val image = item.optString("stream_icon").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("cover").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("cover_big").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("movie_image").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("poster").takeIf { it.isNotBlank() && it != "null" }
                ?: ""
            val extension = item.optString("container_extension").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("extension").takeIf { it.isNotBlank() && it != "null" }
                ?: "mp4"
            result += CatalogItem(id, name, category, image, extension)
        }
    }
    return result
}

private fun parseSeriesEpisodes(json: String, host: String, user: String, pass: String): List<Channel> {
    val root = org.json.JSONObject(json)
    val info = root.optJSONObject("info")
    val seriesTitle = info?.optString("name", "Serie") ?: "Serie"
    val seasons = root.optJSONObject("episodes") ?: return emptyList()
    val result = mutableListOf<Channel>()
    val keys = seasons.keys()
    while (keys.hasNext()) {
        val seasonKey = keys.next()
        val seasonEpisodes = seasons.optJSONArray(seasonKey) ?: continue
        for (i in 0 until seasonEpisodes.length()) {
            val ep = seasonEpisodes.optJSONObject(i) ?: continue
            val id = ep.optString("id")
            if (id.isBlank()) continue
            val ext = ep.optString("container_extension", "mp4").ifBlank { "mp4" }
            val title = ep.optString("title", "Episodio ${i + 1}")
            val season = ep.optString("season", seasonKey)
            val url = "$host/series/${Uri.encode(user)}/${Uri.encode(pass)}/$id.$ext"
            result += Channel("$seriesTitle - $title", "https://placeholder.invalid", "Temporada $season")
                .copy(url = url)
        }
    }
    return result
}


private fun checkLatestAppRelease(): Pair<Int, String>? {
    val connection = URL("https://api.github.com/repos/daniramirez0979-rgb/mi-iptv-efecto/releases/latest").openConnection() as HttpURLConnection
    connection.connectTimeout = 10000
    connection.readTimeout = 10000
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    connection.setRequestProperty("User-Agent", "EFECTO-TV-Android")
    return try {
        if (connection.responseCode !in 200..299) return null
        val json = org.json.JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val tag = json.optString("tag_name")
        val version = Regex("""(\d+)""").find(tag)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val assets = json.optJSONArray("assets") ?: return null
        var apkUrl = ""
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (asset.optString("name").endsWith(".apk", true)) {
                apkUrl = asset.optString("browser_download_url")
                break
            }
        }
        if (apkUrl.isBlank()) null else version to apkUrl
    } catch (_: Exception) { null } finally { connection.disconnect() }
}

private data class TvAdConfig(val enabled:Boolean=false,val imageUrl:String="",val initialDelayMinutes:Int=3,val intervalMinutes:Int=30,val durationSeconds:Int=8)
private fun fetchTvAdConfig(): TvAdConfig {
    val (code, response) = ResilientHttp.request(
        "https://zumorvkalqehzztvosce.supabase.co/functions/v1/tv-advertisement",
        headers = mapOf("apikey" to "sb_publishable_feT-R_JGExnqwyIrJgw4TQ_H3I0PVXS")
    )
    if (code !in 200..299) error("No se pudo consultar la publicidad (HTTP $code).")
    val json = org.json.JSONObject(response)
    val image = json.optString("image_url", "")
    return TvAdConfig(
        json.optBoolean("enabled", false) && image.startsWith("https://"),
        image,
        json.optInt("initial_delay_minutes", 3).coerceIn(1, 1440),
        json.optInt("interval_minutes", 30).coerceIn(5, 1440),
        json.optInt("duration_seconds", 8).coerceIn(3, 30)
    )
}

private fun fetchGithubAppUpdate(): QuadUpdate? {
    return try {
        val (code, response) = ResilientHttp.request(
            "https://api.github.com/repos/daniramirez0979-rgb/mi-iptv-efecto/releases/latest",
            headers = mapOf(
                "Accept" to "application/vnd.github+json",
                "User-Agent" to "EFECTO-TV-Android",
                "Cache-Control" to "no-cache"
            )
        )
        if (code !in 200..299) return null
        val json = org.json.JSONObject(response)
        if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) return null
        val body = json.optString("body", "")
        val versionCode = Regex("""(?m)^version_code=(\d+)\s*$""")
            .find(body)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val assets = json.optJSONArray("assets") ?: return null
        var apkUrl = ""
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (asset.optString("name").endsWith(".apk", true)) {
                apkUrl = asset.optString("browser_download_url")
                break
            }
        }
        if (versionCode <= BuildConfig.VERSION_CODE || !apkUrl.startsWith("https://")) return null
        QuadUpdate(versionCode, json.optString("name", "Efecto TV"), "Actualización disponible desde el servidor alternativo.", apkUrl)
    } catch (_: Exception) {
        null
    }
}

private fun fetchAuthorizedAppUpdate(): QuadUpdate? {
    return try {
        val (code, response) = ResilientHttp.request(
            "https://zumorvkalqehzztvosce.supabase.co/functions/v1/app-update-check",
            headers = mapOf(
                "apikey" to "sb_publishable_feT-R_JGExnqwyIrJgw4TQ_H3I0PVXS",
                "Cache-Control" to "no-cache",
                "Pragma" to "no-cache",
                "User-Agent" to "Efecto-TV-Android"
            )
        )
        if (code !in 200..299) return fetchGithubAppUpdate()
        val json = org.json.JSONObject(response)
        if (!json.optBoolean("authorized", false)) return null
        val versionCode = json.optInt("version_code", 0)
        val versionName = json.optString("version_name", "Efecto TV")
        val message = json.optString("message", "Hay una nueva actualización de Efecto TV.")
        val apkUrl = json.optString("apk_url", "")
        if (versionCode <= BuildConfig.VERSION_CODE || !apkUrl.startsWith("https://")) null
        else QuadUpdate(versionCode, versionName, message, apkUrl)
    } catch (_: Exception) {
        fetchGithubAppUpdate()
    }
}

private fun downloadUpdateApk(url: String, context: android.content.Context): File {
    require(url.startsWith("https://", ignoreCase = true)) { "El enlace de actualización no es seguro." }
    val directory = File(context.cacheDir, "updates").apply { mkdirs() }
    val partial = File(directory, "efecto-tv-update.apk.part")
    val destination = File(directory, "efecto-tv-update.apk")
    try {
        val request = Request.Builder().url(url).header("User-Agent", "EFECTO-TV-Android").build()
        ResilientHttp.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("El servidor respondió ${response.code}.")
            if (!response.request.url.isHttps) error("La descarga dejó de usar HTTPS.")
            val body = response.body ?: error("El servidor no entregó el archivo.")
            val maxBytes = 250L * 1024L * 1024L
            if (body.contentLength() > maxBytes) error("La APK supera el tamaño permitido.")
            body.byteStream().use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > maxBytes) error("La APK supera el tamaño permitido.")
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
        }
        if (!partial.isFile || partial.length() < 1024L) error("El archivo descargado está incompleto.")
        if (destination.exists()) destination.delete()
        if (!partial.renameTo(destination)) error("No se pudo preparar el instalador.")
        return destination
    } finally {
        if (partial.exists()) partial.delete()
    }
}

private data class QuadUpdate(val first: Int, val second: String, val third: String, val fourth: String)