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
    private var mode=""
    private var screen="home"
    private var me:JSONObject?=null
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
        api=Backend(conf.getString("url"),conf.getString("key"))
        api.session=runCatching { JSONObject(pref.getString("session","") ?: "") }.getOrNull()
        updater=AppUpdater(this)
        val storedMode=pref.getString("mode","") ?: ""
        showHome()
        if(storedMode=="demo") enterDemo()
        else if(storedMode=="real" && api.session!=null) {
            mode="real"
            work({ refreshData() }, { if(me==null) showEdit() else showDiscover() }, { signOutLocal(); showHome(); toast(t("offline")) })
        }
        handler.postDelayed({ if(!destroyed) updater.check(false) },1800)
        handler.postDelayed(poll,15000)
    }
    private val poll=object:Runnable { override fun run() {
        if(!destroyed && mode=="real" && me!=null && !busy && hasWindowFocus() && (screen=="chat"||screen=="matches"||screen=="notifications")) {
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
        if(mode.isNotEmpty())header.addView(button(if(mode=="demo")"DEMO" else "♢",false){if(mode=="demo")showProfile() else showNotifications()},LinearLayout.LayoutParams(-2,-2))
        root.addView(header)
        val scroll=ScrollView(this).apply{isFillViewport=true;clipToPadding=false}
        body=col().apply{setPadding(dp(20),dp(12),dp(20),dp(20))}
        scroll.addView(body)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        if(nav&&me!=null){
            val n=row().apply{setPadding(dp(5),dp(5),dp(5),dp(5));setBackgroundColor(Color.WHITE)}
            listOf("discover","matches","chat","profile").forEach { p ->
                val b=button(t(p),p==name){when(p){"discover"->showDiscover();"matches"->showMatches(false);"chat"->showMatches(true);else->showProfile()}}
                b.textSize=12f;n.addView(b,LinearLayout.LayoutParams(0,dp(48),1f).apply{marginStart=dp(2);marginEnd=dp(2)})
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
        btn(t("login")){showAuth(false)};btn(t("signup"),false){showAuth(true)};btn(t("demo"),false){enterDemo()}
        btn(t("language"),false){chooseLanguage()};info(t("adult"))
        btn("Yangilanishni tekshirish",false){updater.check(true)}
    }
    private fun input(label:String,value:String="",type:Int=InputType.TYPE_CLASS_TEXT,lines:Int=1):EditText{
        add(body,text(label,13,muted,true),12)
        return EditText(this).apply{setSingleLine(lines==1);minLines=lines;inputType=type;setText(value);textSize=16f;setTextColor(ink);setPadding(dp(12),dp(10),dp(12),dp(10));background=shape(Color.WHITE,12,Color.rgb(218,223,210));add(body,this,4,-1,-2)}
    }
    private fun showAuth(signup:Boolean){
        page(if(signup)"signup" else "login",false);add(body,title(t(if(signup)"signup" else "login")))
        val email=input(t("email"),type=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val pass=input(t("password"),type=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val agree=CheckBox(this).apply{text=t("confirmAdult");setTextColor(ink)}
        if(signup)add(body,agree,10)
        btn(t(if(signup)"signup" else "login")){
            val e=email.text.toString().trim();val p=pass.text.toString()
            if(e.isBlank()||p.length<8||(signup&&!agree.isChecked)){toast(t("invalid"));return@btn}
            work({
                val s=api.authenticate(e,p,signup)
                if(s.optString("access_token").isNotBlank()){api.session=s;saveSession();mode="real";pref.edit().putString("mode","real").apply();refreshData()}
            },{
                if(api.session==null){toast(t("checkEmail"));showAuth(false)}
                else if(me==null)showEdit() else showDiscover()
            })
        };btn(t("back"),false){showHome()}
    }
    private fun saveSession(){pref.edit().putString("session",api.session?.toString()).apply()}
    private fun refreshData(){
        if(api.refreshIfNeeded())saveSession()
        val id=api.session?.optJSONObject("user")?.optString("id") ?: throw IllegalStateException(t("authFail"))
        me=api.rows("profiles?id=eq.$id&select=*").firstOrNull()
        if(me==null)return
        people=api.rows("profiles?select=*&id=neq.$id&limit=200").toMutableList()
        likes=api.rows("likes?select=*&limit=5000").toMutableList()
        blocks=api.rows("blocks?select=*&blocker=eq.$id&limit=5000").map{it.getString("blocked")}.toMutableSet()
        messages=api.rows("messages?select=*&order=created_at.desc&limit=250").reversed().toMutableList()
    }
    private fun demoPeople()=mutableListOf(
        obj("id" to "d1","name" to "Malika","age" to 26,"city" to "Nukus","gender" to "woman","seeking" to "man","bio" to "Kitob, sayohat va oila qadriyatlari.","interests" to "Kitob, Sayohat, Oila"),
        obj("id" to "d2","name" to "Madina","age" to 28,"city" to "Toshkent","gender" to "woman","seeking" to "man","bio" to "Samimiy suhbat va jiddiy tanishuv.","interests" to "Tabiat, San’at"),
        obj("id" to "d3","name" to "Aziza","age" to 24,"city" to "Samarqand","gender" to "woman","seeking" to "man","bio" to "Hurmat va ishonch.","interests" to "Sport"),
        obj("id" to "d4","name" to "Jasur","age" to 29,"city" to "Nukus","gender" to "man","seeking" to "woman","bio" to "Oila, kasb va sayohat.","interests" to "Sport"),
        obj("id" to "d5","name" to "Sardor","age" to 31,"city" to "Toshkent","gender" to "man","seeking" to "woman","bio" to "Jiddiy munosabat.","interests" to "Kitob")
    )
    private fun enterDemo(){
        mode="demo";pref.edit().putString("mode",mode).apply();people=demoPeople()
        val d=runCatching{JSONObject(pref.getString("demo","") ?: "")}.getOrDefault(JSONObject())
        me=d.optJSONObject("me")?:obj("id" to "demo-me","name" to "Demo","age" to 27,"city" to "Nukus","gender" to "man","seeking" to "woman","bio" to "","interests" to "","photo" to "")
        likes=d.optJSONArray("likes")?.objects()?.toMutableList()?:people.map{obj("sender" to it.getString("id"),"recipient" to "demo-me")}.toMutableList()
        messages=d.optJSONArray("messages")?.objects()?.toMutableList()?:mutableListOf()
        blocks=d.optJSONArray("blocks")?.let{(0 until it.length()).map{j->it.getString(j)}.toMutableSet()}?:mutableSetOf()
        skipped.clear();saveDemo();showDiscover()
    }
    private fun saveDemo(){pref.edit().putString("demo",obj("me" to me,"likes" to JSONArray(likes),"messages" to JSONArray(messages),"blocks" to JSONArray(blocks.toList())).toString()).apply()}
    private fun id()=me?.optString("id") ?: ""
    private fun matchedIds():Set<String> = likes.filter{it.optString("sender")==id()}.map{it.optString("recipient")}.filter{p->p !in blocks&&likes.any{it.optString("sender")==p&&it.optString("recipient")==id()}}.toSet()
    private fun showDiscover(){
        page("discover");add(body,title(t("find")));info(if(mode=="demo")t("demoLabel") else t("today"))
        val p=people.firstOrNull { p ->
            val pid=p.optString("id")
            pid !in blocks && pid !in skipped && likes.none{it.optString("sender")==id()&&it.optString("recipient")==pid}
            && p.optString("gender")==me?.optString("seeking") && p.optString("seeking")==me?.optString("gender")
            && p.optInt("age") in minAge..maxAge && (region.isBlank()||p.optString("city").contains(region,true))
            && (query.isBlank()||listOf("name","bio","interests","city").any{p.optString(it).contains(query,true)})
        }
        val tools=row();tools.addView(button(t("filter"),false){showFilter()},LinearLayout.LayoutParams(0,-2,1f));tools.addView(button(t("refresh"),false){skipped.clear();if(mode=="real")work({refreshData()},{showDiscover()}) else showDiscover()},LinearLayout.LayoutParams(0,-2,1f));add(body,tools,12)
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
        if(mode=="demo"){likes.add(obj("sender" to uid,"recipient" to pid));saveDemo();toast(t(if(pid in matchedIds())"matchNow" else "liked"));showDiscover()}
        else work({api.mutate("likes","POST",obj("sender" to uid,"recipient" to pid));refreshData()},{toast(t(if(pid in matchedIds())"matchNow" else "liked"));showDiscover()})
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
        if(mode=="real")btn(t("refresh"),false){work({refreshData()},{showMatches(chat)})}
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
            if(mode=="demo"){messages.add(obj("sender" to uid,"recipient" to dest,"body" to str));messages.add(obj("sender" to dest,"recipient" to uid,"body" to t("demoReply")));saveDemo();showConversation()}
            else work({api.mutate("messages","POST",obj("sender" to uid,"recipient" to dest,"body" to str));refreshData()},{showConversation()})
        };if(mode=="real")btn(t("refresh"),false){work({refreshData()},{showConversation()})}
        btn(t("report"),false){report(currentChat)};btn(t("block"),false){block(currentChat)}
    }
    private fun report(pid:String){
        val edit=EditText(this).apply{hint=t("reason");minLines=2}
        AlertDialog.Builder(this).setTitle(t("report")).setView(edit).setNegativeButton(t("back"),null).setPositiveButton(t("send")){_,_->
            val reason=edit.text.toString().trim().take(500);if(reason.length<3){toast(t("invalid"));return@setPositiveButton}
            if(mode=="demo"){val saved=runCatching{JSONArray(pref.getString("reports","[]"))}.getOrDefault(JSONArray());saved.put(obj("reported" to pid,"reason" to reason));pref.edit().putString("reports",saved.toString()).apply();toast(t("reportDemo"))}
            else{val uid=id();work({api.mutate("reports","POST",obj("reporter" to uid,"reported" to pid,"reason" to reason))},{toast(t("reported"))})}
        }.show()
    }
    private fun block(pid:String){AlertDialog.Builder(this).setTitle(t("block")+"?").setNegativeButton(t("back"),null).setPositiveButton(t("block")){_,_->
        val uid=id();if(mode=="demo"){blocks.add(pid);saveDemo();showDiscover()}else work({api.mutate("blocks","POST",obj("blocker" to uid,"blocked" to pid));refreshData()},{showDiscover()})
    }.show()}
    private fun showProfile(){
        page("profile");add(body,title(t("profile")));me?.let{p->add(body,picture(p,green),14,-1,dp(120));add(body,title(p.optString("name")+", "+p.optInt("age"),24),14);info(p.optString("city"))}
        btn(t("edit")){pendingPhoto="";showEdit()};btn(t("language"),false){chooseLanguage()};btn(t("notifications"),false){showNotifications()};btn(t("blockedList"),false){showBlocked()};btn("Yangilanishni tekshirish",false){updater.check(true)}
        info("Nikohapp "+updater.installedName())
        btn(t("delete"),false){AlertDialog.Builder(this).setTitle(t("deleteConfirm")).setNegativeButton(t("back"),null).setPositiveButton(t("delete")){_,_->
            if(mode=="demo"){pref.edit().remove("demo").apply();signOutLocal();showHome()}
            else{val uid=id();work({api.mutate("profiles?id=eq.$uid","DELETE");runCatching{api.request("/auth/v1/logout","POST")};},{signOutLocal();showHome()})}
        }.show()}
        btn(t("logout"),false){if(mode=="real")work({runCatching{api.request("/auth/v1/logout","POST")}}, {signOutLocal();showHome()}) else{signOutLocal();showHome()}}
    }
    private fun showNotifications(){page("notifications");add(body,title(t("notifications")));info(t("newLikes")+": "+likes.count{it.optString("recipient")==id()&&it.optString("sender") !in blocks});info(t("mutual")+": "+matchedIds().size)}
    private fun showBlocked(){page("blocked");add(body,title(t("blockedList")));blocks.toList().forEach{pid->btn((people.firstOrNull{it.optString("id")==pid}?.optString("name")?:pid.take(8))+" · "+t("unblock"),false){
        val uid=id();if(mode=="demo"){blocks.remove(pid);saveDemo();showBlocked()}else work({api.mutate("blocks?blocker=eq.$uid&blocked=eq.$pid","DELETE");refreshData()},{showBlocked()})
    }}}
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
            val uid=if(mode=="demo")id() else api.session?.optJSONObject("user")?.optString("id").orEmpty()
            val data=obj("id" to uid,"name" to n,"age" to a,"city" to c,"gender" to if(gen.selectedItemPosition==0)"man" else "woman","seeking" to if(seek.selectedItemPosition==0)"man" else "woman","bio" to bio.text.toString().trim().take(600),"interests" to interests.text.toString().trim().take(150),"photo" to pendingPhoto.ifBlank{p.optString("photo")})
            if(mode=="demo"){me=data;saveDemo();pendingPhoto="";showDiscover()}else work({api.mutate("profiles","POST",data,"resolution=merge-duplicates");refreshData()},{pendingPhoto="";toast(t("saved"));showDiscover()})
        };if(me==null)btn(t("logout"),false){signOutLocal();showHome()}
    }
    private fun signOutLocal(){mode="";me=null;api.session=null;pref.edit().remove("session").remove("mode").apply();people.clear();likes.clear();blocks.clear();messages.clear();skipped.clear()}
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
    private fun render(){when(screen){"home"->showHome();"login"->showAuth(false);"signup"->showAuth(true);"discover"->showDiscover();"matches"->showMatches(false);"chat"->showMatches(true);"conversation"->showConversation();"profile"->showProfile();"edit"->showEdit();"filter"->showFilter();"blocked"->showBlocked();"notifications"->showNotifications();else->showHome()}}
    private fun work(task:()->Unit,success:()->Unit,error:((Throwable)->Unit)?=null,showProgress:Boolean=true){
        if(busy||destroyed)return;busy=true
        val progress=if(showProgress)ProgressDialog.show(this,null,"Yuklanmoqda…",true,false) else null
        exec.execute{val result=runCatching{task()};runOnUiThread{busy=false;runCatching{progress?.dismiss()};if(!destroyed){result.fold({success()},{ex->if(error!=null)error(ex) else toast(ex.message?:t("offline"))})}}}
    }
    override fun onBackPressed(){when(screen){"home"->super.onBackPressed();"login","signup"->showHome();"conversation"->showMatches(true);"edit","blocked","notifications"->if(me!=null)showProfile() else showHome();else->if(me!=null)showDiscover() else showHome()}}
    override fun onDestroy(){destroyed=true;handler.removeCallbacksAndMessages(null);exec.shutdownNow();if(::updater.isInitialized)updater.close();super.onDestroy()}
}
