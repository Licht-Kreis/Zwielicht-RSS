package org.lichtkreis.rss

import android.app.Activity
import android.graphics.*
import android.view.View.MeasureSpec.*
import android.view.animation.PathInterpolator
import android.widget.*
import java.io.File
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w390dp-h844dp-mdpi")
class IncrementTest {
    private val c by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }
    private val gold=0xffffcc54.toInt()
    private val folder=File("build/reports/zwielicht")
    private val post=JSONObject("""{"id":"gallery","displayName":"Zwielicht","author":"Zwielicht",
        "card":{"index":0,"aspect":1},"media":[{"url":"first"},{"url":"second"},{"url":"third"}]}""")
    private val designs=listOf("Skyline","Transit","Prism","Mosaic","Ribbons","Aurora","Dusk","Ink")
    private fun scene(i:Int)=Ribbon(Metro(accent=gold,fluent=i>=4,metroArt=if(i<4)i+1 else 0,backdrop=i%4,waves=true))
    private fun layout(tile:Tile,w:Int=320){
        tile.measure(makeMeasureSpec(w,EXACTLY),makeMeasureSpec(0,UNSPECIFIED))
        tile.layout(0,0,w,tile.measuredHeight)
    }
    @Test fun directionDrawsAreBoundedAndNeverRepeat(){
        val rng=kotlin.random.Random(42)
        var last=TileDirection.RANDOM
        val observed=mutableSetOf<TileDirection>()
        repeat(80){
            val pick=TileDirection.RANDOM.choose(last,rng)
            assertNotEquals(last,pick)
            assertEquals(pick,pick.choose(last,rng))
            observed.add(pick)
            last=pick
        }
        assertEquals(TileDirection.entries.drop(1).toSet(),observed)
    }
    @Test fun previousPreferencesAndPortableBackup(){
        val prefs=c.prefs()
        prefs.edit().clear().putBoolean("sideways",true).putBoolean("liveTiles",false)
            .putInt("tileSeconds",12).commit()
        val previous=Metro.load(c)
        assertEquals(TileDirection.LEFT,previous.tileDirection)
        assertFalse(previous.cycle)
        assertEquals(12,previous.seconds)
        val updated=previous.copy(fluent=true,liveTiles=true,tileEffect=TileEffect.SHUFFLE,tileDirection=TileDirection.DOWN)
        updated.save(c)
        assertFalse(prefs.contains("sideways"))
        assertEquals(updated,Metro.load(c))
        val data=java.io.ByteArrayOutputStream()
        Portable.export(c,data)
        java.util.zip.ZipInputStream(data.toByteArray().inputStream()).use{zip->
            assertEquals("settings.json",zip.nextEntry.name)
            val settings=JSONObject(zip.readBytes().toString(Charsets.UTF_8)).getJSONObject("settings")
            assertEquals("SHUFFLE",settings.getString("tileEffect"))
            assertEquals("DOWN",settings.getString("tileDirection"))
        }
    }
    @Test fun bothThemesFollowTheVisibleFace(){
        for(fluent in listOf(false,true))for(square in listOf(false,true))
            for(effect in listOf(TileEffect.SLIDE,TileEffect.TURNSTILE))for(dir in TileDirection.entries.drop(1)){
                Metro(fluent=fluent,tileDirection=dir,tileEffect=effect).save(c)
                val tile=Tile(c,square)
                var opened=-1
                tile.bind(post,{}){opened=it}
                layout(tile)
                val frame=tile.thumbnail as FrameLayout
                val start=frame.getChildAt(0)
                val height=tile.height
                val live=requireNotNull(tile.live)
                tile.running(true)
                for(p in listOf(.3f,.7f)){
                    val view=ImageView(c)
                    live.prepare(view,1)
                    layout(tile)
                    live.position(p)
                    assertEquals(height,tile.height)
                    assertEquals(dir.dx*frame.width*(p-1),view.translationX,.01f)
                    assertEquals(dir.dy*frame.height*(p-1),view.translationY,.01f)
                    val turning=effect==TileEffect.TURNSTILE
                    assertEquals(turning && dir.dx!=0,view.rotationY!=0f)
                    assertEquals(turning && dir.dy!=0,view.rotationX!=0f)
                    frame.performClick()
                    assertEquals(if(p<.5f)0 else 1,opened)
                    assertEquals(2,frame.childCount)
                    val selected=frame.getChildAt(0)
                    assertEquals(0f,selected.rotationX,0f)
                    assertEquals(0f,selected.rotationY,0f)
                    assertEquals(1f,selected.alpha,0f)
                    assertEquals(0f,selected.translationX,0f)
                    assertEquals(0f,selected.translationY,0f)
                }
                live.prepare(ImageView(c),2)
                live.position(.6f)
                tile.running(false)
                assertEquals(2,live.selected())
                tile.recycle()
                assertSame(start,frame.getChildAt(0))
                assertEquals(2,frame.childCount)
            }
    }
    @Test fun tileControlsAreIndependentOfPageMotion(){
        for(fluent in listOf(false,true)){
            Metro(fluent=fluent,motion=Motion.SLIDE).save(c)
            val panel=SettingsPanel(c,{},{},{},{})
            fun tap(label:String){
                val hits=ArrayList<android.view.View>()
                panel.findViewsWithText(hits,label,android.view.View.FIND_VIEWS_WITH_TEXT)
                hits.filterIsInstance<TextView>().first{it.text==label}.performClick()
            }
            tap("Turnstile")
            assertEquals(TileEffect.TURNSTILE,Metro.load(c).tileEffect)
            tap("Shuffle")
            assertEquals(TileEffect.SHUFFLE,Metro.load(c).tileEffect)
            assertEquals(Motion.SLIDE,Metro.load(c).motion)
            tap("Rotate gallery covers")
            assertFalse(Metro.load(c).cycle)
        }
    }
    @Test fun scheduledRotationLoadsTheNextPosterInBothThemes(){
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        val host=controller.get()
        val main=Shadows.shadowOf(android.os.Looper.getMainLooper())
        try{
            for(fluent in listOf(false,true)){
                Metro(fluent=fluent,seconds=4,tileEffect=if(fluent)TileEffect.SLIDE else TileEffect.TURNSTILE).save(host)
                val frame=FrameLayout(host)
                frame.tag="gallery timer"
                val first=ImageView(host)
                frame.addView(first,240,240)
                host.setContentView(frame,FrameLayout.LayoutParams(240,240))
                controller.windowFocusChanged(true)
                main.idle()
                val items=JSONArray().put(JSONObject().put("url","cover"))
                    .put(JSONObject().put("type","video").put("poster","android.resource://"+host.packageName+"/drawable/preview_fluent"))
                var visible=0
                val live=LiveCover(frame,items,Metro.load(host),0){visible=it}
                live.running(true)
                main.idleFor(2,java.util.concurrent.TimeUnit.SECONDS)
                assertEquals(0,visible)
                main.idleFor(4,java.util.concurrent.TimeUnit.SECONDS)
                for(i in 1..80){
                    if(visible==1)break
                    Thread.sleep(15)
                    main.idleFor(100,java.util.concurrent.TimeUnit.MILLISECONDS)
                }
                assertEquals("Visible poster in fluent=$fluent",1,visible)
                assertEquals(1,live.selected())
                live.running(false)
                main.idleFor(12,java.util.concurrent.TimeUnit.SECONDS)
                assertEquals(1,visible)
                live.reset()
                assertSame(first,frame.getChildAt(0))
            }
        }finally{controller.pause().stop().destroy()}
    }
    @Test fun independentControls(){
        c.prefs().edit().clear().commit()
        val base=Metro.load(c)
        assertEquals(0,base.metroArt)
        assertTrue(base.liveTiles && base.tileDirection==TileDirection.RANDOM && base.seconds==8)
        val city=base.copy(metroArt=1,citySpeed=145,tileDirection=TileDirection.LEFT,seconds=13,backdrop=3,waves=true)
        city.save(c)
        assertEquals(city,Metro.load(c))
        assertTrue(city.animated && city.cycle)
        assertFalse(city.copy(cityMotion=false).animated)
        assertFalse(city.copy(metroArt=3).animated)
        assertFalse(city.copy(motion=Motion.REDUCED).cycle)
        assertFalse(city.copy(liveTiles=false).cycle)
        city.copy(fluent=true).save(c)
        val fluent=Metro.load(c)
        assertTrue(fluent.cycle)
        assertFalse(fluent.animated)
        assertEquals(city,fluent.copy(fluent=false))
    }
    @Test fun postersAndWraparound(){
        val a=JSONArray("""[{"url":"a"},{"type":"video","url":"movie"},{"type":"video","poster":"poster"},{"url":null}]""")
        assertEquals(2,LiveCover.next(a,0,0))
        assertEquals(0,LiveCover.next(a,2,2))
        assertNull(LiveCover.next(JSONArray("""[{"url":"a"},{"type":"video","url":"movie"}]"""),0,0))
    }
    @Test fun tapFollowsTheSlideAndRecycleRestoresCover(){
        for(left in listOf(false,true))for(square in listOf(true,false)){
            Metro(tileDirection=if(left)TileDirection.LEFT else TileDirection.UP).save(c)
            val tile=Tile(c,square)
            var opened=-1
            tile.bind(post,{}){opened=it}
            layout(tile)
            val frame=tile.thumbnail as FrameLayout
            val initial=frame.getChildAt(0)
            val height=tile.height
            val live=tile.live!!
            tile.running(true)
            for(p in listOf(.24f,.76f)){
                val other=ImageView(c).apply{setImageBitmap(Bitmap.createBitmap(23,68,Bitmap.Config.ARGB_8888))}
                live.prepare(other,1)
                layout(tile)
                live.position(p)
                assertEquals(height,tile.height)
                assertTrue(if(left)other.translationX>0 && other.translationY==0f else other.translationY>0 && other.translationX==0f)
                val expected=if(p<.5f)0 else 1
                assertEquals("Open image ${expected+1} of 3 from Zwielicht",frame.contentDescription)
                frame.performClick()
                assertEquals(expected,opened)
                assertEquals(2,frame.childCount)
            }
            live.prepare(ImageView(c),2)
            live.position(.22f)
            tile.running(false)
            assertEquals(2,frame.childCount)
            assertEquals(1,live.selected())
            tile.recycle()
            assertSame(initial,frame.getChildAt(0))
            assertEquals(2,frame.childCount)
            Metro(fluent=true).save(c)
            tile.bind(post,{}){opened=it}
            assertNotNull(tile.live)
            frame.performClick()
            assertEquals(0,opened)
        }
    }
    @Test fun wallpaperAtFoldSize(){
        val export=System.getenv("RENDER_FOLD")=="1"
        val bitmap=Bitmap.createBitmap(1848,2048,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        folder.mkdirs()
        for((i,name) in designs.withIndex()){
            val art=scene(i)
            art.setBounds(0,0,bitmap.width,bitmap.height)
            fun sample(ms:Long):List<Int>{
                art.elapsed=ms
                bitmap.eraseColor(Color.TRANSPARENT)
                art.draw(canvas)
                return (0 until bitmap.width step 17).flatMap{x->(0 until bitmap.height step 19).map{y->bitmap.getPixel(x,y)}}
            }
            val start=sample(0L)
            assertTrue(name,start.all{Color.alpha(it)==255} && start.distinct().size>16)
            assertEquals(name,i%4<2,start!=sample(5100L))
            if(export)File(folder,"$name.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
            art.setBounds(0,0,1080,2048)
            art.draw(canvas)
        }
        bitmap.recycle()
        if(export || System.getenv("RENDER_TILES")=="1")demo()
    }
    // Optional motion proof with local synthetic gallery art and condensed waits.
    private fun demo(){
        val frames=File(folder,"frames").apply{mkdirs()}
        val out=Bitmap.createBitmap(1000,756,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(out)
        val text=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE}
        val sky=scene(4).apply{setBounds(500,0,1000,756)}
        val covers=List(4){i->Bitmap.createBitmap(456,400,Bitmap.Config.ARGB_8888).also{
            scene(listOf(0,4,2,5)[i]).apply{setBounds(0,0,it.width,it.height);draw(Canvas(it))}
        }}
        val cards=List(2){i->
            Metro(fluent=i==1,accent=if(i==0)gold else 0xff82d3ff.toInt(),
                tileEffect=if(i==0)TileEffect.TURNSTILE else TileEffect.SLIDE).save(c)
            val card=Tile(c,false)
            val p=JSONObject(post.toString()).put("displayName","Zwielicht RSS").put("handle","@lichtkreis").put("time",1797948000000L)
            p.getJSONArray("media").put(JSONObject().put("url","fourth"))
            p.getJSONObject("card").put("aspect",456.0/400)
            card.bind(p,{}){}
            ((card.thumbnail as FrameLayout).getChildAt(0) as ImageView).setImageBitmap(covers[i*2])
            layout(card,236)
            card
        }
        val ease=listOf(PathInterpolator(.42f,0f,.28f,1f),PathInterpolator(.22f,.75f,.23f,1f))
        repeat(252){n->
            canvas.drawColor(Color.BLACK)
            sky.apply{elapsed=n*1000L/30;draw(canvas)}
            cards.forEachIndexed{i,card->
                val x=i*500f
                text.color=if(i==0)gold else 0xff82d3ff.toInt()
                text.textSize=22f;text.typeface=Typeface.create("sans-serif-medium",0)
                canvas.drawText(if(i==0)"METRO" else "Fluent",x+24,46f,text)
                text.textSize=52f;text.typeface=Typeface.create(if(i==0)"sans-serif-light" else "sans-serif-medium",0)
                text.color=Color.WHITE
                canvas.drawText(if(i==0)"turnstile" else "Slide",x+22,112f,text)
                val live=card.live!!
                val t=n-22-7*i
                val duration=if(i==0)640f else 510f
                if(t>=0 && t/56<4 && t%56<=20){
                    if(t%56==0){
                        val next=(1+t/56)%4
                        live.prepare(ImageView(c).apply{scaleType=ImageView.ScaleType.FIT_CENTER;setImageBitmap(covers[(next+i*2)%4])},next)
                        layout(card,236)
                    }
                    live.position(ease[i].getInterpolation((t%56*1000f/30/duration).coerceAtMost(1f)))
                    if(t%56==20)live.selected()
                }
                canvas.save();canvas.translate(x+14,144f);canvas.scale(2f,2f);card.draw(canvas);canvas.restore()
            }
            File(frames,"%03d.jpg".format(java.util.Locale.US,n)).outputStream().use{out.compress(Bitmap.CompressFormat.JPEG,95,it)}
        }
        cards.forEach{it.recycle()}
    }
}
