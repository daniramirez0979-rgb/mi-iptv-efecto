package ar.com.efectolimpio.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class AdminSalesWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    companion object {
        const val PREFS = "efecto_admin_notifications"
        const val BASE = "https://edypzlttwcdrvwwvcouj.supabase.co"
        const val API_KEY = "sb_publishable_C0w7aVDR9t3WiiWH5ejfDw_8xWw4atg"
        const val UNIQUE_WORK = "efecto_admin_sales_poll"
        fun schedule(context: Context) {
            val request = androidx.work.PeriodicWorkRequestBuilder<AdminSalesWorker>(15, java.util.concurrent.TimeUnit.MINUTES)
                .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
                .build()
            androidx.work.WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK, androidx.work.ExistingPeriodicWorkPolicy.UPDATE, request
            )
        }
        fun stop(context: Context) {
            androidx.work.WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        }
    }

    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var access = prefs.getString("access_token", null) ?: return Result.success()
        val refresh = prefs.getString("refresh_token", null) ?: return Result.success()
        val since = prefs.getString("last_created_at", null) ?: return Result.success()
        try {
            var response = requestOrders(access, since)
            if (response.first == 401) {
                val refreshed = refreshSession(refresh) ?: return Result.retry()
                access = refreshed.optString("access_token", access)
                val newRefresh = refreshed.optString("refresh_token", refresh)
                prefs.edit().putString("access_token", access).putString("refresh_token", newRefresh).apply()
                response = requestOrders(access, since)
            }
            if (response.first !in 200..299) return if (response.first >= 500) Result.retry() else Result.success()
            val rows = JSONArray(response.second)
            val seen = prefs.getStringSet("seen_order_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
            var latest = since
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val id = row.optString("id")
                val created = row.optString("created_at")
                if (id.isNotBlank() && !seen.contains(id)) {
                    showNotification(row.optString("order_number", "nueva"))
                    seen.add(id)
                }
                if (created > latest) latest = created
            }
            // Keep the ID set bounded; the timestamp is the primary cursor.
            if (seen.size > 500) {
                val trimmed = seen.toList().takeLast(300).toSet()
                prefs.edit().putStringSet("seen_order_ids", trimmed).putString("last_created_at", latest).apply()
            } else {
                prefs.edit().putStringSet("seen_order_ids", seen).putString("last_created_at", latest).apply()
            }
            return Result.success()
        } catch (_: Exception) {
            return Result.retry()
        }
    }

    private fun requestOrders(token: String, since: String): Pair<Int, String> {
        val filter = "created_at=gte." + since +
            "&status=eq.pending&vendor_id=not.is.null&select=id,order_number,created_at&order=created_at.asc&limit=100"
        val url = URL("$BASE/rest/v1/orders?$filter")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("apikey", API_KEY)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        return code to body
    }

    private fun refreshSession(refresh: String): JSONObject? {
        val conn = (URL("$BASE/auth/v1/token?grant_type=refresh_token").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("apikey", API_KEY)
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(JSONObject().put("refresh_token", refresh).toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        return if (code in 200..299) JSONObject(body) else null
    }

    private fun showNotification(number: String) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel("efecto_sales", "Ventas de Efecto Limpio", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Avisos cuando un vendedor registra una venta"
            })
        }
        val notification = NotificationCompat.Builder(applicationContext, "efecto_sales")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Efecto Limpio · Nueva venta")
            .setContentText("Se registró la venta N.º $number")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(applicationContext).notify(number.hashCode(), notification) } catch (_: SecurityException) {}
    }
}
