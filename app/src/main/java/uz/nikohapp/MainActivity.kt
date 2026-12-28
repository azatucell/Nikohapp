package uz.nikohapp

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val bg=Color.rgb(248,245,237)
    private val ink=Color.rgb(21,60,53)
    private val green=Color.rgb(25,74,64)
    private val muted=Color.rgb(99,116,106)
    private val gold=Color.rgb(196,164,109)
    private val exec=Executors.newSingleThreadExecutor()
    private val handler=Handler(Looper.getMainLooper())
    private val pref by lazy { getSharedPreferences("nikoh-native", MODE_PRIVATE) }
    private lateinit var api: Backend
    private lateinit var words: JSONObject
    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var updater: AppUpdater
    private var lang="uz"
    private lateinit var secure:SecureSession
    private var remember=true
    private var resetSession:JSONObject?=null
    private var screen="home"
    private var me:JSONObject?=null
    private var isAdmin=false
    private var adminProfiles=listOf<JSONObject>()
    private var adminReports=listOf<JSONObject>()
    private var people=mutableListOf<JSONObject>()
    private var likes=mutableListOf<JSONObject>()
    private var blocks=mutableSetOf<String>()
    private var messages=mutableListOf<JSONObject>()
    private var skipped=mutableSetOf<String>()
    private var minAge=18
    private var maxAge=100
    private var query=""
    private var region=""
    private var currentChat=""
    private var pendingPhoto=""
    private var photoLabel: TextView?=null
    private var busy=false
    private var destroyed=false

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        // Render a native screen before any authentication or network request.
        lang=pref.getString("lang","uz") ?: "uz"
        words=runCatching { JSONObject(assets.open("strings.json").bufferedReader().use { it.readText() }) }.getOrDefault(JSONObject())
        val conf=JSONObject(assets.open("backend.json").bufferedReader().use { it.readText() })
        api=Backend(conf.getString("url"),conf.getString("key"),conf.getString("anon_jwt"))
        secure=SecureSession(this)
        remember=pref.getBoolean("remember",true)
        api.session=secure.load()
        if(api.session==null&&pref.getString("mode","")=="real"&&remember){
            api.session=runCatching{JSONObject(pref.getString("session","")?:"")}.getOrNull()
            if(api.session!=null)secure.save(api.session)
        }
        pref.edit().remove("session").remove("mode").remove("demo").remove("reports").apply()
        updater=AppUpdater(this)
        showHome()
        if(intent?.data?.scheme=="nikohapp")handleRecovery(intent)
        else if(api.session!=null)restoreSession()
        handler.postDelayed({ if(!destroyed) updater.check(false) },1800)
        handler.postDelayed(poll,15000)
    }
    private val poll=object:Runnable { override fun run() {
        if(!destroyed && api.session!=null && me!=null && !busy && hasWindowFocus() && (screen=="chat"||screen=="matches"||screen=="notifications")) {
            work({refreshData()}, { render() }, {}, false)
        }
        if(!destroyed)handler.postDelayed(this,15000)
    }}
    private fun t(key:String):String=words.optJSONObject(lang)?.optString(key)?.takeIf{it.isNotEmpty()} ?: words.optJSONObject("uz")?.optString(key)?.takeIf{it.isNotEmpty()} ?: key
    private fun dp(x:Int)=(x*resources.displayMetrics.density+.5f).toInt()
    private fun shape(color:Int,r:Int=16,stroke:Int?=null)=GradientDrawable().apply { setColor(color);cornerRadius=dp(r).toFloat();stroke?.let{setStroke(dp(1),it)} }
    private fun col()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun row()=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    private fun add(parent:LinearLayout,v:View,top:Int=8,width:Int=LinearLayout.LayoutParams.MATCH_PARENT,height:Int=LinearLayout.LayoutParams.WRAP_CONTENT){
        parent.addView(v,LinearLayout.LayoutParams(width,height).apply{topMargin=dp(top)})
    }
    private fun text(value:String,size:Int=16,color:Int=ink,bold:Boolean=false)=TextView(this).apply{
        text=value;textSize=size.toFloat();setTextColor(color);setLineSpacing(dp(3).toFloat(),1f)
        if(bold)setTypeface(Typeface.DEFAULT,Typeface.BOLD)
    }
    private fun title(value:String,size:Int=31)=text(value,size,ink,true).apply{typeface=Typeface.create("serif",Typeface.BOLD)}
    private fun button(label:String,primary:Boolean=true,click:()->Unit)=Button(this).apply{
        text=label;isAllCaps=false;textSize=15f;minHeight=dp(48);minimumHeight=dp(48);setTextColor(if(primary)Color.WHITE else green)
        background=shape(if(primary)green else Color.WHITE,14,if(primary)null else Color.rgb(218,223,210))
        setPadding(dp(12),dp(8),dp(12),dp(8));setOnClickListener{click()}
    }
    private fun btn(label:String,primary:Boolean=true,click:()->Unit){add(body,button(label,primary,click),12)}
    private fun info(label:String){add(body,text(label,14,muted),10)}
    private fun gap(height:Int=12){add(body,View(this),0,LinearLayout.LayoutParams.MATCH_PARENT,dp(height))}
    private fun page(name:String,nav:Boolean=true){
        screen=name;root=col().apply{setBackgroundColor(bg)}
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->
            val i=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(i.left,i.top,i.right,i.bottom);insets
        }
        ViewCompat.requestApplyInsets(root)
        val header=row().apply {setPadding(dp(20),dp(12),dp(20),dp(4))}
        header.addView(title("nikoh.",29),LinearLayout.LayoutParams(0,-2,1f))
        if(me!=null)header.addView(button(t("notifications"),false){openPage("notifications")}.apply{
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_bell,0,0,0);textSize=11f
        },LinearLayout.LayoutParams(-2,-2))
        root.addView(header)
        val scroll=ScrollView(this).apply{isFillViewport=true;clipToPadding=false}
        body=col().apply{setPadding(dp(20),dp(12),dp(20),dp(20))}
        scroll.addView(body)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        if(nav&&me!=null){
            val n=row().apply{setPadding(dp(5),dp(5),dp(5),dp(5));setBackgroundColor(Color.WHITE)}
            listOf("discover","matches","chat","profile").forEach { p ->
                val b=button(t(p),p==name){openPage(p)}
                val icon=when(p){"discover"->R.drawable.ic_search;"matches"->R.drawable.ic_heart;"chat"->R.drawable.ic_chat;else->R.drawable.ic_person}
                val drawable=getDrawable(icon)?.mutate()
                drawable?.setTint(if(p==name)Color.WHITE else green)
                b.setCompoundDrawablesWithIntrinsicBounds(null,drawable,null,null);b.compoundDrawablePadding=dp(2)
                b.textSize=12f;n.addView(b,LinearLayout.LayoutParams(0,dp(62),1f).apply{marginStart=dp(2);marginEnd=dp(2)})
            }
            root.addView(n)
        }
    }
    private fun toast(msg:String){Toast.makeText(this,msg,Toast.LENGTH_LONG).show()}
    private fun chooseLanguage(){
        val names=arrayOf("O‘zbek","Qaraqalpaq","Русский");val codes=arrayOf("uz","kaa","ru")
        AlertDialog.Builder(this).setTitle(t("language")).setSingleChoiceItems(names,codes.indexOf(lang)){dialog,i->lang=codes[i];pref.edit().putString("lang",lang).apply();dialog.dismiss();render()}.setNegativeButton(t("back"),null).show()
    }
    private fun showHome(){
        page("home",false)
        val hero=col().apply{background=shape(green,24);gravity=Gravity.CENTER;setPadding(dp(20),dp(28),dp(20),dp(28))}
        add(hero,text("♡",78,Color.rgb(238,211,160),true).apply{gravity=Gravity.CENTER},0)
        add(hero,text("nikoh.",25,Color.WHITE,true).apply{gravity=Gravity.CENTER},0)
        add(body,hero,4,-1,dp(180));add(body,title(t("welcome")),22);info(t("intro"));gap(12)
        if(api.session!=null)btn(t("continueSession")){restoreSession()}
        btn(t("login")){showAuth(false)};btn(t("signup"),false){showAuth(true)}
        btn(t("forgot"),false){showRecovery()}
        btn(t("language"),false){chooseLanguage()};info(t("adult"))
        btn("Yangilanishni tekshirish",false){updater.check(true)}
    }
    private fun input(label:String,value:String="",type:Int=InputType.TYPE_CLASS_TEXT,lines:Int=1):EditText{
        add(body,text(label,13,muted,true),12)
        return EditText(this).apply{setSingleLine(lines==1);minLines=lines;inputType=type;setText(value);textSize=16f;setTextColor(ink);setPadding(dp(12),dp(10),dp(12),dp(10));background=shape(Color.WHITE,12,Color.rgb(218,223,210));add(body,this,4,-1,-2)}
    }
    private fun showAuth(signup:Boolean){
        page(if(signup)"signup" else "login",false);add(body,title(t(if(signup)"signup" else "login")))
        if(signup)info(t("usernameHint"))
        val login=input(t(if(signup)"username" else "loginId"),if(signup)"" else pref.getString("last_login","").orEmpty(),InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val pass=input(t("password"),type=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        if(android.os.Build.VERSION.SDK_INT>=26){login.setAutofillHints(View.AUTOFILL_HINT_USERNAME);pass.setAutofillHints(View.AUTOFILL_HINT_PASSWORD)}
        val show=CheckBox(this).apply{text=t("showPassword");setTextColor(ink);setOnCheckedChangeListener{_,on->pass.transformationMethod=if(on)null else android.text.method.PasswordTransformationMethod.getInstance();pass.setSelection(pass.length())}}
        add(body,show,5)
        val keep=CheckBox(this).apply{text=t("remember");isChecked=remember;setTextColor(ink)};add(body,keep,5)
        val agree=CheckBox(this).apply{text=t("confirmAdult");setTextColor(ink)}
        if(signup)add(body,agree,10)
        btn(t(if(signup)"signup" else "login")){
            val e=login.text.toString().trim();val pw=pass.text.toString()
            if(e.isBlank()||pw.length !in 8..128||(signup&&(!agree.isChecked||!e.matches(Regex("[A-Za-z0-9_.]{3,32}"))))){toast(t("invalid"));return@btn}
            var recovery=""
            remember=keep.isChecked;pref.edit().putBoolean("remember",remember).apply()
            work({
                if(signup)recovery=api.account("register",e,pw).getString("recovery_code")
                if(recovery.isNotBlank())return@work
                val session=api.authenticate(e,pw,false)
                require(session.optString("access_token").isNotBlank()){t("authFail")}
                me=null;people.clear();likes.clear();blocks.clear();messages.clear();skipped.clear();api.session=session
                if(remember)pref.edit().putString("last_login",e).apply() else pref.edit().remove("last_login").apply()
                saveSession();refreshData()
            },{
                if(recovery.isNotBlank()){
                    pref.edit().putString("last_login",e).apply()
                    showRecoveryCode(recovery){showAuth(false)}
                }else if(isAdmin)showAdmin() else if(me==null)showEdit() else showDiscover()
            },{ex->toast(authError(ex));if(api.session!=null)showHome()})
        }
        if(!signup)btn(t("forgot"),false){showRecovery()}
        if(signup)btn(t("emailSignup"),false){showEmailSignup()}
        btn(t("back"),false){showHome()}
    }
    private fun authError(ex:Throwable):String=if(ex is ApiError)when(ex.status){429->t("rateLimit");400,401,403->t("authFail") + " · " + (ex.message?: "");else->t("offline")}else ex.message?:t("offline")
    private fun saveSession(){if(remember){if(!secure.save(api.session))handler.post{toast(t("sessionError"))}}else secure.clear()}
    private fun restoreSession(){
        if(api.session==null){showAuth(false);return}
        work({refreshData()},{if(isAdmin)showAdmin() else if(me==null)showEdit() else showDiscover()},{ex->
            if(ex is ApiError&&ex.status in listOf(400,401,403)){signOutLocal();showAuth(false);toast(t("authFail"))}
            else{showHome();toast(t("offline"))}
        })
    }
    private fun showRecoveryCode(code:String,next:()->Unit){
        page("recoveryCode",false);add(body,title(t("recoveryCode")));info(t("codeWarning"))
        val value=text(code.chunked(8).joinToString("-"),20,green,true).apply{setTextIsSelectable(true);setPadding(dp(12),dp(16),dp(12),dp(16));background=shape(Color.WHITE,14)}
        add(body,value,14);val ack=CheckBox(this).apply{text=t("codeSaved");setTextColor(ink)};add(body,ack,12)
        btn(t("continueLabel")){if(!ack.isChecked)toast(t("codeWarning")) else next()}
    }
    private fun showRecovery(){
        page("recovery",false);add(body,title(t("forgot")));info(t("recoveryHint"))
        val login=input(t("loginId"),pref.getString("last_login","").orEmpty())
        val code=input(t("recoveryCode"))
        val pw=input(t("newPassword"),type=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val repeat=input(t("repeatPassword"),type=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        btn(t("resetPassword")){
            val e=login.text.toString().trim();val c=code.text.toString();val p=pw.text.toString()
            if(e.isBlank()||c.replace("-","").trim().length!=48||p.length !in 8..128||p!=repeat.text.toString()){toast(t("invalid"));return@btn}
            var next=""
            work({next=api.account("reset",e,p,c).getString("recovery_code")},{signOutLocal();pref.edit().putString("last_login",e).apply();showRecoveryCode(next){showAuth(false)}},{toast(authError(it))})
        }
        btn(t("emailRecovery"),false){showEmailRecovery()};btn(t("back"),false){showAuth(false)}
    }
    private fun showEmailSignup(){
        page("emailSignup",false);add(body,title(t("emailSignup")));info(t("emailLimit"))
        val email=input(t("email"),type=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val pass=input(t("password"),type=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val agree=CheckBox(this).apply{text=t("confirmAdult");setTextColor(ink)};add(body,agree,10)
        btn(t("signup")){
            val e=email.text.toString().trim();val p=pass.text.toString()
            if(!android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()||p.length !in 8..128||!agree.isChecked){toast(t("invalid"));return@btn}
            work({val response=api.authenticate(e,p,true);if(response.optString("access_token").isNotBlank()){api.session=response;saveSession();refreshData()}},{pref.edit().putString("last_login",e).apply();if(api.session!=null){if(isAdmin)showAdmin() else if(me==null)showEdit() else showDiscover()}else{toast(t("checkEmail"));showAuth(false)}},{toast(authError(it))})
        };btn(t("back"),false){showAuth(true)}
    }
    private fun showEmailRecovery(){
        page("emailRecovery",false);add(body,title(t("emailRecovery")));info(t("emailLimit"))
        val email=input(t("email"),pref.getString("last_login","").orEmpty().takeIf{it.contains("@")}.orEmpty())
        btn(t("send")){
            val e=email.text.toString().trim();if(!android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()){toast(t("invalid"));return@btn}
            val bytes=ByteArray(32).also{java.security.SecureRandom().nextBytes(it)}
            val verifier=Base64.encodeToString(bytes,Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val challenge=Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            pref.edit().putString("recovery_verifier",verifier).apply()
            work({api.recoverEmail(e,challenge)},{toast(t("emailSent"))},{toast(authError(it))})
        };btn(t("back"),false){showRecovery()}
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);handleRecovery(intent)}
    private fun handleRecovery(intent:Intent?){
        val uri=intent?.data?:return
        if(uri.scheme!="nikohapp"||uri.host!="auth"||uri.path!="/recovery")return
        val code=uri.getQueryParameter("code")?:return
        val verifier=pref.getString("recovery_verifier",null)?:return
        work({resetSession=api.exchangeRecovery(code,verifier)},{pref.edit().remove("recovery_verifier").apply();showEmailNewPassword()},{toast(authError(it))})
    }
    private fun showEmailNewPassword(){
        page("emailNewPassword",false);add(body,title(t("newPassword")))
        val pw=input(t("newPassword"),type=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val repeat=input(t("repeatPassword"),type=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        btn(t("resetPassword")){val p=pw.text.toString()
            if(p.length !in 8..128||p!=repeat.text.toString()){toast(t("invalid"));return@btn}
            work({api.session=resetSession?:throw IllegalStateException(t("authFail"));api.updatePassword(p)},{resetSession=null;signOutLocal();toast(t("saved"));showAuth(false)},{api.session=null;toast(authError(it))})
        }
    }
    private fun openPage(name:String){
        if(api.session==null){showAuth(false);return}
        work({refreshData()},{if(isAdmin)showAdmin() else if(me==null)showEdit() else when(name){"discover"->showDiscover();"matches"->showMatches(false);"chat"->showMatches(true);"notifications"->showNotifications();else->showProfile()}},{toast(authError(it))})
    }
    private fun refreshData(){
        if(api.refreshIfNeeded())saveSession()
        val id=api.session?.optJSONObject("user")?.optString("id") ?: throw IllegalStateException(t("authFail"))
        isAdmin=api.rows("nikoh_admins?select=user_id&limit=1").isNotEmpty()
        if(isAdmin){
            me=null;people.clear();likes.clear();blocks.clear();messages.clear()
            adminProfiles=api.rows("profiles?select=id,name,age,city&order=created_at.desc&limit=200")
            adminReports=api.rows("reports?select=id,reporter,reported,reason,status,created_at&order=created_at.desc&limit=200")
            return
        }
        adminProfiles=emptyList();adminReports=emptyList()
        val current=api.rows("profiles?id=eq.$id&select=*").firstOrNull()
        if(current==null){me=null;people.clear();likes.clear();blocks.clear();messages.clear();return}
        val nextPeople=api.rows("profiles?select=*&id=neq.$id&limit=200").toMutableList()
        val nextLikes=api.rows("likes?select=*&limit=5000").toMutableList()
        val nextBlocks=api.rows("blocks?select=*&blocker=eq.$id&limit=5000").map{it.getString("blocked")}.toMutableSet()
        val nextMessages=api.rows("messages?select=*&order=created_at.desc&limit=250").reversed().toMutableList()
        me=current;people=nextPeople;likes=nextLikes;blocks=nextBlocks;messages=nextMessages
    }
    private fun openAdminPage(name:String){
        if(api.session==null){showAuth(false);return}
        work({refreshData()},{
            if(!isAdmin){toast(t("authFail"));if(me==null)showEdit() else showDiscover()}
            else when(name){"adminUsers"->showAdminUsers();"adminReports"->showAdminReports();else->showAdmin()}
        },{toast(authError(it))})
    }
    private fun showAdmin(){
        if(!isAdmin){showHome();return}
        page("admin",false);add(body,title(t("adminTitle")));info(t("adminScope"))
        val pending=adminReports.count{it.optString("status")=="pending"}
        btn(t("adminProfiles")+" · "+adminProfiles.size){openAdminPage("adminUsers")}
        btn(t("adminReports")+" · "+pending,false){openAdminPage("adminReports")}
        info(t("adminLimit"))
        btn(t("refresh"),false){openAdminPage("admin")}
        btn(t("language"),false){chooseLanguage()}
        btn(t("logout"),false){signOutLocal();showHome()}
    }
    private fun showAdminUsers(){
        if(!isAdmin){showHome();return}
        page("adminUsers",false);add(body,title(t("adminProfiles")));info(t("adminLimit"))
        btn(t("back"),false){showAdmin()}
        if(adminProfiles.isEmpty())info(t("adminEmpty"))
        for(p in adminProfiles){
            val panel=col().apply{background=shape(Color.WHITE,14);setPadding(dp(14),dp(12),dp(14),dp(12))}
            add(panel,text(p.optString("name"),18,ink,true),0)
            add(panel,text(p.optInt("age").toString()+" · "+p.optString("city"),14,muted))
            add(body,panel,10)
        }
    }
    private fun showAdminReports(){
        if(!isAdmin){showHome();return}
        page("adminReports",false);add(body,title(t("adminReports")));info(t("adminLimit"))
        btn(t("back"),false){showAdmin()}
        if(adminReports.isEmpty())info(t("adminEmpty"))
        fun personLabel(id:String)=adminProfiles.firstOrNull{it.optString("id")==id}?.optString("name")?:id
        for(r in adminReports){
            val panel=col().apply{background=shape(Color.WHITE,14);setPadding(dp(14),dp(12),dp(14),dp(12))}
            add(panel,text("#"+r.optLong("id")+" · "+t("admin_"+r.optString("status")),17,ink,true),0)
            add(panel,text(t("adminReporter")+": "+personLabel(r.optString("reporter")),13,muted))
            add(panel,text(t("adminReported")+": "+personLabel(r.optString("reported")),13,muted))
            add(panel,text(r.optString("reason")))
            if(r.optString("status")=="pending"){
                add(panel,button(t("adminResolve")){reviewReport(r.optLong("id"),"resolved")})
                add(panel,button(t("adminDismiss"),false){reviewReport(r.optLong("id"),"dismissed")})
            }
            add(body,panel,12)
        }
    }
    private fun reviewReport(id:Long,status:String){
        if(!isAdmin||id<=0)return
        work({
            if(api.refreshIfNeeded())saveSession()
            val changed=org.json.JSONArray(api.request("/rest/v1/reports?id=eq.$id&status=eq.pending","PATCH",obj("status" to status),prefer="return=representation"))
            require(changed.length()==1){t("adminReviewFailed")}
            refreshData()
        },{toast(t("saved"));showAdminReports()},{toast(authError(it))})
    }
    private fun id()=me?.optString("id") ?: ""
    private fun matchedIds():Set<String> = likes.filter{it.optString("sender")==id()}.map{it.optString("recipient")}.filter{p->p !in blocks&&likes.any{it.optString("sender")==p&&it.optString("recipient")==id()}}.toSet()
    private fun showDiscover(){
        page("discover");add(body,title(t("find")));info(t("today"))
        val p=people.firstOrNull { p ->
            val pid=p.optString("id")
            pid !in blocks && pid !in skipped && likes.none{it.optString("sender")==id()&&it.optString("recipient")==pid}
            && p.optString("gender")==me?.optString("seeking") && p.optString("seeking")==me?.optString("gender")
            && p.optInt("age") in minAge..maxAge && (region.isBlank()||p.optString("city").contains(region,true))
            && (query.isBlank()||listOf("name","bio","interests","city").any{p.optString(it).contains(query,true)})
        }
        val tools=row();tools.addView(button(t("filter"),false){showFilter()},LinearLayout.LayoutParams(0,-2,1f));tools.addView(button(t("refresh"),false){skipped.clear();work({refreshData()},{showDiscover()})},LinearLayout.LayoutParams(0,-2,1f));add(body,tools,12)
        if(p==null){gap(20);add(body,title(t("none"),25));info(t("noneText"));btn(t("reset"),false){query="";region="";minAge=18;maxAge=100;skipped.clear();showDiscover()};return}
        val pid=p.getString("id")
        val portrait=picture(p,green)
        add(body,portrait,16,-1,dp(210))
        add(body,title(p.optString("name")+", "+p.optInt("age"),28),14);info(p.optString("city"));add(body,text(p.optString("bio").ifBlank{t("noBio")}),12);info(p.optString("interests"))
        val actions=row();actions.addView(button(t("next"),false){skipped.add(pid);showDiscover()},LinearLayout.LayoutParams(0,-2,1f));actions.addView(button("♡ "+t("like")){like(pid)},LinearLayout.LayoutParams(0,-2,1.5f));add(body,actions,16)
        btn(t("report"),false){report(pid)};btn(t("block"),false){block(pid)}
    }
    private fun picture(p:JSONObject,color:Int):View {
        val photo=p.optString("photo")
        val bitmap=runCatching{if(photo.startsWith("data:image/jpeg;base64,")){val bytes=Base64.decode(photo.substringAfter(","),Base64.DEFAULT);BitmapFactory.decodeByteArray(bytes,0,bytes.size)}else null}.getOrNull()
        return if(bitmap!=null)ImageView(this).apply{setImageBitmap(bitmap);scaleType=ImageView.ScaleType.CENTER_CROP;background=shape(color,20);clipToOutline=true}
        else text(p.optString("name").take(1),74,Color.rgb(238,211,160),true).apply{gravity=Gravity.CENTER;background=shape(color,22)}
    }
    private fun like(pid:String){
        val uid=id()
        work({api.mutate("likes","POST",obj("sender" to uid,"recipient" to pid),"resolution=ignore-duplicates");refreshData()},{toast(t(if(pid in matchedIds())"matchNow" else "liked"));showDiscover()})
    }
    private fun showFilter(){page("filter");add(body,title(t("filter")));val q=input(t("search"),query);val c=input(t("city"),region);val a=input(t("min"),minAge.toString(),InputType.TYPE_CLASS_NUMBER);val b=input(t("max"),maxAge.toString(),InputType.TYPE_CLASS_NUMBER);btn(t("apply")){
        val x=a.text.toString().toIntOrNull()?:18;val y=b.text.toString().toIntOrNull()?:100
        if(x !in 18..100||y !in x..100){toast(t("invalid"));return@btn};query=q.text.toString();region=c.text.toString();minAge=x;maxAge=y;skipped.clear();showDiscover()
    }}
    private fun showMatches(chat:Boolean){
        page(if(chat)"chat" else "matches");add(body,title(t(if(chat)"chat" else "matches")));info(t(if(chat)"inbox" else "mutual"))
        val ps=people.filter{it.optString("id") in matchedIds()}
        if(ps.isEmpty()){gap(24);add(body,title(t(if(chat)"noMessages" else "emptyMatch"),24));info(t("matchText"))}
        ps.forEach{p->btn(p.optString("name")+", "+p.optInt("age")+"  ›",false){currentChat=p.optString("id");showConversation()}}
        btn(t("refresh"),false){work({refreshData()},{showMatches(chat)})}
    }
    private fun showConversation(){
        val p=people.firstOrNull{it.optString("id")==currentChat}?:run{showMatches(true);return}
        if(currentChat !in matchedIds()){showMatches(true);return}
        page("conversation");add(body,title(p.optString("name")));btn(t("back"),false){showMatches(true)}
        messages.filter{(it.optString("sender")==id()&&it.optString("recipient")==currentChat)||(it.optString("sender")==currentChat&&it.optString("recipient")==id())}.forEach{m->
            val mine=m.optString("sender")==id()
            val v=text(m.optString("body"),16,if(mine)Color.WHITE else ink).apply{setPadding(dp(12),dp(12),dp(12),dp(12));background=shape(if(mine)green else Color.WHITE,14);gravity=if(mine)Gravity.END else Gravity.START}
            add(body,v,9)
        }
        val msg=input(t("message"));btn(t("send")){
            val str=msg.text.toString().trim().take(1000);if(str.isEmpty())return@btn
            val uid=id();val dest=currentChat
            work({api.mutate("messages","POST",obj("sender" to uid,"recipient" to dest,"body" to str));refreshData()},{showConversation()})
        };btn(t("refresh"),false){work({refreshData()},{showConversation()})}
        btn(t("report"),false){report(currentChat)};btn(t("block"),false){block(currentChat)}
    }
    private fun report(pid:String){
        val edit=EditText(this).apply{hint=t("reason");minLines=2}
        AlertDialog.Builder(this).setTitle(t("report")).setView(edit).setNegativeButton(t("back"),null).setPositiveButton(t("send")){_,_->
            val reason=edit.text.toString().trim().take(500);if(reason.length<3){toast(t("invalid"));return@setPositiveButton}
            val uid=id();work({api.mutate("reports","POST",obj("reporter" to uid,"reported" to pid,"reason" to reason))},{toast(t("reported"))})
        }.show()
    }
    private fun block(pid:String){AlertDialog.Builder(this).setTitle(t("block")+"?").setNegativeButton(t("back"),null).setPositiveButton(t("block")){_,_->
        val uid=id();work({api.mutate("blocks","POST",obj("blocker" to uid,"blocked" to pid),"resolution=ignore-duplicates");refreshData()},{showDiscover()})
    }.show()}
    private fun showProfile(){
        page("profile");add(body,title(t("profile")));me?.let{p->add(body,picture(p,green),14,-1,dp(120));add(body,title(p.optString("name")+", "+p.optInt("age"),24),14);info(p.optString("city"))}
        btn(t("edit")){pendingPhoto="";showEdit()};btn(t("language"),false){chooseLanguage()};btn(t("notifications"),false){openPage("notifications")};btn(t("blockedList"),false){work({refreshData()},{showBlocked()})};btn("Yangilanishni tekshirish",false){updater.check(true)}
        info("Nikohapp "+updater.installedName())
        btn(t("delete"),false){AlertDialog.Builder(this).setTitle(t("deleteConfirm")).setNegativeButton(t("back"),null).setPositiveButton(t("delete")){_,_->
            val uid=id();work({api.mutate("profiles?id=eq.$uid","DELETE");runCatching{api.request("/auth/v1/logout","POST")}},{signOutLocal();showHome()})
        }.show()}
        btn(t("logout"),false){work({runCatching{api.request("/auth/v1/logout","POST")}}, {signOutLocal();showHome()})}
    }
    private fun showNotifications(){
        page("notifications");add(body,title(t("notifications")))
        val incoming=likes.filter{it.optString("recipient")==id()&&it.optString("sender") !in blocks}
        info(t("newLikes")+": "+incoming.size);info(t("mutual")+": "+matchedIds().size)
        incoming.forEach{l->people.firstOrNull{it.optString("id")==l.optString("sender")}?.let{p->
            val pid=p.optString("id");btn(p.optString("name")+", "+p.optInt("age")+" · "+t(if(pid in matchedIds())"write" else "like"),false){
                if(pid in matchedIds()){currentChat=pid;showConversation()}else like(pid)
            }
        }}
        btn(t("refresh"),false){work({refreshData()},{showNotifications()})}
    }
    private fun showBlocked(){
        page("blocked");add(body,title(t("blockedList")))
        if(blocks.isEmpty())info(t("noBlocked"))
        blocks.toList().forEach{pid->btn(t("blockedUser")+" "+pid.take(8)+" · "+t("unblock"),false){
            val uid=id();work({api.mutate("blocks?blocker=eq.$uid&blocked=eq.$pid","DELETE");refreshData()},{showBlocked()})
        }}
        btn(t("refresh"),false){work({refreshData()},{showBlocked()})}
    }

    private fun gender(label:String,value:String):Spinner{
        add(body,text(label,13,muted,true),12);return Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf(t("man"),t("woman")));setSelection(if(value=="woman")1 else 0);add(body,this,4,-1,dp(50))}
    }
    private fun showEdit(){
        page("edit",me!=null);add(body,title(t(if(me==null)"newProfile" else "edit")));val p=me?:JSONObject()
        val name=input(t("name"),p.optString("name"));val age=input(t("age"),p.optString("age"),InputType.TYPE_CLASS_NUMBER);val city=input(t("city"),p.optString("city"))
        val gen=gender(t("gender"),p.optString("gender","man"));val seek=gender(t("seeking"),p.optString("seeking","woman"));val bio=input(t("bio"),p.optString("bio"),lines=3);val interests=input(t("interests"),p.optString("interests"))
        photoLabel=text(if(pendingPhoto.isNotBlank()||p.optString("photo").isNotBlank())"✓ "+t("photo") else t("photo"),14,muted);add(body,photoLabel!!,12)
        btn(t("photo"),false){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),101)}
        val agree=CheckBox(this).apply{text=t("confirmAdult");isChecked=me!=null;setTextColor(ink)};add(body,agree,10)
        btn(t("save")){
            val n=name.text.toString().trim();val a=age.text.toString().toIntOrNull()?:0;val c=city.text.toString().trim()
            if(n.length !in 2..45||a !in 18..100||c.length !in 2..60||!agree.isChecked){toast(t("invalid"));return@btn}
            val uid=api.session?.optJSONObject("user")?.optString("id").orEmpty();if(uid.isBlank()){showAuth(false);return@btn}
            val data=obj("id" to uid,"name" to n,"age" to a,"city" to c,"gender" to if(gen.selectedItemPosition==0)"man" else "woman","seeking" to if(seek.selectedItemPosition==0)"man" else "woman","bio" to bio.text.toString().trim().take(600),"interests" to interests.text.toString().trim().take(150),"photo" to pendingPhoto.ifBlank{p.optString("photo")})
            work({api.mutate("profiles","POST",data,"resolution=merge-duplicates");refreshData()},{pendingPhoto="";toast(t("saved"));showDiscover()})
        };if(me==null)btn(t("logout"),false){signOutLocal();showHome()}
    }
    private fun signOutLocal(){isAdmin=false;adminProfiles=emptyList();adminReports=emptyList();me=null;api.session=null;secure.clear();pendingPhoto="";currentChat="";people.clear();likes.clear();blocks.clear();messages.clear();skipped.clear()}
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data);if(requestCode==101&&resultCode==RESULT_OK){
            val uri=data?.data?:return
            work({
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
                var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>900)sample*=2
                val bitmap=contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}?:throw IllegalStateException(t("photoError"))
                val scale=minOf(1f,450f/maxOf(bitmap.width,bitmap.height));val scaled=Bitmap.createScaledBitmap(bitmap,maxOf(1,(bitmap.width*scale).toInt()),maxOf(1,(bitmap.height*scale).toInt()),true)
                val out=ByteArrayOutputStream();scaled.compress(Bitmap.CompressFormat.JPEG,70,out);val result="data:image/jpeg;base64,"+Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
                if(result.length>=250000)throw IllegalStateException(t("photoError"));pendingPhoto=result
            },{photoLabel?.text="✓ "+t("photo")})
        }else if(requestCode==AppUpdater.PERMISSION_REQUEST)updater.resumeInstall()
        else if(requestCode==AppUpdater.INSTALL_REQUEST)updater.installResult(resultCode)
    }
    private fun render(){when(screen){"admin"->showAdmin();"adminUsers"->showAdminUsers();"adminReports"->showAdminReports();"home"->showHome();"login"->showAuth(false);"signup"->showAuth(true);"recovery"->showRecovery();"emailRecovery"->showEmailRecovery();"emailSignup"->showEmailSignup();"emailNewPassword"->showEmailNewPassword();"recoveryCode"->{};"discover"->showDiscover();"matches"->showMatches(false);"chat"->showMatches(true);"conversation"->showConversation();"profile"->showProfile();"edit"->showEdit();"filter"->showFilter();"blocked"->showBlocked();"notifications"->showNotifications();else->showHome()}}
    private fun work(task:()->Unit,success:()->Unit,error:((Throwable)->Unit)?=null,showProgress:Boolean=true){
        if(busy||destroyed)return;busy=true
        val progress=if(showProgress)ProgressDialog.show(this,null,"Yuklanmoqda…",true,false) else null
        exec.execute{val result=runCatching{task()};runOnUiThread{busy=false;runCatching{progress?.dismiss()};if(!destroyed){result.fold({success()},{ex->if(error!=null)error(ex) else toast(ex.message?:t("offline"))})}}}
    }
    override fun onBackPressed(){when(screen){"adminUsers","adminReports"->showAdmin();"admin"->super.onBackPressed();"home"->super.onBackPressed();"login","signup","recovery","emailSignup","emailRecovery","emailNewPassword"->showHome();"recoveryCode"->toast(t("codeWarning"));"conversation"->showMatches(true);"edit","blocked","notifications"->if(me!=null)showProfile() else showHome();else->if(me!=null)showDiscover() else showHome()}}
    override fun onDestroy(){destroyed=true;handler.removeCallbacksAndMessages(null);exec.shutdownNow();if(::updater.isInitialized)updater.close();super.onDestroy()}
}

