package ar.com.efectolimpio.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class EfectoFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        FcmTokenRegistrar.register(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: "Efecto Limpio · Nueva venta"
        val body = message.notification?.body ?: message.data["body"] ?: "Se registró una nueva venta."
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel("efecto_sales", "Ventas de Efecto Limpio", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val notification = NotificationCompat.Builder(this, "efecto_sales")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(
                (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
                notification
            )
        } catch (_: SecurityException) {
        }
    }
}

object FcmTokenRegistrar {
    private const val BASE = "https://edypzlttwcdrvwwvcouj.supabase.co"
    private const val API_KEY = "sb_publishable_C0w7aVDR9t3WiiWH5ejfDw_8xWw4atg"

    fun registerLatest(context: Context) {
        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token -> register(context, token) }
    }

    fun register(context: Context, token: String) {
        val prefs = context.getSharedPreferences(AdminSalesWorker.PREFS, Context.MODE_PRIVATE)
        val accessToken = prefs.getString("access_token", null) ?: return
        Thread {
            var connection: java.net.HttpURLConnection? = null
            try {
                connection = (java.net.URL("$BASE/functions/v1/admin-push").openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("apikey", API_KEY)
                    setRequestProperty("Authorization", "Bearer $accessToken")
                }
                val payload = org.json.JSONObject()
                    .put("action", "register")
                    .put("token", token)
                    .put("platform", "android")
                    .toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                connection.responseCode
            } catch (_: Exception) {
            } finally {
                connection?.disconnect()
            }
        }.start()
    }
}
