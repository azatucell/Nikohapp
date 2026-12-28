package uz.nikohapp

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

internal class AppUpdater(private val activity:Activity) {
    companion object { const val PERMISSION_REQUEST=402; const val INSTALL_REQUEST=403 }
    private val executor=Executors.newSingleThreadExecutor()
    private val pm=activity.packageManager
    private val pkg=activity.packageName
    private val prefix="https://github.com/azatucell/Nikohapp/releases/download/"
    private var pending:File?=null
    private var checking=false
    private var closed=false
    private fun version(p:PackageInfo):Long=if(Build.VERSION.SDK_INT>=28)p.longVersionCode else p.versionCode.toLong()
    private fun flags()=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    private fun signer(p:PackageInfo):Set<String> {
        val s=if(Build.VERSION.SDK_INT>=28)p.signingInfo?.apkContentsSigners else p.signatures
        return s.orEmpty().map{sha(it.toByteArray())}.toSet()
    }
    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    private fun installed()=pm.getPackageInfo(pkg,flags())
    fun installedName()=runCatching{installed().versionName.orEmpty()}.getOrDefault("1.1")
    private fun toast(s:String){Toast.makeText(activity,s,Toast.LENGTH_LONG).show()}
    private fun connection(address:String):HttpURLConnection=(URL(address).openConnection() as HttpURLConnection).apply{
        connectTimeout=15000;readTimeout=30000;instanceFollowRedirects=true;setRequestProperty("User-Agent","Nikohapp-Android");setRequestProperty("Accept","application/json")
    }
    private fun readJson(address:String):JSONObject {
        val c=connection(address)
        try{if(c.responseCode!=200)throw IllegalStateException("HTTP "+c.responseCode);val bytes=c.inputStream.use{it.readBytes()};if(bytes.size>1_000_000)throw IllegalStateException("Manifest too large");return JSONObject(bytes.toString(Charsets.UTF_8))}finally{c.disconnect()}
    }
    private data class Update(val name:String,val code:Long,val url:String,val hash:String)
    private fun latest():Update?{
        val release=readJson("https://api.github.com/repos/azatucell/Nikohapp/releases/latest")
        val assets=release.getJSONArray("assets").objects()
        val manifest=assets.firstOrNull{it.optString("name")=="update.json"}?.optString("browser_download_url")?:return null
        require(manifest.startsWith(prefix))
        val m=readJson(manifest)
        require(m.getString("packageName")==pkg)
        val code=m.getLong("versionCode");if(code<=version(installed()))return null
        val file=m.getString("file");val asset=assets.firstOrNull{it.optString("name")==file}?:throw IllegalStateException("APK not found")
        val address=asset.getString("browser_download_url");require(address.startsWith(prefix)&&file.endsWith(".apk"))
        val digest=m.getString("sha256").lowercase();require(digest.matches(Regex("[a-f0-9]{64}")))
        return Update(m.getString("versionName"),code,address,digest)
    }
    fun check(manual:Boolean){
        if(checking||closed)return;checking=true
        if(manual)toast("Yangilanish tekshirilmoqda…")
        executor.execute {
            val response=runCatching{latest()}
            activity.runOnUiThread {
                checking=false
                if(closed||activity.isFinishing)return@runOnUiThread
                response.fold({u->
                    if(u==null){if(manual)toast("Sizda eng yangi versiya o‘rnatilgan.")}
                    else AlertDialog.Builder(activity).setTitle("Yangi versiya mavjud")
                        .setMessage("Nikohapp "+u.name+"\nProfil va ma’lumotlaringiz saqlanadi.")
                        .setNegativeButton("Keyinroq",null).setPositiveButton("Hozir yangilash"){_,_->download(u)}.show()
                },{if(manual)toast("Yangilanishni tekshirib bo‘lmadi. Internetni tekshiring.")})
            }
        }
    }
    private fun download(u:Update){
        if(checking||closed)return;checking=true
        val dialog=ProgressDialog(activity).apply{setTitle("Nikohapp "+u.name);setMessage("Yuklanmoqda…");setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);max=100;setCancelable(false);show()}
        executor.execute {
            val dir=File(activity.cacheDir,"updates").apply{mkdirs()}
            val partial=File(dir,"nikoh-update.part")
            val output=File(dir,"nikoh-update.apk")
            val result=runCatching{
                val c=connection(u.url).apply{setRequestProperty("Accept","application/octet-stream")}
                val digest=MessageDigest.getInstance("SHA-256")
                try{
                    if(c.responseCode!=200)throw IllegalStateException("HTTP "+c.responseCode)
                    val total=c.contentLength.toLong()
                    require(total<=150L*1024*1024)
                    var count=0L
                    c.inputStream.use{input->partial.outputStream().use{out->
                        val buf=ByteArray(32768);while(true){val n=input.read(buf);if(n<0)break;count+=n;require(count<=150L*1024*1024);out.write(buf,0,n);digest.update(buf,0,n);if(total>0)activity.runOnUiThread{if(!closed)dialog.progress=(count*100/total).toInt().coerceIn(0,100)}}
                    }}
                }finally{c.disconnect()}
                val hash=digest.digest().joinToString(""){"%02x".format(it)}
                require(hash==u.hash){"Fayl nazorat summasi mos emas"}
                output.delete();require(partial.renameTo(output))
                val candidate=pm.getPackageArchiveInfo(output.absolutePath,flags())?:throw IllegalStateException("APK noto‘g‘ri")
                require(candidate.packageName==pkg&&version(candidate)==u.code&&version(candidate)>version(installed())){"Versiya yoki paket mos emas"}
                val actual=signer(candidate);require(actual.isNotEmpty()&&actual==signer(installed())){"Ilova imzosi mos emas"}
                output
            }
            partial.delete()
            activity.runOnUiThread{
                checking=false;runCatching{dialog.dismiss()};if(closed||activity.isFinishing)return@runOnUiThread
                result.fold({f->pending=f;install()},{ex->output.delete();toast("Yangilanmadi: "+(ex.message?:"xato"))})
            }
        }
    }
    private fun install(){
        val file=pending?:File(activity.cacheDir,"updates/nikoh-update.apk")
        if(!file.isFile){pending=null;toast("APK topilmadi. Qayta yuklang.");return}
        val candidate=runCatching{pm.getPackageArchiveInfo(file.absolutePath,flags())}.getOrNull()
        if(candidate==null||candidate.packageName!=pkg||version(candidate)<=version(installed())||signer(candidate).isEmpty()||signer(candidate)!=signer(installed())){
            pending=null;file.delete();toast("APK mos emas. Yangilanishni qayta yuklang.");return
        }
        pending=file
        if(Build.VERSION.SDK_INT>=26&&!pm.canRequestPackageInstalls()){
            AlertDialog.Builder(activity).setTitle("O‘rnatish ruxsati")
                .setMessage("Yangilanishni o‘rnatish uchun Nikohapp manbasiga ruxsat bering. So‘ng ilovaga qayting.")
                .setNegativeButton("Keyinroq",null).setPositiveButton("Sozlamalar"){_,_->
                    runCatching{activity.startActivityForResult(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$pkg")),PERMISSION_REQUEST)}.onFailure{toast("Ruxsat sozlamasini ochib bo‘lmadi.")}
                }.show();return
        }
        runCatching {
            val uri=FileProvider.getUriForFile(activity,"$pkg.updates",file)
            val intent=Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
                .putExtra(Intent.EXTRA_RETURN_RESULT,true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData=android.content.ClipData.newRawUri("Nikohapp APK",uri)
            activity.startActivityForResult(intent,INSTALL_REQUEST)
        }.onFailure{
            runCatching {
                val uri=FileProvider.getUriForFile(activity,"$pkg.updates",file)
                activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }.onFailure{toast("APK o‘rnatuvchisini ochib bo‘lmadi.")}
        }
    }
    fun resumeInstall(){if(Build.VERSION.SDK_INT<26||pm.canRequestPackageInstalls())install() else toast("O‘rnatish ruxsati berilmadi.")}
    fun installResult(resultCode:Int){
        if(resultCode==Activity.RESULT_OK){pending?.delete();pending=null;toast("Yangilanish o‘rnatildi.")}
        else if(resultCode!=Activity.RESULT_CANCELED)toast("Android APK’ni o‘rnatmadi. Xotira va o‘rnatish ruxsatini tekshiring.")
    }
    fun close(){closed=true;executor.shutdownNow()}
}
