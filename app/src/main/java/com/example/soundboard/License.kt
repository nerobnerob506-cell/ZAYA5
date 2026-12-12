package com.example.soundboard

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

sealed class LicenseResult {
    data class Ok(val remainingMs: Long) : LicenseResult()
    /** clearKey = true hole key ta sotti-i bhul/expired/onno phone e, tai save kora key muche felo */
    data class Fail(val message: String, val clearKey: Boolean = false) : LicenseResult()
}

/**
 * Key system: ek key = ek phone, meyad key activate korar por theke (server er shomoy diye).
 * Phone er ghori change korle kono labh nei, karon shomoy neya hoy server er Date header theke.
 */
object License {
    private const val PREF = "license"
    private const val DAY_MS = 86_400_000L

    /** Verify howar por ekhane "meyad shesh hobe elapsedRealtime er koto te" ta rakha hoy (memory te, disk e na) */
    @Volatile private var expiryElapsed = 0L
    @Volatile private var unlimited = false

    fun isUnlimited() = unlimited && isActive()

    fun isActive() = SystemClock.elapsedRealtime() < expiryElapsed
    fun remainingMs() = (expiryElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)

    fun savedKey(ctx: Context): String? =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("key", null)

    private fun saveKey(ctx: Context, key: String) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("key", key).apply()

    private fun forget(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove("key").apply()
        expiryElapsed = 0L
    }

    fun deviceId(ctx: Context): String =
        Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"

    fun normalize(raw: String) = raw.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "")

    private class Resp(val code: Int, val body: String, val serverTime: Long)

    private fun http(method: String, key: String, body: String? = null): Resp {
        val c = URL("${Config.FIREBASE_DB_URL}/keys/$key.json").openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            return Resp(code, text, c.date)
        } finally {
            c.disconnect()
        }
    }

    /** Blocking. Background thread / Dispatchers.IO theke chalao. */
    fun verify(ctx: Context, rawKey: String): LicenseResult {
        val key = normalize(rawKey)
        if (key.length < 4) return LicenseResult.Fail("Key ta thik nei")
        val result = try {
            doVerify(ctx, key)
        } catch (e: java.io.IOException) {
            return LicenseResult.Fail("Internet check koro, server e connect hoyni")
        } catch (e: Exception) {
            return LicenseResult.Fail("Somossa hoyeche: ${e.message}")
        }
        if (result is LicenseResult.Fail && result.clearKey) forget(ctx)
        return result
    }

    private fun doVerify(ctx: Context, key: String): LicenseResult {
        val me = deviceId(ctx)
        var r = http("GET", key)
        if (r.code == 401 || r.code == 403) return LicenseResult.Fail("Server access nei (Firebase rules check koro)")
        if (r.code != 200) return LicenseResult.Fail("Server somossa (${r.code})")
        if (r.body.trim() == "null") return LicenseResult.Fail("Key bhul", clearKey = true)

        var o = JSONObject(r.body)
        val multi = o.optBoolean("multi", false)   // multi = jotogulo phone e cholbe, device bandha hobe na
        if (!multi && !o.has("device")) {
            // Prothom bar activate: ei phone er sathe key bendhe felo
            val put = JSONObject()
                .put("days", o.optInt("days", 3))
                .put("device", me)
                .put("activatedAt", JSONObject().put(".sv", "timestamp"))
            http("PUT", key, put.toString())   // onno phone age korle rules eta reject korbe, tai niche abar pori
            r = http("GET", key)
            if (r.code != 200 || r.body.trim() == "null") return LicenseResult.Fail("Activate hoyni, abar chesta koro")
            o = JSONObject(r.body)
        }

        val days = o.optInt("days", 3)
        if (days <= 0) {
            // Unlimited key: meyad nei (multi hole onno phone e-o cholbe)
            if (!multi && o.optString("device") != me)
                return LicenseResult.Fail("Ei key onno phone e use hoye gese", clearKey = true)
            unlimited = true
            expiryElapsed = SystemClock.elapsedRealtime() + Long.MAX_VALUE / 4
            saveKey(ctx, key)
            return LicenseResult.Ok(Long.MAX_VALUE / 4)
        }
        if (multi) return LicenseResult.Fail("Key setup bhul (multi key er days 0 hote hobe)", clearKey = true)

        if (o.optString("device") != me)
            return LicenseResult.Fail("Ei key onno phone e use hoye gese", clearKey = true)
        if (!o.has("activatedAt")) return LicenseResult.Fail("Activate hoyni, abar chesta koro")

        val expiry = o.getLong("activatedAt") + days * DAY_MS
        val now = r.serverTime
        if (now <= 0L) return LicenseResult.Fail("Server er shomoy pawa jayni, abar chesta koro")
        val remaining = expiry - now
        if (remaining <= 0L) return LicenseResult.Fail("Key er meyad shesh", clearKey = true)

        unlimited = false
        expiryElapsed = SystemClock.elapsedRealtime() + remaining
        saveKey(ctx, key)
        return LicenseResult.Ok(remaining)
    }

    /** Service theke: background e abar server check kore (key batil hole isActive false hoye jabe) */
    fun recheckAsync(ctx: Context) {
        val app = ctx.applicationContext
        Thread { savedKey(app)?.let { verify(app, it) } }.start()
    }
}
