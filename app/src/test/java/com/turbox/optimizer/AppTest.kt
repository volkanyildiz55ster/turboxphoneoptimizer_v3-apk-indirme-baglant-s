package com.turbox.optimizer
import android.app.*
import android.content.*
import android.graphics.*
import android.os.Looper
import android.view.*
import android.widget.*
import androidx.documentfile.provider.DocumentFile
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.*
import java.io.File
import java.util.concurrent.TimeUnit
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34], qualifiers="tr-w360dp-h640dp-xxhdpi")
class AppTest {
  val app get()=RuntimeEnvironment.getApplication()
  fun loop()=Shadows.shadowOf(Looper.getMainLooper())
  fun save(n:String,b:Bitmap)=java.io.FileOutputStream(System.getProperty("out")+"/$n.png").use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
  fun shot(v:View,n:String){val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);v.draw(Canvas(b));save(n,b)}
  fun all(v:View):List<View> = listOf(v)+((v as? ViewGroup)?.let{g->(0 until g.childCount).flatMap{all(g.getChildAt(it))}}?: emptyList())
  fun texts(v:View)=all(v).filterIsInstance<TextView>().map{it.text.toString()}
  fun content(a:Activity)=a.findViewById<ViewGroup>(android.R.id.content)
  fun battery(level:Int=82,temp:Int=314,plugged:Int=0)=app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra("level",level).putExtra("scale",100).putExtra("temperature",temp).putExtra("health",2).putExtra("plugged",plugged).putExtra("voltage",4200))
  fun tap(root:View,t:String){ var v:View?=all(root).first{(it as? TextView)?.text?.toString()==t || it.contentDescription==t}; while(v!=null&&!v.hasOnClickListeners()) v=v.parent as? View; v!!.performClick(); loop().idleFor(2,TimeUnit.SECONDS) }
  fun dialog()=ShadowDialog.getLatestDialog()!!.window!!.decorView
  fun waitFor(ms:Long=8000,c:()->Boolean){val e=System.currentTimeMillis()+ms;while(!c()){ if(System.currentTimeMillis()>e) fail("timeout"); Thread.sleep(20); loop().idleFor(20,TimeUnit.MILLISECONDS)}}
  fun start():Activity{val a=Robolectric.buildActivity(MainActivity::class.java).setup().get();loop().idleFor(3,TimeUnit.SECONDS);return a}
  @Before fun before(){
    try{androidx.work.WorkManager.initialize(app,androidx.work.Configuration.Builder().build())}catch(_:IllegalStateException){}
    Shadows.shadowOf(app.getSystemService(ActivityManager::class.java)).setMemoryInfo(ActivityManager.MemoryInfo().apply{totalMem=8L shl 30;availMem=(3.4*(1L shl 30)).toLong()})
    ShadowStatFs.registerStats(app.filesDir.absolutePath,31_000_000,17_500_000,17_500_000)
    Shadows.shadowOf(app).grantPermissions("android.permission.POST_NOTIFICATIONS"); battery(); History.get(app).clear()
  }
  fun demo(){ val n=System.currentTimeMillis(); for(i in 0..330){ val h=i/2.0; val t=29+4*Math.sin(h/3.8)+(if(i in 20..23||i in 180..184) 14 else 0); History.get(app).add(Reading(1,2,1,2,(55+40*Math.sin(h/5)).toInt(),t.toFloat(),false,2,4000),n-(330-i)*1_800_000L) } }

  @Test fun screens(){ demo(); val a=start(); val c=content(a); shot(c,"s1_ana"); val s=all(c).first{it is ScrollView}
    s.scrollTo(0,1500);shot(c,"s2_liste"); s.scrollTo(0,3000);shot(c,"s3_liste"); s.scrollTo(0,99999); shot(c,"s4_alt")
    tap(c,"Pil ve sıcaklık geçmişi"); shot(dialog(),"d_gun"); tap(dialog(),"Son 7 gün"); shot(dialog(),"d_hafta") }
  @Test fun everyRow(){ val a=start(); val rows=all(content(a)).filter{it.hasOnClickListeners()}; println("rows=${rows.size}"); assertEquals(26,rows.size)
    rows.forEach{ it.performClick(); loop().idleFor(1,TimeUnit.SECONDS); ShadowDialog.getLatestDialog()?.dismiss(); loop().idleFor(1,TimeUnit.SECONDS)} }
  @Test fun customTheme(){ val a=start(); tap(content(a),"Özel teması"); shot(dialog(),"d_renk"); all(dialog()).filterIsInstance<SeekBar>().first().progress=140; tap(dialog(),"Bu rengi kullan")
    assertEquals("ozel",Ui.theme.id); shot(content(a),"t_ozel"); for(h in 0..359) assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(Color.WHITE,Ui.custom(h).accent)>=4.4) }
  @Test @Config(qualifiers="en-w360dp-h640dp-xxhdpi") fun english(){ prefs(app).edit().putString("theme","gunduz").commit(); val a=start(); assertTrue(texts(content(a)).contains("Analyze phone")); shot(content(a),"en1"); all(content(a)).first{it is ScrollView}.scrollTo(0,1500); shot(content(a),"en2")
    prefs(app).edit().putString("lang","tr").commit(); assertTrue(texts(content(start())).contains("Telefonu analiz et")) }
  @Test fun translationsFormat(){ for(l in listOf("tr","en")){ prefs(app).edit().putString("lang",l).commit(); val c=Lang.wrap(app); assertEquals(if(l=="tr") "%82" else "82%",c.getString(R.string.percent,82)); for(f in R.string::class.java.fields) if(app.resources.getResourcePackageName(f.getInt(null)).contains("turbox")||true) c.getString(f.getInt(null)) } }

  @Test fun deleteIsSafe(){ val d=File(app.cacheDir,"tree").apply{mkdirs()}; val sub=File(d,"alt").apply{mkdirs()}
    fun w(p:File,s:String)=p.apply{writeText(s)}
    val x1=w(File(d,"a.txt"),"ayni-icerik"); val x2=w(File(sub,"b.txt"),"ayni-icerik"); val x3=w(File(sub,"c.txt"),"ayni-icerik"); val y=w(File(d,"d.txt"),"farkli-iceri"); val z=w(File(d,"e.txt"),"FARKLI-ICER")
    val big=File(d,"big.bin"); java.io.RandomAccessFile(big,"rw").use{it.setLength(101L shl 20)}
    val sc=FileScanner(app.contentResolver); val r=sc.scan(DocumentFile.fromFile(d)); assertEquals(6,r.scanned); assertEquals(1,r.large.size); assertEquals(2,r.copies.size)
    val victim=r.copies[0]; File(victim.doc.uri.path!!).writeText("degisti-bak")
    val gone=sc.delete(r.copies); assertEquals(1,gone.size); assertEquals(2,listOf(x1,x2,x3).count{it.exists()}); assertTrue(y.exists()&&z.exists()&&big.exists()) 
    val keeper=File(r.copies[0].keeper!!.uri.path!!); assertTrue(keeper.exists()); d.deleteRecursively() }
  @Test fun deleteUi(){ val d=File(app.cacheDir,"t2").apply{mkdirs()}; val k=File(d,"tatil.jpg").apply{writeText("foto")}; val k2=File(d,"tatil_kopya.jpg").apply{writeText("foto")}
    val a=start() as MainActivity; a.showFiles(FileScanner(app.contentResolver).scan(DocumentFile.fromFile(d))); loop().idleFor(1,TimeUnit.SECONDS)
    tap(dialog(),"Seçilenleri sil"); assertTrue(k.exists()&&k2.exists()); val box=all(dialog()).filterIsInstance<CheckBox>(); assertEquals(1,box.size); assertFalse(box[0].isChecked); box[0].isChecked=true; shot(dialog(),"d_dosya")
    tap(dialog(),"Seçilenleri sil"); shot(dialog(),"d_onay"); assertTrue(k.exists()&&k2.exists()); tap(dialog(),"Kalıcı olarak sil"); waitFor{ texts(dialog()).any{it.startsWith("1 dosya silindi")} }; assertEquals(1,listOf(k,k2).count{it.exists()}); d.deleteRecursively() }

  @Test fun guard(){ prefs(app).edit().putBoolean(GuardService.HEAT,true).putBoolean(GuardService.CHARGE,true).commit(); val nm=Shadows.shadowOf(app.getSystemService(NotificationManager::class.java))
    battery(79,300,1); val s=Robolectric.buildService(GuardService::class.java).create().startCommand(0,1); assertNull(nm.getNotification(302)); assertNull(nm.getNotification(303))
    battery(80,451,1); loop().idle(); assertNotNull(nm.getNotification(302)); assertNotNull(nm.getNotification(303)); assertNotNull(nm.getNotification(300))
    app.getSystemService(NotificationManager::class.java).cancel(302); battery(81,455,1); loop().idle(); assertNull("tekrar uyarmamali",nm.getNotification(302)); battery(81,400,1); loop().idle(); battery(81,460,1); loop().idle(); assertNotNull(nm.getNotification(302)); s.destroy() }
  @Test fun watchToggleStartsService(){ val a=start(); tap(content(a),"Isınma nöbeti"); assertTrue(prefs(app).getBoolean(GuardService.HEAT,false)); assertEquals(GuardService::class.java.name,Shadows.shadowOf(app).nextStartedService.component!!.className) }
  @Test fun historyStore(){ val n=System.currentTimeMillis(); val h=History.get(app); val r=Device.read(app); h.add(r,n-9*History.DAY); h.add(r,n-600_000); h.add(r,n-590_000); h.add(r,n); assertEquals(2,h.since(0).size); assertEquals(82,h.since(0)[0].level) }
  @Test fun widget(){ val v=StatusWidget.views(app).apply(app,FrameLayout(app)); v.measure(View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(216,View.MeasureSpec.EXACTLY)); v.layout(0,0,480,216); shot(v,"widget"); assertTrue(texts(v).toString(),texts(v).contains("Pil %82")) }
  @Test fun tile(){ val t=Robolectric.buildService(QuickTile::class.java).create().get(); t.onClick(); assertTrue(t.qsTile.subtitle.toString().startsWith("Puan ")) }
  @Test fun speed(){ val srv=okhttp3.mockwebserver.MockWebServer(); val got=java.util.concurrent.atomic.AtomicLong()
    srv.dispatcher=object:okhttp3.mockwebserver.Dispatcher(){ override fun dispatch(r:okhttp3.mockwebserver.RecordedRequest)= if(r.path!!.startsWith("/__down")) okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(ByteArray(2_000_000))) else { got.addAndGet(r.bodySize); okhttp3.mockwebserver.MockResponse() } }
    srv.start(java.net.InetAddress.getByName("127.0.0.1"),0)
    val u="http://127.0.0.1:${srv.port}"; val t=SpeedTest(u,3000); assertTrue(t.download{}!!>1); assertTrue(t.upload{}!!>1); assertTrue(got.get()>=10_000_000); val c=SpeedTest(u); c.cancelled.set(true); assertNull(c.upload{})
    srv.shutdown(); assertNull(SpeedTest(u).download{}) }
  @Test fun store(){ val b=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888);val c=Canvas(b); val d=app.getDrawable(R.mipmap.ic_launcher) as android.graphics.drawable.AdaptiveIconDrawable
    for(l in listOf(d.background,d.foreground)){l.setBounds(-128,-128,640,640);l.draw(c)}; save("p_icon",b)
    demo(); prefs(app).edit().putString("theme","pist").commit(); shot(content(start()),"p_pist") }

  fun server(f:(okhttp3.mockwebserver.RecordedRequest)->okhttp3.mockwebserver.MockResponse)=okhttp3.mockwebserver.MockWebServer().apply{ dispatcher=object:okhttp3.mockwebserver.Dispatcher(){ override fun dispatch(r:okhttp3.mockwebserver.RecordedRequest)=f(r) }; start(java.net.InetAddress.getByName("127.0.0.1"),0) }
  fun reply(s:String,code:Int=200)=okhttp3.mockwebserver.MockResponse().setResponseCode(code).setBody(s)
  @Test fun geminiModelChoice(){ assertEquals("models/gemini-flash-latest",Gemini.choose(listOf("models/gemini-9.0-flash","models/gemini-flash-latest"))); assertEquals("models/gemini-3.10-flash",Gemini.choose(listOf("models/gemini-3.9-flash","models/gemini-3.10-flash","models/gemini-4-flash-preview","models/gemini-3.10-flash-lite"))); assertNull(Gemini.choose(listOf("models/x"))) }
  @Test fun geminiCalls(){ val seen=mutableListOf<okhttp3.mockwebserver.RecordedRequest>(); var body=""
    val srv=server{ r-> seen.add(r); if(r.path!!.startsWith("/v1beta/models?")) reply("""{"models":[{"name":"models/gemini-3.5-flash","supportedGenerationMethods":["generateContent"]}]}""") else { body=r.body.readUtf8(); reply("""{"candidates":[{"content":{"parts":[{"text":"gizli","thought":true},{"text":"Merhaba"}]}}]}""") } }
    val g=Gemini("ANAHTAR","http://127.0.0.1:${srv.port}"); val m=g.pickModel(); assertEquals("Merhaba",g.ask(m,"sistem",listOf(Turn(true,"soru"),Turn(false,"yanit"),Turn(true,"soru2"))))
    assertEquals("/v1beta/models/gemini-3.5-flash:generateContent",seen[1].path); assertTrue(seen.all{it.getHeader("x-goog-api-key")=="ANAHTAR" && "ANAHTAR" !in it.path!!}); val j=org.json.JSONObject(body); assertEquals("model",j.getJSONArray("contents").getJSONObject(1).getString("role")); assertTrue(j.has("systemInstruction")); srv.shutdown()
    val bad=server{ reply("""{"error":{"code":400,"message":"API key not valid"}}""",400) }; try{ Gemini("K","http://127.0.0.1:${bad.port}").pickModel(); fail() }catch(e:HttpError){ assertEquals(400,e.code); assertEquals("API key not valid",e.message) }; bad.shutdown()
    val block=server{ reply("""{"promptFeedback":{"blockReason":"SAFETY"}}""") }; assertNull(Gemini("K","http://127.0.0.1:${block.port}").ask("models/a","s",listOf(Turn(true,"x")))); block.shutdown() }
  fun softKey(){ val k=javax.crypto.spec.SecretKeySpec(ByteArray(16){7},"AES"); SecretStore.keySource={k} }
  @Test fun keyIsEncryptedAndNotInBackup(){ softKey(); SecretStore.save(app,"AIza-cok-gizli"); assertEquals("AIza-cok-gizli",SecretStore.load(app)); val raw=app.getSharedPreferences("secret",0).all.toString(); assertFalse("gizli" in raw); assertFalse("gizli" in Backup.create(app)||"secret" in Backup.create(app))
    SecretStore.keySource={javax.crypto.spec.SecretKeySpec(ByteArray(16){9},"AES")}; assertNull(SecretStore.load(app)); assertFalse(SecretStore.has(app)) }
  @Test fun backupRoundTrip(){ demo(); prefs(app).edit().putString("theme","ozel").putInt("hue",77).putBoolean("effects",false).putString("lang","en").commit(); val n=History.get(app).since(0).size; val b=Backup.create(app)
    prefs(app).edit().clear().commit(); History.get(app).clear(); Backup.restore(app,b); assertEquals("ozel",prefs(app).getString("theme",null)); assertEquals(77,prefs(app).getInt("hue",0)); assertFalse(prefs(app).getBoolean("effects",true)); assertEquals(n,History.get(app).since(0).size); Backup.restore(app,b); assertEquals(n,History.get(app).since(0).size)
    for(x in listOf("{}","bozuk","""{"app":"turbox","version":1,"settings":{"theme":"gece"},"history":[["a"]]}""")) try{ Backup.restore(app,x); fail(x) }catch(_:Exception){}; assertEquals("ozel",prefs(app).getString("theme",null)) }
  @Test fun driveCalls(){ var stored:String?=null; val log=mutableListOf<String>()
    val srv=server{ r-> val p=r.path!!; log.add(r.method+" "+(r.getHeader("X-HTTP-Method-Override")?:"")+" "+p.substringBefore("?")); if(p!="/revoke") assertEquals("Bearer T",r.getHeader("Authorization")); val b=r.body.readUtf8()
      when{ p.startsWith("/drive/v3/about")->reply("""{"user":{"emailAddress":"ornek@example.com"}}"""); p.startsWith("/upload/drive/v3/files?uploadType=multipart")->{ assertTrue("appDataFolder" in b); stored="ilk"; reply("{}") }
        p.startsWith("/upload/drive/v3/files/F1")->{ assertEquals("PATCH",r.getHeader("X-HTTP-Method-Override")); stored=b; reply("{}") }; p.startsWith("/drive/v3/files?")->{ assertTrue("spaces=appDataFolder" in p); reply(if(stored==null) """{"files":[]}""" else """{"files":[{"id":"F1","modifiedTime":"2026-12-31T10:00:00.000Z"}]}""") }
        r.method=="DELETE"->{ stored=null; okhttp3.mockwebserver.MockResponse().setResponseCode(204) }; p.contains("alt=media")->reply(stored!!); p=="/revoke"->{ assertEquals("token=T",b); reply("{}") }; else->reply("{}",404) } }
    val u="http://127.0.0.1:${srv.port}"; val d=DriveBackup("T",u,u); assertEquals("ornek@example.com",d.email()); assertNull(d.find()); d.upload("bir"); d.upload("iki"); assertEquals("iki",d.download(d.find()!!.id))
    val a=start() as MainActivity; a.driveHome(d,"T"); waitFor{ texts(dialog()).any{"ornek@example.com" in it} }; shot(dialog(),"d_drive"); tap(dialog(),"Şimdi yedekle"); waitFor{ texts(dialog()).any{it.startsWith("Yedek alındı")} }; assertTrue("turbox" in stored!!)
    tap(dialog(),"Yedeği sil"); assertNotNull(stored); tap(dialog(),"Yedeği sil"); waitFor{ stored==null }; d.revoke(); srv.shutdown() }
  @Test fun assistantScreens(){ softKey(); val a=start(); tap(content(a),"Gemini'ye sor"); shot(dialog(),"d_ai_giris"); assertTrue(texts(dialog()).any{"Google'a gönderilir" in it}); ShadowDialog.getLatestDialog()!!.dismiss(); SecretStore.save(app,"K"); tap(content(a),"Gemini'ye sor"); shot(dialog(),"d_ai"); tap(dialog(),"Anahtarı sil"); assertFalse(SecretStore.has(app)) 
    val f=Gemini.facts(app,Device.read(app)); println(f); assertTrue("battery 82%" in f) }
  @Test fun driveErrorExplainsSetup(){ val a=start() as MainActivity; fun err(c:Int)=com.google.android.gms.common.api.ApiException(com.google.android.gms.common.api.Status(c,"ayrinti"))
    a.driveFailed(err(8)); loop().idleFor(1,TimeUnit.SECONDS); shot(dialog(),"d_hata"); assertTrue(texts(dialog()).any{ "com.turbox.optimizer" in it && "ayrinti" in it }); tap(dialog(),"Paket adını kopyala"); assertEquals("com.turbox.optimizer",app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text)
    a.driveFailed(err(16)); loop().idle(); assertTrue(texts(dialog()).contains("Google ile giriş iptal edildi.")) }
}
