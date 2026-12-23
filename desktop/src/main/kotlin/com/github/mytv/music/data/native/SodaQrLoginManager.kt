package com.github.mytv.music.data.native

import kotlinx.serialization.json.*
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class SodaQrCreated(val sessionId: String, val scanUrl: String)
data class SodaQrStatus(val status: String, val message: String, val cookie: String = "")

/**
 * Soda passport QR flow. Uses one stable device identity and preserves cookies
 * between create/check requests; the QR payload is the original qrcode_index_url.
 */
class SodaQrLoginManager {
    private data class Session(
        val token: String,
        val deviceId: String,
        val installId: String,
        val msToken: String,
        val createdAt: Long,
        var cookie: String = "",
        var lastPoll: Long = 0,
        var isFrontier: Boolean = false,
    )
    private val sessions = ConcurrentHashMap<String, Session>()
    private val identityFile = java.nio.file.Paths.get(System.getProperty("user.home"), ".mymusic", "soda-login-device.json")

    suspend fun create(): SodaQrCreated {
        val (device, install) = identity()
        val msToken = randomMsToken()
        val base = commonParams(device, install, msToken)
        val url = "https://api.qishui.com/passport/web/get_qrcode/?"+query(base + mapOf(
            "next" to "https://api.qishui.com", "need_logo" to "false",
            "need_short_url" to "false", "is_new_login" to "1"
        ))
        val response = NativeHttp.getResponse(url, headers = mapOf("Accept" to "application/json, text/javascript"), userAgent = "LunaPC/3.0.0(290101097)")
        val root = NativeHttp.json.parseToJsonElement(response.body).jsonObject
        val data = root["data"] as? JsonObject ?: error("汽水二维码响应缺少 data")
        val token = data.str("token")
        require(root.str("message") == "success" && token.isNotBlank()) { data.str("description").ifBlank { "汽水二维码生成失败" } }
        val scanUrl = data.str("qrcode_index_url")
        require(scanUrl.startsWith("http") && scanUrl.substringAfter("?", "").contains("token=")) { "汽水没有返回有效扫码地址" }
        val id = UUID.randomUUID().toString()
        sessions[id] = Session(token, device, install, msToken, System.currentTimeMillis(),
            response.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" },
            isFrontier = data["is_frontier"]?.jsonPrimitive?.booleanOrNull ?: false)
        return SodaQrCreated(id, scanUrl)
    }

    suspend fun check(sessionId: String): SodaQrStatus {
        val s = sessions[sessionId] ?: return SodaQrStatus("failed", "登录会话不存在，请重新生成二维码")
        val now = System.currentTimeMillis()
        if (now - s.createdAt > 240_000L) { sessions.remove(sessionId); return SodaQrStatus("expired", "二维码已过期，请重新生成") }
        if (now - s.lastPoll < 2500L) return SodaQrStatus("waiting", "等待扫码…")
        s.lastPoll = now
        val params = commonParams(s.deviceId, s.installId, s.msToken) + mapOf(
            "need_logo" to "false", "need_short_url" to "false",
            "is_frontier" to s.isFrontier.toString(), "token" to s.token,
            "is_new_login" to "1", "next" to "https://api.qishui.com"
        )
        val body = query(params)
        val url = "https://api.qishui.com/passport/web/check_qrconnect/?"+query(commonParams(s.deviceId,s.installId,s.msToken))
        val response = NativeHttp.postForm(url, body = emptyMap(), headers = mapOf(
            "Accept" to "application/json, text/javascript",
            "Content-Type" to "application/x-www-form-urlencoded"
        ), cookie = s.cookie, userAgent = "LunaPC/3.0.0(290101097)")
        val root = NativeHttp.json.parseToJsonElement(response.body).jsonObject
        val data = root["data"] as? JsonObject ?: JsonObject(emptyMap())
        val errorCode = data["error_code"]?.jsonPrimitive?.longOrNull ?: 0L
        val status = data["status"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
        val newCookies = response.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        s.cookie = mergeCookies(s.cookie, newCookies)
        val confirmed = status in setOf("3","confirmed","success") ||
            data["logged_in"]?.jsonPrimitive?.booleanOrNull == true || data["session_cookie"] != null
        if (confirmed) {
            val embedded = data.str("session_cookie").ifBlank { data.str("cookie") }
            s.cookie = mergeCookies(s.cookie, embedded)
            if (hasLoginCookie(s.cookie)) {
                sessions.remove(sessionId)
                return SodaQrStatus("success", "汽水登录成功", s.cookie)
            }
            val redirect = data.str("redirect_url")
            if (redirect.isNotBlank()) {
                val redirected = NativeHttp.getResponse(redirect, cookie = s.cookie, userAgent = "LunaPC/3.0.0(290101097)")
                s.cookie = mergeCookies(s.cookie, redirected.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
                if (hasLoginCookie(s.cookie)) {
                    sessions.remove(sessionId)
                    return SodaQrStatus("success", "汽水登录成功", s.cookie)
                }
            }
            return SodaQrStatus("failed", "扫码已确认，但未能取得完整登录 Cookie")
        }
        if (errorCode == 2L || status in setOf("expired","expire","timeout")) {
            sessions.remove(sessionId); return SodaQrStatus("expired", "二维码已过期，请重新生成")
        }
        if (errorCode == 7L) return SodaQrStatus("waiting", "汽水正在确认登录，请稍候…")
        if (errorCode != 0L) return SodaQrStatus("failed", data.str("description").ifBlank { "汽水扫码失败（$errorCode）" })
        if (status in setOf("scanned","2")) return SodaQrStatus("scanned", "已扫码，请在手机上确认")
        return SodaQrStatus("waiting", "等待扫码")
    }

    fun cancel(sessionId: String) { sessions.remove(sessionId) }

    private fun identity(): Pair<String,String> {
        runCatching {
            if (java.nio.file.Files.isRegularFile(identityFile)) {
                val o = Json.parseToJsonElement(java.nio.file.Files.readString(identityFile)).jsonObject
                val d=o.str("device_id"); val i=o.str("install_id")
                if (d.length==16 && i.length==15) return d to i
            }
        }
        val d=digits(16); val i=digits(15)
        runCatching { java.nio.file.Files.createDirectories(identityFile.parent); java.nio.file.Files.writeString(identityFile, buildJsonObject { put("device_id",d); put("install_id",i) }.toString()) }
        return d to i
    }
    private fun digits(n:Int)=buildString { append(('1'+(0..7).random())); repeat(n-1){append(('0'+(0..9).random()))} }
    private fun randomMsToken():String { val b=ByteArray(88); java.security.SecureRandom().nextBytes(b); return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b)+"==" }
    private fun commonParams(d:String,i:String,m:String)=mapOf(
        "passport_jssdk_version" to "2.4.13","passport_jssdk_type" to "normal","is_from_ttaccountsdk" to "1",
        "aid" to "386088","language" to "zh","account_sdk_source" to "web","p_js_v" to "2.4.13",
        "p_js_t" to "pro","p_zt" to "3.3.5","p_ver" to "1.0.29","request_host" to "app://resources",
        "p_bd" to "1.0.0.41","is_new_login" to "1","is_from_iesaccountsaas" to "1","device_platform" to "PC",
        "version_code" to "3.5.2","account_sdk_source_info" to "00","biz_trace_id" to UUID.randomUUID().toString().replace("-","").take(16),
        "device_id" to d,"install_id" to i,"did" to d,"iid" to i,"msToken" to m
    )
    private fun query(values:Map<String,String>)=values.toSortedMap().entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
    private fun enc(v:String)=URLEncoder.encode(v,"UTF-8")
    private fun mergeCookies(a:String,b:String):String {
        val map=linkedMapOf<String,String>()
        (a+"; "+b).split(';').forEach { part -> val k=part.substringBefore('=').trim(); val v=part.substringAfter('=',"").trim(); if(k.isNotBlank()&&v.isNotBlank()) map[k]=v }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }
    private fun hasLoginCookie(c:String)=c.split(';').any { it.trim().substringBefore('=') in setOf("sessionid","sessionid_ss","sid_guard","sid_tt") && it.substringAfter('=',"").isNotBlank() }
    private fun JsonObject.str(k:String)=this[k]?.jsonPrimitive?.contentOrNull.orEmpty()
}
