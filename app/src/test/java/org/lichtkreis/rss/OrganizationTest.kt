package org.lichtkreis.rss

import android.app.Activity
import android.graphics.*
import android.os.Looper
import android.view.*
import android.view.View.MeasureSpec.*
import android.widget.*
import androidx.recyclerview.widget.RecyclerView
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowAlertDialog
import java.io.File
import java.util.concurrent.ExecutorService
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w390dp-h844dp-xhdpi")
class OrganizationTest {
    private val c by lazy {Robolectric.buildActivity(Activity::class.java).setup().get()}
    private val gold=0xffffcc54.toInt()
    private val report=File("build/reports/zwielicht")
    private val feeds=listOf(
        Subscription("https://example.org/film","Film Journal","Culture",pinned=true),
        Subscription("https://example.org/sound","New music","Culture"),
        Subscription("https://example.org/design","Design notes","Culture"),
        Subscription("https://example.org/dev","Android Weekly","Technology"),
        Subscription("https://example.org/rust","Rust updates","Technology",alerts=false))
    private val samples=List(5){i->
        JSONObject().put("author","@atelier").put("id","story$i").put("time",1797452430000L-3600000L*i)
            .put("handle","@atelier").put("displayName","Atelier Journal").put("channel","Atelier")
            .put("media",JSONArray()).put("links",JSONArray()).put("metrics",JSONObject())
            .put("origin",Offline.key(feeds[0].url)).put("read",i>1).put("saved",i==1)
            .put("text",listOf("A look inside the new architecture gallery in Kyoto","On the studio wall this week · six studies in light and shadow",
                "Archive notes from the winter photography exhibition","A conversation with the designers of the new city rail map",
                "Weekend reading · how a book cover takes shape")[i])
    }
    private fun View.walk():Sequence<View> = sequence{
        yield(this@walk)
        if(this@walk is ViewGroup)for(i in 0 until childCount)yieldAll(getChildAt(i).walk())
    }
    private fun draw(v:View,name:String,width:Int=780,height:Int=1688){
        v.measure(makeMeasureSpec(width,EXACTLY),makeMeasureSpec(height,EXACTLY))
        v.layout(0,0,width,height)
        val out=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        v.draw(Canvas(out))
        report.mkdirs()
        File(report,"$name.png").outputStream().use{out.compress(Bitmap.CompressFormat.PNG,100,it)}
        out.recycle()
    }
    @Before fun setup(){
        val app=RuntimeEnvironment.getApplication()
        app.prefs().edit().clear().putBoolean("asked",true).putBoolean("launchSync",false)
            .putStringSet("sources",emptySet()).commit()
        Metro(accent=gold,motion=Motion.REDUCED).save(app)
        Subscriptions.save(app,feeds)
        Subscriptions.decorate(app,"Culture","media",gold)
        Subscriptions.decorate(app,"Technology","mosaic",0xff77bcff.toInt())
    }
    @Test fun movesAndPins(){
        assertEquals(feeds[0],Subscriptions.all(c).first())
        Subscriptions.drop(c,feeds[1].url,"Technology",feeds[3].url,true)
        assertEquals(listOf(feeds[3].url,feeds[1].url,feeds[4].url),Subscriptions.all(c).filter{it.folder=="Technology"}.map{it.url})
        Subscriptions.move(c,"Technology","Work / Tech")
        assertEquals("mosaic",Subscriptions.groups(c).getJSONObject("Work / Tech").getString("icon"))
        assertEquals("Work / Tech",Subscription.read(c,feeds[1].url).folder)
        assertFalse(Subscriptions.groups(c).has("Technology"))
    }
    @Test fun createEmptyGroupFromMenu(){
        val panel=FeedPanel(c,{},{},{},{},{},{})
        panel.walk().filterIsInstance<TextView>().first{it.text=="groups"}.performClick()
        val menu=ShadowAlertDialog.getLatestAlertDialog()
        menu.listView.performItemClick(null,0,0L)
        val dialog=ShadowAlertDialog.getLatestAlertDialog()
        val form=dialog.window!!.decorView
        form.walk().filterIsInstance<EditText>().first().setText("Favorites")
        form.walk().first{it.contentDescription=="skyline"}.performClick()
        form.walk().first{it.contentDescription=="mint"}.performClick()
        dialog.getButton(-1).performClick()
        val data=Subscriptions.groups(c).getJSONObject("Favorites")
        assertEquals("skyline",data.getString("icon"))
        assertEquals(Metro.palette.first{it.first=="mint"}.second,data.getInt("color"))
        assertEquals(8,panel.list.count)
    }
    @Test fun portableAndPrevious(){
        val set=c.prefs()
        set.edit().putString("collections","[{\"name\":\"Saved rule\"}]").putString("journal","private")
            .putString("recent","private").putBoolean("deviceBackup",true).commit()
        c.favorite("@atelier","Atelier")
        Backup.capture(c)
        val copy=c.getSharedPreferences("portable",0)
        assertFalse(copy.contains("journal")||copy.contains("recent")||copy.contains("asked"))
        assertTrue(copy.contains("collections") && copy.contains("favorites") && copy.contains("groups"))
        Subscriptions.remove(c,feeds[0].url);Backup.capture(c)
        assertTrue(Backup.restore(c,"previous"))
        assertTrue(Subscription.read(c,feeds[0].url).pinned)
        Backup.capture(c)
        set.edit().clear().commit()
        assertTrue(Backup.restore(c,"portable"))
        assertEquals(5,c.sources().size)
        assertEquals("Atelier",c.favorites().getString("@atelier"))
        assertEquals("Saved rule",JSONArray(set.getString("collections","[]")).getJSONObject(0).getString("name"))
        set.edit().putBoolean("deviceBackup",false).commit()
        Backup.capture(c)
        assertTrue(copy.all.isEmpty())
    }
    @Test fun widgetAndPanels(){
        for(fluent in listOf(true,false)){
            Metro(accent=gold,fluent=fluent,motion=Motion.REDUCED,backdrop=3).save(c)
            val widget=NewsWidget.render(c,fluent,samples).apply(c,FrameLayout(c))
            assertTrue(widget.findViewById<TextView>(R.id.widget_header).text.endsWith("2 unread"))
            assertTrue(widget.findViewById<TextView>(R.id.widget_first).text.contains("Kyoto"))
            draw(widget,if(fluent)"glass" else "tile",760,312)
            if(fluent){
                val page=ProfilePanel(c,"@atelier",{},{})
                page.surface();page.show(samples)
                page.walk().filterIsInstance<TextView>().first{it.text=="favorite"}.performClick()
                assertTrue(c.favorites().has("@atelier"))
                draw(page,"account")
            }else{
                val panel=FeedPanel(c,{},{},{},{},{},{})
                draw(panel,"organization")
                assertEquals(7,panel.list.count)
            }
        }
    }
    @Suppress("DEPRECATION")
    private fun tapBack(a:Reader){a.onBackPressed()}
    @Test fun bulkAndInsets(){
        val app=RuntimeEnvironment.getApplication()
        Metro(accent=gold,fluent=true,backdrop=3,motion=Motion.REDUCED).save(app)
        File(app.filesDir,Offline.key(feeds[0].url)).writeText(JSONObject().put("posts",JSONArray(samples)).toString())
        if(!androidx.work.WorkManager.isInitialized())androidx.work.WorkManager.initialize(app,androidx.work.Configuration.Builder().build())
        val run=Robolectric.buildActivity(Reader::class.java).setup()
        val a=run.get()
        val io=Reader::class.java.getDeclaredField("io").apply{isAccessible=true}.get(a) as ExecutorService
        val root=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as FrameLayout
        fun settle(){
            repeat(3){io.submit{}.get();Shadows.shadowOf(Looper.getMainLooper()).idle()}
            root.measure(makeMeasureSpec(780,EXACTLY),makeMeasureSpec(1688,EXACTLY));root.layout(0,0,780,1688)
        }
        settle()
        val feed=root.walk().filterIsInstance<RecyclerView>().first()
        val card=feed.getChildAt(0) as Tile
        card.walk().filterIsInstance<Portrait>().first().performClick()
        settle()
        assertEquals("@atelier",root.walk().filterIsInstance<ProfilePanel>().first().key)
        tapBack(a)
        settle()
        card.performLongClick()
        val menu=ShadowAlertDialog.getLatestAlertDialog()
        menu.listView.performItemClick(null,5,5L);menu.dismiss()
        fun tap(label:String)=root.walk().filterIsInstance<TextView>().first{it.text==label}.performClick()
        tap("all");settle()
        assertTrue(root.walk().filterIsInstance<TextView>().any{it.text=="5 selected"})
        draw(root,"selection")
        tap("actions")
        val actions=ShadowAlertDialog.getLatestAlertDialog()
        actions.listView.performItemClick(null,0,0);actions.dismiss();settle()
        assertEquals(0,Store.timeline(a,"unread","").getJSONArray("rows").length())
        val day=LocalDate.now().toString()
        assertEquals(5,Store.activity(a).getJSONObject(day).getInt("read"))
        Store.changeMany(a,samples,"read",true)
        assertEquals(5,Store.activity(a).getJSONObject(day).getInt("read"))
        RuntimeEnvironment.setQualifiers("w740dp-h819dp-400dpi")
        root.walk().first{it.contentDescription=="Settings"}.performClick()
        settle()
        val settings=root.walk().filterIsInstance<SettingsPanel>().first()
        assertNull(settings.background)
        assertTrue(root.background is Ribbon)
        root.setPadding(0,82,0,34)
        draw(root,"ink-window",1848,2048)
        assertEquals(82,settings.top)
        assertEquals(2048,root.background.bounds.height())
        run.pause().stop().destroy()
    }
    @Test fun fluentCache(){
        val size=1848
        val out=Bitmap.createBitmap(size,2048,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(out)
        report.mkdirs()
        val timing=File(report,"timing.txt")
        timing.writeText("")
        for(i in 0..1){
            val look=Metro(fluent=true,backdrop=i,waves=true,accent=gold)
            val direct=Ribbon(look)
            val cached=Ribbon(look)
            for(r in listOf(direct,cached))r.setBounds(0,0,size,2048)
            cached.warm()
            fun sample(r:Ribbon,time:Long):List<Int>{
                r.elapsed=time;r.draw(canvas)
                return (0 until size step 41).flatMap{x->(0 until 2048 step 43).map{y->out.getPixel(x,y)}}
            }
            val ref=sample(direct,25000L)
            val test=sample(cached,25000L)
            val error=ref.zip(test).map{(a,b)->listOf(0,8,16).sumOf{shift->kotlin.math.abs((a shr shift and 255)-(b shr shift and 255))}/3.0}.average()
            assertTrue("color error $error",error<3.0)
            assertNotEquals(test,sample(cached,1000L))
            for(r in listOf(direct,cached)){
                val times=List(7){n->r.elapsed=1300*n.toLong();val t=System.nanoTime();r.draw(canvas);(System.nanoTime()-t)/1e6}
                timing.appendText("$i cached=${r===cached} median=${times.sorted()[3]} ms  error=$error\n")
            }
        }
        out.recycle()
    }
}
