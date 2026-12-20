package org.lichtkreis.rss

import android.view.*
import android.widget.TextView
import android.os.Looper
import androidx.recyclerview.widget.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import java.util.concurrent.ExecutorService

import org.robolectric.annotation.GraphicsMode
import android.graphics.Bitmap
import android.graphics.Canvas
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w390dp-h840dp-mdpi")
class ReaderTest {
    private fun View.walk():Sequence<View> = sequence {
        yield(this@walk)
        if(this@walk is ViewGroup)for(i in 0 until childCount)yieldAll(getChildAt(i).walk())
    }
    @Test fun layoutSwitchPreservesPost(){
        Core.run("""{"op":"timeline","paths":[]}""")
        RuntimeEnvironment.getApplication().prefs().edit().clear()
            .putBoolean("asked",true).putStringSet("sources",emptySet()).commit()
        if(!androidx.work.WorkManager.isInitialized())androidx.work.WorkManager.initialize(RuntimeEnvironment.getApplication(),androidx.work.Configuration.Builder().build())
        val controller=Robolectric.buildActivity(Reader::class.java).setup()
        val activity=controller.get()
        val root=activity.window.decorView
        val feed=root.walk().filterIsInstance<RecyclerView>().first()
        val io=Reader::class.java.getDeclaredField("io").apply{isAccessible=true}.get(activity) as ExecutorService
        io.submit{}.get()
        val net=Reader::class.java.getDeclaredField("networkIo").apply{isAccessible=true}.get(activity) as ExecutorService
        net.submit{}.get()
        val main=Shadows.shadowOf(Looper.getMainLooper())
        main.idle()
        io.submit{}.get();main.idle()
        val items=List(60){i-> JSONObject().put("id","$i").put("text","Story $i")
            .put("media",JSONArray()).put("links",JSONArray()).put("metrics",JSONObject())
            .put("card",JSONObject().put("source","Archive").put("caption","Story $i ".repeat(i%7+1)))}
        // The media decoder expects a bitmap stream, not a vector XML resource.
        val gallery=JSONArray()
        for(name in listOf("preview_metro","preview_fluent")){
            gallery.put(JSONObject().put("type","image").put("url","android.resource://${activity.packageName}/drawable/$name"))
        }
        items.first().put("media",gallery)
        // Seed the on-disk cache after launch so no external network is needed.
        val source="https://example.org/test.xml"
        val key=java.security.MessageDigest.getInstance("SHA-256").digest(source.toByteArray()).joinToString(""){"%02x".format(it)}
        java.io.File(activity.filesDir,key).writeText(JSONObject().put("posts",JSONArray(items)).toString())
        activity.prefs().edit().putStringSet("sources",setOf(source)).commit()
        fun settle(){repeat(3){io.submit{}.get();main.idle()}}
        fun tap(text:String){
            root.walk().filterIsInstance<TextView>().first{it.text.toString()==text}.performClick()
            settle()
        }
        root.walk().first{it.contentDescription=="settings"}.performClick()
        val settings=root.walk().filterIsInstance<SettingsPanel>().first()
        tap("offline & storage  ›")
        assertTrue(root.walk().any{it is StoragePanel})
        assertTrue(activity.handleBack())
        main.idleFor(550,java.util.concurrent.TimeUnit.MILLISECONDS)
        assertFalse(root.walk().any{it is StoragePanel})
        settings.walk().first{it.contentDescription=="gold accent"}.performClick()
        tap("large")
        tap("slide")
        tap("done")
        main.idleFor(500,java.util.concurrent.TimeUnit.MILLISECONDS)
        assertFalse(settings.isAttachedToWindow)
        assertEquals(0xffffcc54.toInt(),root.walk().filterIsInstance<TextView>().first{it.text=="search"}.currentTextColor)
        tap("unread")
        assertEquals(60,feed.adapter!!.itemCount)
        fun layout(){
            main.idle()
            feed.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(620,View.MeasureSpec.EXACTLY))
            feed.layout(0,0,360,620)
        }
        layout()
        assertTrue(feed.layoutManager is StaggeredGridLayoutManager)
        val lm=feed.layoutManager as StaggeredGridLayoutManager
        lm.scrollToPositionWithOffset(20,0)
        layout()
        val pos=lm.findFirstVisibleItemPositions(null).minOrNull()!!
        assertTrue(pos>0)
        fun switch(index:Int){
            root.walk().filterIsInstance<TextView>().first{it.contentDescription?.startsWith("Feed layout")==true}.performClick()
            val dialog=ShadowAlertDialog.getLatestAlertDialog()
            dialog.listView.performItemClick(null,index,index.toLong())
            layout()
            assertNotNull(feed.layoutManager!!.findViewByPosition(pos))
        }
        switch(1)
        assertTrue(feed.layoutManager is GridLayoutManager)
        assertEquals(feed.getChildAt(0).width,feed.getChildAt(0).height)
        feed.getChildAt(0).performClick()
        assertTrue(root.walk().filterIsInstance<TextView>().any{it.text=="back to square grid" && it.compoundDrawablesRelative[0]!=null})
        tap("save")
        assertTrue(activity.handleBack())
        settle()
        assertEquals(59,feed.adapter!!.itemCount)
        switch(2)
        assertEquals(LinearLayoutManager::class.java,feed.layoutManager!!.javaClass)
        tap("saved")
        assertEquals(1,feed.adapter!!.itemCount)
        val saved=Store.timeline(activity,"saved","").getJSONArray("rows").getJSONObject(0)
        assertTrue(saved.getBoolean("read"))
        assertTrue(saved.getBoolean("saved"))
        val offlinePost=JSONObject().put("id","offline-fixture").put("media",JSONArray().put(
            JSONObject().put("type","image").put("url","https://example.org/a.jpg")))
        Store.change(activity,offlinePost,"saved",true)
        assertEquals("https://example.org/a.jpg",Offline.plan(activity).getJSONArray("files").getJSONObject(0).getString("url"))
        Store.change(activity,offlinePost,"saved",false)
        tap("search")
        val search=ShadowAlertDialog.getLatestAlertDialog()
        search.window!!.decorView.walk().filterIsInstance<android.widget.EditText>().first().setText("missing")
        search.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        settle()
        assertEquals(0,feed.adapter!!.itemCount)
        assertTrue(root.walk().filterIsInstance<android.widget.TextView>().any{it.text=="clear search" && it.isClickable})
        tap("×    missing")
        assertEquals(1,feed.adapter!!.itemCount)
        root.walk().first{it.contentDescription=="Post type, All posts"}.performClick()
        ShadowAlertDialog.getLatestAlertDialog().listView.performItemClick(null,1,1L)
        settle()
        layout()
        assertEquals(0,feed.adapter!!.itemCount)
        tap("latest")
        layout()
        assertEquals(1,feed.adapter!!.itemCount)
        val first=feed.walk().first{it.contentDescription=="Attachment 1 of 2"}
        (first.parent as View).performClick()
        settle()
        val stage=root.walk().filterIsInstance<MediaStage>().first()
        assertTrue(stage.hasNext)
        tap("next")
        assertTrue(stage.hasPrevious)
        assertFalse(stage.hasNext)
        val strip=root.walk().filterIsInstance<Filmstrip>().first()
        val thumbs=strip.getChildAt(0) as ViewGroup
        assertTrue(thumbs.getChildAt(1).isSelected)
        thumbs.getChildAt(0).performClick()
        assertTrue(stage.hasNext)
        tap("full screen")
        assertEquals(View.GONE,strip.visibility)
        assertTrue(activity.handleBack())
        assertEquals(View.VISIBLE,strip.visibility)
        stage.photo!!.performClick()
        assertEquals(View.GONE,strip.visibility)
        stage.photo!!.performClick()
        assertEquals(View.VISIBLE,strip.visibility)
        tap("zoom")
        main.idleFor(550,java.util.concurrent.TimeUnit.MILLISECONDS)
        assertTrue(stage.photo!!.enlarged)
        assertTrue(activity.handleBack())
        main.idleFor(550,java.util.concurrent.TimeUnit.MILLISECONDS)
        assertFalse(stage.photo!!.enlarged)
        assertTrue(stage.isAttachedToWindow)
        tap("close")
        main.idleFor(550,java.util.concurrent.TimeUnit.MILLISECONDS)
        assertFalse(stage.isAttachedToWindow)
        Subscriptions.save(activity,listOf(Subscription(source,folder="Art / News")))
        assertEquals(1,Store.timeline(activity,"saved","","","Art").getJSONArray("rows").length())
        assertEquals(0,Store.timeline(activity,"saved","","","Arts").getJSONArray("rows").length())
        activity.prefs().edit().putStringSet("sources",emptySet()).commit()
        assertEquals(1,Store.timeline(activity,"saved","","story").getJSONArray("rows").length())
        Store.change(activity,saved,"saved",false)
        assertEquals(0,Store.timeline(activity,"saved","").getJSONArray("rows").length())
        val demo=Subscription("https://example.org/a?x=1&y=2","Café & RSS","Test / News",false)
        Subscriptions.save(activity,listOf(demo))
        val xml=Subscriptions.export(activity)
        assertEquals(1,Subscriptions.preview(activity,xml).getInt("duplicates"))
        Subscriptions.remove(activity,demo.url)
        assertEquals(demo,Subscription.from(Subscriptions.preview(activity,xml).getJSONArray("entries").getJSONObject(0)))
        Subscriptions.schedule(activity,60)
        assertEquals(60,Subscriptions.interval(activity))
        Subscriptions.schedule(activity,0)
        assertEquals(0,Subscriptions.interval(activity))
        tap("feeds")
        assertTrue(root.walk().any{it is FeedPanel})
        assertTrue(activity.handleBack())
        main.idleFor(550,java.util.concurrent.TimeUnit.MILLISECONDS)
        assertFalse(root.walk().any{it is FeedPanel})
        assertFalse(activity.handleBack())
        controller.pause().stop().destroy()
    }
    @Test fun fluentNavigation()=navigation(true)
    @Test fun metroNavigation()=navigation(false)
    private fun navigation(fluent:Boolean){
        val app=RuntimeEnvironment.getApplication()
        app.prefs().edit().clear().putBoolean("asked",true).putBoolean("launchSync",false)
            .putStringSet("sources",setOf(ARCHIVE)).commit()
        Metro(fluent=fluent,motion=Motion.REDUCED).save(app)
        Layout.MASONRY.save(app)
        val posts=JSONArray()
        val names=listOf("Neverness to Everness","Atelier","Northline","Vista","Forma","Echo","Fieldwork","Solstice")
        val captions=listOf("Archive updates are here. Browse the latest posts from your favorite artists.",
            "Midnight studies in cobalt and violet.","The first snow of the season, just before sunrise.",
            "A new collection of city sketches from the train to Kyoto. Eight stops, eight drawings.",
            "Type notes · finding rhythm in a narrow column.",
            "Now playing on the evening broadcast. A quiet hour of strings, piano and field recordings.",
            "The winter garden is open again.","December 17 · studio diary")
        names.forEachIndexed{i,n->
            posts.put(JSONObject().put("id","post$i").put("time",1797487212000L-i*3185000L).put("text",captions[i]).put("author",if(i==0)"@NTE_GL" else "@"+n.lowercase()).put("displayName",n)
                .put("channel",n).put("links",JSONArray()).put("metrics",JSONObject().put("likes",140+i*75))
                .put("media",JSONArray()))
        }
        java.io.File(app.filesDir,Offline.key(ARCHIVE)).writeText(JSONObject().put("posts",posts).toString())
        if(!androidx.work.WorkManager.isInitialized())androidx.work.WorkManager.initialize(app,androidx.work.Configuration.Builder().build())
        val controller=Robolectric.buildActivity(Reader::class.java).setup()
        val a=controller.get()
        val io=Reader::class.java.getDeclaredField("io").apply{isAccessible=true}.get(a) as ExecutorService
        val main=Shadows.shadowOf(Looper.getMainLooper())
        val panel=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        fun settle(){
            repeat(3){io.submit{}.get();main.idleFor(120,java.util.concurrent.TimeUnit.MILLISECONDS)}
            panel.measure(View.MeasureSpec.makeMeasureSpec(390,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(840,View.MeasureSpec.EXACTLY))
            panel.layout(0,0,390,840)
        }
        settle()
        val feed=panel.walk().filterIsInstance<RecyclerView>().first()
        assertEquals(8,feed.adapter!!.itemCount)
        assertTrue(panel.walk().any{it is Portrait})
        assertTrue(panel.walk().filterIsInstance<TextView>().any{it.text=="@NTE_GL"})
        assertTrue(panel.walk().filterIsInstance<TextView>().any{it.text=="Neverness to Everness"})
        for(role in listOf("search","sync","feeds")){
            val control=panel.walk().filterIsInstance<TextView>().first{it.text==role}
            assertTrue(control.foreground!=null && control.width>=48 && control.height>=48)
        }
        for(role in listOf("Feed layout","Filters and collections")){
            val v=panel.walk().filterIsInstance<TextView>().first{it.contentDescription?.startsWith(role)==true}
            assertNotNull(v.compoundDrawables[1])
        }
        if(fluent){
            val bg=panel.background as Ribbon
            bg.setBounds(0,0,390,840);bg.warm()
        }
        val out=Bitmap.createBitmap(390,840,Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(out))
        val file=java.io.File("build/reports/zwielicht/"+if(fluent)"fluent.png" else "metro.png")
        file.parentFile?.mkdirs()
        file.outputStream().use{out.compress(Bitmap.CompressFormat.PNG,100,it)}
        fun motion(action:Int,x:Float){
            val event=MotionEvent.obtain(0,50,action,x,350f,0)
            a.dispatchTouchEvent(event);event.recycle()
        }
        motion(MotionEvent.ACTION_DOWN,300f);motion(MotionEvent.ACTION_MOVE,145f);settle()
        assertTrue(panel.walk().any{it.contentDescription=="Preview · "+a.uiTitle("channels")})
        motion(MotionEvent.ACTION_CANCEL,145f);settle()
        assertEquals(8,feed.adapter!!.itemCount)
        motion(MotionEvent.ACTION_DOWN,300f);motion(MotionEvent.ACTION_MOVE,140f);settle()
        motion(MotionEvent.ACTION_UP,120f);settle()
        val channels=panel.walk().filterIsInstance<RecyclerView>().single()
        assertEquals(8,channels.adapter!!.itemCount)
        assertTrue(panel.walk().filterIsInstance<ChannelShelf>().single().isShown)
        motion(MotionEvent.ACTION_DOWN,80f);motion(MotionEvent.ACTION_MOVE,260f);settle()
        val preview=panel.walk().filterIsInstance<RecyclerView>().first{it!==channels && it.adapter?.itemCount==8}
        motion(MotionEvent.ACTION_UP,270f);settle()
        assertSame(preview,panel.walk().filterIsInstance<RecyclerView>().single())
        assertEquals(8,preview.adapter!!.itemCount)
        app.prefs().edit().putString("filter",JSONObject().put("authors","@Atelier").toString()).commit()
        assertEquals(1,Store.timeline(a,"latest","").getJSONArray("rows").length())
        controller.pause().stop().destroy()
    }
    @Test fun fluentBackdrops(){
        val output=Bitmap.createBitmap(800,824,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(output)
        val titles=listOf("Ribbons","Aurora","Dusk","Ink")
        val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{
            color=android.graphics.Color.WHITE;textSize=22f
        }
        val colors=mutableSetOf<Int>()
        for(i in titles.indices){
            canvas.save()
            canvas.translate((i%2)*400f,(i/2)*412f)
            canvas.clipRect(0,0,400,412)
            val art=Ribbon(Metro(fluent=true,backdrop=i))
            art.setBounds(0,0,400,412)
            art.draw(canvas)
            colors.add(output.getPixel((i%2)*400+150,(i/2)*412+155))
            canvas.drawText(titles[i],24f,46f,paint)
            canvas.restore()
        }
        assertTrue(colors.size>=3)
        val dest=java.io.File("build/reports/zwielicht/backgrounds.png")
        dest.parentFile?.mkdirs()
        dest.outputStream().use{output.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun foldPreview()=foldPreview(false)
    @Test fun channelsPreview()=foldPreview(true)
    private fun foldPreview(channels:Boolean){
        RuntimeEnvironment.setQualifiers("w744dp-h830dp-mdpi")
        val app=RuntimeEnvironment.getApplication()
        app.prefs().edit().clear().putBoolean("asked",true).putBoolean("launchSync",false)
            .putStringSet("sources",setOf(ARCHIVE)).commit()
        Metro(fluent=channels,accent=0xffffcc54.toInt(),motion=Motion.REDUCED).save(app)
        Layout.MASONRY.save(app)
        val posts=JSONArray()
        val sizes=listOf(460 to 1199,1080 to 1080,674 to 1199)
        val files=sizes.mapIndexed{i,size->
            val original=java.io.File("build/fold-fixtures/fold$i.jpg")
            if(original.exists())original else java.io.File(app.cacheDir,"preview$i.jpg").apply{
                val bitmap=Bitmap.createBitmap(size.first,size.second,Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(0xff3a5678.toInt())
                outputStream().use{bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)}
            }
        }
        val names=listOf("@NTE_GL","@Miresi_en","@Ananta_EN")
        val captions=listOf("NTE V1.6 Fan Creation Event: Enter to Win $1,000 + Annulith x6,480!",
            "Introducing MIRESI’s special cosplayers coming to Comiket 109!","“Hi! I’m Garm, leader of DK9! If the job needs lightning speed and hard punches, leave it to us!”")
        for(i in names.indices){
            val item=JSONObject().put("url",android.net.Uri.fromFile(files[i]).toString()).put("type","image")
            val media=JSONArray().put(item)
            if(i==0)media.put(item)
            posts.put(JSONObject().put("id","sample$i").put("time",listOf(1797487200000L,1797483601000L,1797476460000L)[i])
                .put("channel",listOf("NTE","Miresi","Ananta")[i]).put("author",names[i]).put("media",media).put("text",captions[i])
                .put("metrics",JSONObject()).put("links",JSONArray()))
        }
        if(channels)posts.put(JSONObject().put("id","sample3").put("time",1796961770000L)
            .put("channel","ReCadence").put("author","@ReCadence_EN").put("displayName","Rewinding Cadence")
            .put("text","Pre-register for Rewinding Cadence, a new time-loop RPG")
            .put("media",JSONArray()).put("links",JSONArray()).put("metrics",JSONObject().put("likes",20).put("views",2379)))
        java.io.File(app.filesDir,Offline.key(ARCHIVE)).writeText(JSONObject().put("posts",posts).toString())
        if(!androidx.work.WorkManager.isInitialized())androidx.work.WorkManager.initialize(app,androidx.work.Configuration.Builder().build())
        val controller=Robolectric.buildActivity(Reader::class.java).setup()
        val a=controller.get()
        val main=Shadows.shadowOf(Looper.getMainLooper())
        val io=Reader::class.java.getDeclaredField("io").apply{isAccessible=true}.get(a) as ExecutorService
        val panel=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        fun layout(){
            main.idleFor(80,java.util.concurrent.TimeUnit.MILLISECONDS)
            panel.measure(View.MeasureSpec.makeMeasureSpec(744,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(830,View.MeasureSpec.EXACTLY))
            panel.layout(0,0,744,830)
        }
        repeat(3){io.submit{}.get();layout()}
        val feed=panel.walk().filterIsInstance<RecyclerView>().first()
        if(channels){
            panel.walk().filterIsInstance<TextView>().first{it.text=="channels"}.performClick()
            repeat(3){io.submit{}.get();layout()}
            assertTrue(panel.walk().filterIsInstance<ChannelShelf>().single().isShown)
            assertFalse(feed.clipToPadding)
            assertTrue(feed.paddingBottom>=80)
            val dock=panel.walk().filterIsInstance<android.widget.HorizontalScrollView>().first{it.walk().filterIsInstance<TextView>().any{v->v.text=="channels"}}
            assertTrue(dock.background.alpha in 1..254)
            assertSame(dock.parent,feed.parent.parent)
        }
        assertEquals(if(channels)4 else 3,feed.adapter!!.itemCount)
        val tiles=(0..2).map{feed.layoutManager!!.findViewByPosition(it) as Tile}
        val images=tiles.map{it.thumbnail.walk().filterIsInstance<android.widget.ImageView>().first()}
        for(i in 1..80){
            if(images.all{it.drawable!=null})break
            Thread.sleep(20);layout()
        }
        images.forEachIndexed{i,image->
            assertEquals(android.widget.ImageView.ScaleType.FIT_CENTER,image.scaleType)
            if(image.drawable==null)image.setImageBitmap(android.graphics.BitmapFactory.decodeFile(files[i].path))
        }
        layout()
        if(channels){
            val bg=panel.background as Ribbon
            bg.setBounds(0,0,744,830)
            bg.warm()
            assertTrue(bg.frozen)
        }
        val out=Bitmap.createBitmap(744,830,Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(out))
        val dest=java.io.File("build/reports/zwielicht/"+if(channels)"channels-fluent.png" else "fold.png")
        dest.parentFile?.mkdirs()
        dest.outputStream().use{out.compress(Bitmap.CompressFormat.PNG,100,it)}
        assertTrue(tiles[0].thumbnail.height>tiles[0].width*2)
        assertTrue(tiles[2].thumbnail.height>tiles[2].width*1.5f)
        assertTrue(panel.walk().filterIsInstance<TextView>().first{it.text.startsWith("Archive")}.width<200)
        if(channels){
            fun pick(name:String,count:Int){
                val shelf=panel.walk().filterIsInstance<ChannelShelf>().single()
                val caption="$name, $count "+if(count==1)"post" else "posts"
                val target=shelf.walk().first{it.contentDescription==caption}
                target.performClick()
                repeat(3){io.submit{}.get();layout()}
                assertEquals(count,feed.adapter!!.itemCount)
                assertTrue(shelf.walk().first{it.contentDescription==caption}.isSelected)
            }
            pick("Ananta",1)
            assertTrue(feed.walk().filterIsInstance<TextView>().any{it.text=="@Ananta_EN"})
            pick("Rewinding Cadence",1)
            assertTrue(feed.walk().filterIsInstance<TextView>().any{it.text=="@ReCadence_EN"})
            pick("All",4)
            panel.walk().first{it.contentDescription=="Post type, All posts"}.performClick()
            ShadowAlertDialog.getLatestAlertDialog().listView.performItemClick(null,5,5L)
            repeat(3){io.submit{}.get();layout()}
            assertEquals(1,feed.adapter!!.itemCount)
            pick("Ananta",0)
            pick("All",1)
            controller.pause().stop().destroy()
            return
        }
        tiles[0].thumbnail.performClick()
        layout()
        val stage=panel.walk().filterIsInstance<MediaStage>().first()
        assertTrue(stage.hasNext)
        stage.vertical!!(1);layout()
        assertFalse(stage.hasNext)
        assertFalse(panel.walk().any{it is Filmstrip})
        stage.vertical!!(-1);layout()
        assertTrue(stage.hasNext)
        assertTrue(panel.walk().any{it is Filmstrip})
        controller.pause().stop().destroy()
    }
}
