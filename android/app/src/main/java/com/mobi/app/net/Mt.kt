package com.mobi.app.net

import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

data class MtResp(val status: Int, val body: String, val setCookie: String?)

object Mt {
    const val HOST = "https://sg.mangatoon.mobi"
    private const val SALT = "66c10a61bd916c23f3b33810d3785d17"
    private const val PUB_B64 =
        "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDOAp3D6f1i548Y5LXUXqpVhODehqkTQ4G6nqfcp08Rw4iqO85DcIPTfEXUYL1832q3Zw87yh4hpgiot+CGKX6q6hHueiUqAKLHxL0r9h0DEoV0m0JdDh4+DxQmS4xDvQ8mFpGUI1RIoSTfPcG8cxwCYtHtg1IDL2YyBDgvffMlVwIDAQAB"
    private const val ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val UNRESERVED = "-_.!~*'()"

    private val pubKey by lazy {
        val der = Base64.decode(PUB_B64, Base64.DEFAULT)
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
    }

    fun toonData(jsonStr: String, toonS: Long): String {
        val data = jsonStr.toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, pubKey)
        val acc = ByteArrayOutputStream()
        var i = 0
        while (i < data.size) {
            val end = minOf(i + 117, data.size)
            acc.write(cipher.doFinal(data, i, end - i))
            i = end
        }
        val b64 = Base64.encodeToString(acc.toByteArray(), Base64.NO_WRAP)
        val shift = (toonS % 64).toInt()
        val sb = StringBuilder(b64.length)
        for (ch in b64) {
            val idx = ALPHA.indexOf(ch)
            if (idx >= 0) sb.append(ALPHA[(idx + shift) % 64]) else sb.append(ch)
        }
        return sb.toString()
    }

    private fun uriEncode(s: String): String {
        val sb = StringBuilder()
        for (c in s) {
            if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || UNRESERVED.indexOf(c) >= 0) {
                sb.append(c)
            } else {
                for (b in c.toString().toByteArray(Charsets.UTF_8)) {
                    sb.append('%').append("%02X".format(b.toInt() and 0xFF))
                }
            }
        }
        return sb.toString()
    }

    private fun common(): LinkedHashMap<String, String> {
        val ts = System.currentTimeMillis() / 1000
        return linkedMapOf(
            "_package" to "mobi.mangatoon.comics.aphone",
            "_v" to "3.39.05",
            "_vc" to "25755",
            "_ov" to "13",
            "_brand" to "Google",
            "_model" to "Pixel 6",
            "_locale" to "en_US",
            "_language" to "en",
            "_cpu" to "aarch64",
            "_lat" to "0",
            "_udid" to "0000000000000000",
            "_resolution" to "1080x2340",
            "_ram" to "8000000",
            "_" to ts.toString(),
            "_tz" to "0",
            "_network" to "WIFI",
            "_it" to (ts - 100).toString()
        )
    }

    private fun makeSign(params: Map<String, String>, path: String): String {
        val keys = params.keys.filter { !params[it].isNullOrEmpty() }.sorted()
        val base = path + keys.joinToString("&") { "$it=${uriEncode(params[it]!!)}" } + SALT
        val dig = MessageDigest.getInstance("MD5").digest(base.toByteArray(Charsets.UTF_8))
        return dig.joinToString("") { "%02x".format(it) }
    }

    fun call(
        path: String,
        extra: Map<String, String> = emptyMap(),
        body: String? = null,
        cookie: String? = null,
        contentType: String? = null
    ): MtResp {
        val ts = System.currentTimeMillis() / 1000
        val params = common()
        params.putAll(extra)
        params["sign"] = makeSign(params, path)
        val td = toonData(JSONObject(params as Map<*, *>).toString(), ts)
        val url = "$HOST$path?toon_data=${URLEncoder.encode(td, "UTF-8")}&toon_s=$ts"

        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.setRequestProperty("user-agent", "Dalvik/2.1.0 (Linux; U; Android 13; Pixel 6)")
        conn.setRequestProperty("toon-network-state", "true")
        conn.setRequestProperty("accept-encoding", "identity")
        if (!cookie.isNullOrEmpty()) conn.setRequestProperty("cookie", cookie)
        if (body != null) {
            conn.doOutput = true
            conn.requestMethod = "POST"
            conn.setRequestProperty("content-type", contentType ?: "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        } else {
            conn.requestMethod = "GET"
        }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        val setCookie = conn.getHeaderField("set-cookie")
        conn.disconnect()
        return MtResp(code, text, setCookie)
    }

    /** POST a raw byte body (e.g. multipart upload) with the same signed common params in the
     *  toon_data URL as [call]. The body bytes are sent verbatim under the given content type. */
    fun callBytes(
        path: String,
        extra: Map<String, String>,
        body: ByteArray,
        contentType: String
    ): MtResp {
        val ts = System.currentTimeMillis() / 1000
        val params = common()
        params.putAll(extra)
        params["sign"] = makeSign(params, path)
        val td = toonData(JSONObject(params as Map<*, *>).toString(), ts)
        val url = "$HOST$path?toon_data=${URLEncoder.encode(td, "UTF-8")}&toon_s=$ts"

        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("user-agent", "Dalvik/2.1.0 (Linux; U; Android 13; Pixel 6)")
        conn.setRequestProperty("toon-network-state", "true")
        conn.setRequestProperty("accept-encoding", "identity")
        conn.setRequestProperty("content-type", contentType)
        conn.outputStream.use { it.write(body) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        return MtResp(code, text, null)
    }

    /** Encrypted POST: signed common params go in the toon_data URL, the inner params are
     *  toon_data-encrypted in the body with X-Encryption on. Mirrors the toolkit's callEncrypted. */
    fun callEncrypted(path: String, inner: Map<String, String>, token: String?): MtResp {
        val ts = System.currentTimeMillis() / 1000
        val outer = common()
        if (!token.isNullOrEmpty()) outer["_token"] = token
        outer["sign"] = makeSign(outer, path)
        val outerTd = toonData(JSONObject(outer as Map<*, *>).toString(), ts)
        val url = "$HOST$path?toon_data=${URLEncoder.encode(outerTd, "UTF-8")}&toon_s=$ts"
        val innerTd = toonData(JSONObject(inner).toString(), ts)
        val body = "s=$ts&data=${uriEncode(innerTd)}"

        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("user-agent", "Dalvik/2.1.0 (Linux; U; Android 13; Pixel 6)")
        conn.setRequestProperty("toon-network-state", "true")
        conn.setRequestProperty("accept-encoding", "identity")
        conn.setRequestProperty("content-type", "application/x-www-form-urlencoded")
        conn.setRequestProperty("X-Encryption", "on")
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        return MtResp(code, text, null)
    }
}
