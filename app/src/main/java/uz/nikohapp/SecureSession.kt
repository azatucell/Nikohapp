package uz.nikohapp
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

internal class SecureSession(context:Context){
    private val prefs=context.getSharedPreferences("nikoh-secure",Context.MODE_PRIVATE)
    private val name="nikoh_session_v2"
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (store.getKey(name,null) as? SecretKey)?.let{return it}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(name,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun save(value:JSONObject?):Boolean=runCatching{
        if(value==null){clear();return@runCatching true}
        val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key())
        val enc=cipher.doFinal(value.toString().toByteArray(Charsets.UTF_8))
        prefs.edit().putString("session",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(enc,Base64.NO_WRAP)).commit()
    }.getOrDefault(false)
    fun load():JSONObject?=runCatching{
        val data=prefs.getString("session",null)?.split(":")?:return@runCatching null
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(data[0],Base64.NO_WRAP)))
        JSONObject(String(cipher.doFinal(Base64.decode(data[1],Base64.NO_WRAP)),Charsets.UTF_8))
    }.getOrNull()
    fun clear(){prefs.edit().remove("session").apply()}
}
