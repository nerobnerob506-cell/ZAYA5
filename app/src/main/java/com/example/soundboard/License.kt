package com.example.soundboard

import android.content.Context
import android.os.Build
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
        if (key.length < 4) return LicenseResult.Fail("Invalid key")
        val result = try {
            doVerify(ctx, key)
        } catch (e: java.io.IOException) {
            return LicenseResult.Fail("Check your internet connection")
        } catch (e: Exception) {
            return LicenseResult.Fail("Something went wrong: ${e.message}")
        }
        if (result is LicenseResult.Fail && result.clearKey) forget(ctx)
        return result
    }

    private fun doVerify(ctx: Context, key: String): LicenseResult {
        val me = deviceId(ctx)
        var r = http("GET", key)
        if (r.code == 401 || r.code == 403) return LicenseResult.Fail("Server access denied (check Firebase rules)")
        if (r.code != 200) return LicenseResult.Fail("Server error (${r.code})")
        if (r.body.trim() == "null") return LicenseResult.Fail("Invalid key", clearKey = true)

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
            if (r.code != 200 || r.body.trim() == "null") return LicenseResult.Fail("Activation failed, please try again")
            o = JSONObject(r.body)
        }

        if (multi && o.optInt("days", 3) > 0 && !o.has("activatedAt")) {
            // Shared timed key: the clock starts when the FIRST phone uses it, all phones share the same end time
            val put = JSONObject()
                .put("days", o.optInt("days", 3))
                .put("multi", true)
                .put("activatedAt", JSONObject().put(".sv", "timestamp"))
            http("PUT", key, put.toString())   // if another phone was first, rules reject this and we just read its time
            r = http("GET", key)
            if (r.code != 200 || r.body.trim() == "null") return LicenseResult.Fail("Activation failed, please try again")
            o = JSONObject(r.body)
        }

        val days = o.optInt("days", 3)
        if (days <= 0) {
            // Unlimited key: meyad nei (multi hole onno phone e-o cholbe)
            if (!multi && o.optString("device") != me)
                return LicenseResult.Fail("This key is already used on another phone", clearKey = true)
            unlimited = true
            expiryElapsed = SystemClock.elapsedRealtime() + Long.MAX_VALUE / 4
            saveKey(ctx, key)
            report(ctx, key, me, o)
            return LicenseResult.Ok(Long.MAX_VALUE / 4)
        }

        if (!multi && o.optString("device") != me)
            return LicenseResult.Fail("This key is already used on another phone", clearKey = true)
        if (!o.has("activatedAt")) return LicenseResult.Fail("Activation failed, please try again")

        val expiry = o.getLong("activatedAt") + days * DAY_MS
        val now = r.serverTime
        if (now <= 0L) return LicenseResult.Fail("Could not read server time, please try again")
        val remaining = expiry - now
        if (remaining <= 0L) return LicenseResult.Fail("This key has expired", clearKey = true)

        unlimited = false
        expiryElapsed = SystemClock.elapsedRealtime() + remaining
        saveKey(ctx, key)
        report(ctx, key, me, o)
        return LicenseResult.Ok(remaining)
    }

    /** Tells the dashboard which phone is using this key (model, app version, first/last seen). Never blocks the login. */
    private fun report(ctx: Context, key: String, me: String, o: JSONObject) {
        try {
            val old = o.optJSONObject("phones")?.optJSONObject(me)
            val ver = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
            val body = JSONObject()
                .put("model", "${Build.MANUFACTURER} ${Build.MODEL}".take(60))
                .put("appVersion", ver.take(20))
                .put("firstSeen", if (old != null && old.has("firstSeen")) old.get("firstSeen")
                                  else JSONObject().put(".sv", "timestamp"))
                .put("lastSeen", JSONObject().put(".sv", "timestamp"))
            http("PUT", "$key/phones/$me", body.toString())
        } catch (_: Exception) { }
    }

    /** Service theke: background e abar server check kore (key batil hole isActive false hoye jabe) */
    fun recheckAsync(ctx: Context) {
        val app = ctx.applicationContext
        Thread { savedKey(app)?.let { verify(app, it) } }.start()
    }
}
