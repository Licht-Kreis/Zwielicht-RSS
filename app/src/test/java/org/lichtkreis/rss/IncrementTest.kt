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
    @Test fun independentControls(){
        c.prefs().edit().clear().commit()
        val base=Metro.load(c)
        assertEquals(0,base.metroArt)
        assertTrue(base.liveTiles && !base.sideways && base.seconds==8)
        val city=base.copy(metroArt=1,citySpeed=145,sideways=true,seconds=13,backdrop=3,waves=true)
        city.save(c)
        assertEquals(city,Metro.load(c))
        assertTrue(city.animated && city.cycle)
        assertFalse(city.copy(cityMotion=false).animated)
        assertFalse(city.copy(metroArt=3).animated)
        assertFalse(city.copy(motion=Motion.REDUCED).cycle)
        assertFalse(city.copy(liveTiles=false).cycle)
        city.copy(fluent=true).save(c)
        val fluent=Metro.load(c)
        assertFalse(fluent.cycle || fluent.animated)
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
            Metro(sideways=left).save(c)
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
            assertNull(tile.live)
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
        if(export)demo()
    }
    // Optional motion proof with local synthetic gallery art and condensed waits.
    private fun demo(){
        val frames=File(folder,"frames").apply{mkdirs()}
        val output=Bitmap.createBitmap(1000,1080,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(output)
        val text=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE;textSize=32f;typeface=Typeface.create("sans-serif-light",0)}
        val cities=List(2){scene(it).apply{setBounds(14+494*it,16,492+494*it,482)}}
        val covers=List(4){i->Bitmap.createBitmap(458,416,Bitmap.Config.ARGB_8888).also{
            scene(i+4).apply{setBounds(0,0,it.width,it.height);draw(Canvas(it))}
        }}
        val cards=List(2){i->
            Metro(accent=gold,sideways=i==1).save(c)
            val card=Tile(c,false)
            val p=JSONObject(post.toString()).put("displayName",if(i==0)"Slide up" else "Slide left")
                .put("date","Metro live tiles").put("handle","@zwielicht")
            p.getJSONObject("card").put("aspect",458.0/416)
            card.bind(p,{}){}
            ((card.thumbnail as FrameLayout).getChildAt(0) as ImageView).setImageBitmap(covers[i*2])
            layout(card,238)
            card
        }
        val ease=PathInterpolator(.22f,.75f,.23f,1f)
        repeat(160){n->
            canvas.drawColor(0xff04060a.toInt())
            cards.forEachIndexed{i,card->
                cities[i].apply{elapsed=n*50L;draw(canvas)}
                canvas.drawText(designs[i],38f+494*i,66f,text)
                val live=card.live!!
                val t=n-24-13*i
                if(t>=0 && t%46<=11){
                    if(t%46==0){
                        val next=(1+t/46)%3
                        live.prepare(ImageView(c).apply{scaleType=ImageView.ScaleType.FIT_CENTER;setImageBitmap(covers[(next+i*2)%4])},next)
                        layout(card,238)
                    }
                    live.position(ease.getInterpolation((t%46/10.2f).coerceAtMost(1f)))
                    if(t%46==11)live.selected()
                }
                canvas.save();canvas.translate(16f+494*i,496f);canvas.scale(2f,2f);card.draw(canvas);canvas.restore()
            }
            File(frames,"%03d.jpg".format(java.util.Locale.US,n)).outputStream().use{output.compress(Bitmap.CompressFormat.JPEG,96,it)}
        }
        cards.forEach{it.recycle()}
    }
}
