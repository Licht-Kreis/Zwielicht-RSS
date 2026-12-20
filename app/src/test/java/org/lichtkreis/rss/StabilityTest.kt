package org.lichtkreis.rss

import android.os.*
import android.view.*
import android.view.View.MeasureSpec.*
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.work.WorkManager
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File
import java.util.concurrent.ExecutorService

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w390dp-h840dp-mdpi")
class StabilityTest{
    private val app=RuntimeEnvironment.getApplication()
    private val urls=listOf("https://alpha.example/feed","https://beta.example/feed")
    private fun View.walk():Sequence<View> = sequence{
        yield(this@walk)
        if(this@walk is ViewGroup)for(i in 0 until childCount)yieldAll(getChildAt(i).walk())
    }
    private fun seed(fluent:Boolean){
        app.prefs().edit().clear().putBoolean("asked",true).putBoolean("launchSync",false)
            .putStringSet("sources",urls.toSet()).commit()
        Metro(fluent=fluent,motion=Motion.REDUCED).save(app)
        for((i,url) in urls.withIndex()){
            val rows=JSONArray()
            for(n in 0..20)rows.put(JSONObject().put("id","same-$n").put("author","Writer $i")
                .put("time",1797487212000L-2*n-i).put("text","Edition $i, issue $n")
                .put("channel","Journal $i").put("media",JSONArray()).put("links",JSONArray()).put("metrics",JSONObject()))
            File(app.filesDir,Offline.key(url)).writeText(JSONObject().put("posts",rows).toString())
        }
        if(!WorkManager.isInitialized())WorkManager.initialize(app,androidx.work.Configuration.Builder().build())
    }
    private fun settle(a:Reader,width:Int=390):ViewGroup{
        val io=Reader::class.java.getDeclaredField("io").apply{isAccessible=true}.get(a) as ExecutorService
        val root=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
        repeat(3){
            io.submit{}.get()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            root.measure(makeMeasureSpec(width,EXACTLY),makeMeasureSpec(840,EXACTLY))
            root.layout(0,0,width,840)
        }
        return root
    }
    @Test fun sameGuidRestoresCorrectArticleAndScrollAnchor(){
        seed(true)
        val key=Offline.key(urls[1])+"|same-9"
        val bundle=Bundle().apply{
            putString("detail",key)
            putInt("anchor",1)
            putString("anchorKey",key)
        }
        val life=Robolectric.buildActivity(Reader::class.java).create(bundle).start().resume().visible()
        val a=life.get()
        val root=settle(a,744)
        val labels=root.getChildAt(root.childCount-1).walk().filterIsInstance<TextView>().map{it.text.toString()}.toList()
        assertTrue(labels.toString(),"Edition 1, issue 9" in labels)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,root.getChildAt(0).importantForAccessibility)
        val saved=Bundle()
        life.saveInstanceState(saved)
        assertEquals(key,saved.getString("detail"))
        val feed=root.walk().filterIsInstance<RecyclerView>().first()
        assertNotNull(feed.layoutManager!!.findViewByPosition(19))
        life.pause().stop().destroy()
    }
    @Test fun widgetProjectionKeepsUnreadTotal(){
        seed(false)
        val all=Store.timeline(app,"latest","").getJSONArray("rows").objects()
        val result=Store.timeline(app,"latest","",widget=true)
        val top=result.getJSONArray("rows").objects()
        assertEquals(all.take(2).map{it.readerKey()},top.map{it.readerKey()})
        assertEquals(42,result.getInt("unread"))
        assertTrue(top.none{it.has("media") || it.has("card")})
        val widget=NewsWidget.render(app,true,top,result.getInt("unread")).apply(app,FrameLayout(app))
        assertTrue(widget.findViewById<TextView>(R.id.widget_header).text.endsWith("42 unread"))
    }
    @Test fun largeFontsAndTalkBackMetro()=accessibility(false)
    @Test fun largeFontsAndTalkBackFluent()=accessibility(true)
    private fun accessibility(fluent:Boolean){
        RuntimeEnvironment.setFontScale(2f)
        try{
            seed(fluent)
            app.prefs().edit().putBoolean("contrast",true).commit()
            val life=Robolectric.buildActivity(Reader::class.java).setup()
            val a=life.get()
            val root=settle(a)
            for(w in listOf(360,744,390)){
                settle(a,w)
                val feed=root.walk().filterIsInstance<RecyclerView>().first()
                val tile=feed.getChildAt(0) as Tile
                assertTrue(tile.width>w*.42f)
                val title=tile.walk().filterIsInstance<TextView>().first{it.text=="Writer 0"}
                assertTrue(ViewCompat.isAccessibilityHeading(title))
                val tabs=root.walk().filterIsInstance<TextView>().filter{it.contentDescription?.contains(", tab ")==true}.toList()
                assertEquals(4,tabs.size)
                for(tab in tabs){
                    assertTrue(tab.height>=48)
                    if(fluent)assertEquals(0,tab.layout.getEllipsisCount(0))
                }
            }
            root.walk().first{it.contentDescription==a.uiTitle("settings")}.performClick()
            settle(a)
            val panel=root.walk().filterIsInstance<SettingsPanel>().first()
            assertEquals("Settings",ViewCompat.getAccessibilityPaneTitle(panel))
            val choices=panel.walk().filterIsInstance<TextView>().filter{it.text in listOf("small","standard","large","extra large")}.toList()
            assertEquals(4,choices.size)
            for(choice in choices){
                assertTrue(choice.width>200)
                assertTrue(choice.height>=48)
                assertEquals(0,choice.layout.getEllipsisCount(0))
            }
            life.pause().stop().destroy()
        }finally{RuntimeEnvironment.setFontScale(1f)}
    }
    @Test fun metroTurnstile()=article(false)
    @Test fun fluentArticle()=article(true)
    private fun article(fluent:Boolean){
        seed(fluent)
        Metro(fluent=fluent,metroArt=1,backdrop=1,waves=false,cityMotion=false,motion=Motion.TURNSTILE).save(app)
        val post=JSONObject().put("id","journal").put("author","Licht Kreis").put("channel","Archive")
            .put("link","https://licht-kreis.github.io/archive/").put("time",1797491400000L)
            .put("title","The architecture of light").put("text","In the winter exhibition, a narrow band of light follows the curve of the gallery. At noon it reaches the far wall. By dusk it has disappeared.\n\nThe installation changes with the weather. On clear mornings, the ceiling casts a precise grid across the floor.")
            .put("media",JSONArray()).put("links",JSONArray()).put("metrics",JSONObject())
        File(app.filesDir,Offline.key(urls[0])).writeText(JSONObject().put("posts",JSONArray().put(post)).toString())
        val life=Robolectric.buildActivity(Reader::class.java).setup()
        val a=life.get()
        val main=Shadows.shadowOf(Looper.getMainLooper())
        val root=settle(a,390)
        fun finish(){
            main.idleFor(740,java.util.concurrent.TimeUnit.MILLISECONDS)
            settle(a,390)
        }
        finish()
        val feed=root.walk().filterIsInstance<RecyclerView>().first()
        feed.getChildAt(0).performClick()
        finish()
        val back=root.walk().filterIsInstance<TextView>().single{it.text.toString().startsWith("back to ")}
        assertNotNull(back.compoundDrawablesRelative[0])
        assertEquals(2,root.childCount)
        val out=android.graphics.Bitmap.createBitmap(root.width,root.height,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(out)
        root.draw(canvas)
        val bg=root.background as Ribbon
        for(i in 0..250){
            if(bg.frost!=null && (!fluent || bg.frozen))break
            Thread.sleep(10)
            main.idle()
        }
        assertTrue(root.walk().filterIsInstance<TextView>().any{it.text.contains("The architecture of light")})
        assertNotNull(bg.frost)
        assertEquals(root.width,out.width)
        assertTrue(back.right<root.width)
        root.draw(canvas)
        val folder=File("build/reports/zwielicht").apply{mkdirs()}
        File(folder,if(fluent)"article-fluent.png" else "article-metro.png").outputStream().use{
            out.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
        }
        val save=root.getChildAt(1).walk().filterIsInstance<TextView>().first{it.text=="save"}
        save.performClick();finish()
        assertTrue(save.isSelected)
        assertEquals("remove bookmark",save.contentDescription.toString().lowercase())
        save.performClick();finish()
        assertFalse(save.isSelected)
        back.performClick()
        finish()
        assertEquals(1,root.childCount)
        assertTrue(feed.isShown)
        assertEquals(1f,root.getChildAt(0).alpha,0f)
        root.walk().first{it.contentDescription==a.uiTitle("settings")}.performClick()
        finish()
        root.walk().filterIsInstance<TextView>().first{it.text=="done"}.performClick()
        finish()
        assertEquals(1,root.childCount)
        assertTrue(feed.isShown)
        assertEquals(1f,root.getChildAt(0).alpha,0f)
        life.pause().stop().destroy()
    }
}
