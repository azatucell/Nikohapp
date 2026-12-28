package uz.nikohapp

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.IOException

internal fun obj(vararg pairs: Pair<String, Any?>): JSONObject = JSONObject().apply { pairs.forEach { put(it.first, it.second ?: JSONObject.NULL) } }
internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
internal class ApiError(val status: Int, text: String): IOException(text)
internal class Backend(private val base: String, private val key: String) {
    var session: JSONObject? = null
    fun request(path: String, method: String = "GET", body: JSONObject? = null, auth: Boolean = true, prefer: String? = null): String {
        val c = URL(base + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = 20000
            c.setRequestProperty("apikey",key); c.setRequestProperty("Accept","application/json")
            if(auth) session?.optString("access_token")?.takeIf { it.isNotBlank() }?.let { c.setRequestProperty("Authorization","Bearer $it") }
            if(prefer!=null)c.setRequestProperty("Prefer",prefer)
            if(body!=null){c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }}
            val code=c.responseCode
            val text=(if(code in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if(code !in 200..299){
                val err=runCatching { JSONObject(text) }.getOrNull()
                throw ApiError(code,err?.optString("msg")?.takeIf { it.isNotBlank() } ?: err?.optString("message")?.takeIf { it.isNotBlank() } ?: "Server: HTTP $code")
            }
            return text
        } finally { c.disconnect() }
    }
    fun rows(query:String):List<JSONObject> = JSONArray(request("/rest/v1/$query")).objects()
    fun mutate(query:String, method:String, value:JSONObject?=null, prefer:String?=null) { request("/rest/v1/$query",method,value,true,prefer) }
    fun authenticate(email:String,password:String,signup:Boolean):JSONObject {
        return JSONObject(request(if(signup)"/auth/v1/signup" else "/auth/v1/token?grant_type=password","POST",obj("email" to email,"password" to password),false))
    }
    fun refreshIfNeeded():Boolean {
        val current=session?:return false
        if(current.optLong("expires_at",0)>System.currentTimeMillis()/1000+90)return false
        session=JSONObject(request("/auth/v1/token?grant_type=refresh_token","POST",obj("refresh_token" to current.getString("refresh_token")),false))
        return true
    }
}
