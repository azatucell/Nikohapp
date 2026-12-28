package uz.nikohapp

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.IOException
import java.util.Locale

internal fun obj(vararg pairs: Pair<String, Any?>): JSONObject = JSONObject().apply { pairs.forEach { put(it.first, it.second ?: JSONObject.NULL) } }
internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
internal class ApiError(val status: Int, text: String): IOException(text)
internal class Backend(private val base: String, private val key: String, private val anonJwt:String) {
    var session: JSONObject? = null
    fun request(path: String, method: String = "GET", body: JSONObject? = null, auth: Boolean = true, prefer: String? = null, bearer:String?=null): String {
        val c = URL(base + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = 20000
            c.setRequestProperty("apikey",if(bearer==anonJwt)anonJwt else key); c.setRequestProperty("Accept","application/json")
            (bearer ?: if(auth)session?.optString("access_token") else null)?.takeIf{it.isNotBlank()}?.let{c.setRequestProperty("Authorization","Bearer $it")}
            if(prefer!=null)c.setRequestProperty("Prefer",prefer)
            if(body!=null){c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }}
            val code=c.responseCode
            val text=(if(code in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if(code !in 200..299){
                val err=runCatching { JSONObject(text) }.getOrNull()
                throw ApiError(code,err?.optString("msg")?.takeIf { it.isNotBlank() } ?: err?.optString("message")?.takeIf { it.isNotBlank() } ?: err?.optString("error")?.takeIf{it.isNotBlank()} ?: "HTTP $code")
            }
            return text
        } finally { c.disconnect() }
    }
    fun rows(query:String):List<JSONObject> = JSONArray(request("/rest/v1/$query")).objects()
    fun mutate(query:String, method:String, value:JSONObject?=null, prefer:String?=null) { request("/rest/v1/$query",method,value,true,prefer) }
    fun loginEmail(login:String):String=login.trim().lowercase(Locale.ROOT).let{if("@" in it)it else "$it@accounts.nikohapp.invalid"}
    fun authenticate(login:String,password:String,signup:Boolean):JSONObject {
        return JSONObject(request(if(signup)"/auth/v1/signup" else "/auth/v1/token?grant_type=password","POST",obj("email" to loginEmail(login),"password" to password),false))
    }
    fun account(action:String,login:String,password:String,code:String=""):JSONObject=JSONObject(request("/functions/v1/nikoh-account","POST",obj("action" to action,"login" to login.trim().lowercase(Locale.ROOT),"password" to password,"code" to code),false,bearer=anonJwt))
    fun recoverEmail(email:String,challenge:String){
        request("/auth/v1/recover?redirect_to="+URLEncoder.encode("nikohapp://auth/recovery","UTF-8"),"POST",obj("email" to email,"code_challenge" to challenge,"code_challenge_method" to "s256"),false)
    }
    fun exchangeRecovery(code:String,verifier:String)=JSONObject(request("/auth/v1/token?grant_type=pkce","POST",obj("auth_code" to code,"code_verifier" to verifier),false))
    fun updatePassword(password:String){request("/auth/v1/user","PUT",obj("password" to password))}
    fun refreshIfNeeded():Boolean {
        val current=session?:return false
        if(current.optLong("expires_at",0)>System.currentTimeMillis()/1000+90)return false
        session=JSONObject(request("/auth/v1/token?grant_type=refresh_token","POST",obj("refresh_token" to current.getString("refresh_token")),false))
        return true
    }
}
