package org.lichtkreis.rss

import android.graphics.*
import java.io.File
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArchiveTest {
    @Test fun initialGroupAndLegacyPlacements(){
        val c=RuntimeEnvironment.getApplication()
        c.prefs().edit().clear().commit()
        assertEquals(listOf(ARCHIVE),c.sources())
        assertEquals(listOf(ARCHIVE_GROUP),Subscriptions.folders(c))
        val panel=FeedPanel(c,{},{},{},{},{},{})
        assertEquals(6,panel.list.count)
        var selected=""
        panel.openChannel={selected=it}
        panel.list.performItemClick(null,3,3L)
        assertEquals(Publications.archive[2].key,selected)
        val legacy=Subscription(ARCHIVE,"Personal",alerts=false,pinned=true)
        c.prefs().edit().putString("sub:$ARCHIVE",legacy.json().toString()).commit()
        assertEquals(legacy.copy(folder=ARCHIVE_GROUP),Subscription.read(c,ARCHIVE))
        c.prefs().edit().putString("sub:$ARCHIVE",legacy.copy(folder="News").json().toString()).commit()
        assertEquals("News",Subscription.read(c,ARCHIVE).folder)
        Subscriptions.save(c,listOf(legacy))
        assertEquals(legacy,Subscription.read(c,ARCHIVE))
        Subscriptions.remove(c,ARCHIVE)
        assertTrue(c.sources().isEmpty())
    }
    @Test fun publicationAndPostType(){
        val c=RuntimeEnvironment.getApplication()
        c.prefs().edit().clear().commit()
        val posts=JSONArray()
        for((i,source) in listOf("NTE","ReCadence","ReCadence","Ananta","Miresi").withIndex()){
            val media=JSONArray()
            if(i<2)media.put(JSONObject().put("type","video").put("url","https://example.org/$i.mp4"))
            if(i==0 || i==3)media.put(JSONObject().put("type","image").put("url","https://example.org/a.jpg"))
            posts.put(JSONObject().put("id","x$i").put("channel",source).put("text","Story $i")
                .put("author",if(i==1)"@other" else "@$source").put("media",media))
        }
        File(c.filesDir,Offline.key(ARCHIVE)).writeText(JSONObject().put("posts",posts).toString())
        val id=Publications.archive.last().key
        fun page(type:PostType,sel:String="")=Publications.page(c,"channels",sel,"",ARCHIVE_GROUP,null,type)
        val list=page(PostType.ALL,id)
        assertEquals(listOf("All","Ananta","Miresi","Neverness to Everness","Rewinding Cadence"),list.choices.map{it.name})
        assertEquals(listOf(5,1,1,1,2),list.choices.map{it.count})
        assertEquals(2,list.items.size)
        assertEquals("@other",page(PostType.VIDEOS,id).items.single().getString("author"))
        assertEquals(listOf(5,3,1,1,1,2),PostType.entries.map{page(it).items.size})
        assertEquals(5,Publications.page(c,"latest",id,"",null,null,PostType.ALL).items.size)
        assertEquals(0,page(PostType.IMAGES,id).items.size)
        assertEquals(id,page(PostType.IMAGES,id).active)
    }
    @Test fun transitionFramesAndShortClips(){
        fun solid(color:Int)=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).apply{eraseColor(color)}
        assertTrue(VideoCovers.blank(solid(Color.BLACK)))
        assertTrue(VideoCovers.blank(solid(0xfff6f7fe.toInt())))
        val later=solid(Color.MAGENTA)
        val calls=mutableListOf<Long>()
        assertSame(later,VideoCovers.choose(24000){t->calls.add(t);if(t==2000L)solid(Color.WHITE) else later})
        assertEquals(listOf(2000L,5000L),calls)
        assertNull(VideoCovers.choose(700){solid(Color.BLACK)})
        assertEquals(listOf(300L,600L),VideoCovers.times(900))
        assertSame(later,VideoCovers.choose(900){assertEquals(300L,it);later})
    }
    @Test fun boundedSeeks(){
        val block=256*1024
        var count=0
        val reader=RangeVideo{a,b->
            count++
            assertEquals(block.toLong(),b-a+1)
            (100L*block) to ByteArray(block){(a/block).toByte()}
        }
        val buffer=ByteArray(8)
        assertEquals(100L*block,reader.size)
        assertEquals(8,reader.readAt(block-2L,buffer,0,8))
        assertEquals(0,buffer[1].toInt())
        assertEquals(1,buffer[2].toInt())
        assertEquals(6,reader.readAt(block.toLong(),buffer,2,6))
        assertEquals(1,buffer[2].toInt())
        assertEquals(2,count)
        for(i in 2..15)assertEquals(8,reader.readAt(i.toLong()*block,buffer,0,8))
        assertEquals(-1,reader.readAt(16L*block,buffer,0,8))
        assertEquals(16,count)
        reader.close()
        assertEquals(-1,RangeVideo{_,_->error("Range refused")}.readAt(0,buffer,0,8))
    }
    @Test fun attachedBackgroundPreparesOffThread(){
        val c=RuntimeEnvironment.getApplication()
        val host=android.widget.FrameLayout(c)
        val output=Bitmap.createBitmap(380,800,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(output)
        for(i in 0..3){
            val bg=Ribbon(Metro(fluent=true,backdrop=i,waves=false))
            host.background=bg
            bg.setBounds(0,0,380,800)
            bg.draw(canvas)
            for(n in 0..200){
                if(bg.frozen)break
                Thread.sleep(10)
            }
            assertTrue(bg.frozen)
            bg.draw(canvas)
            assertNotEquals(output.getPixel(30,30),output.getPixel(310,680))
            assertEquals(0L,bg.elapsed)
        }
    }
    @Test fun frozenFoldScenes(){
        val output=Bitmap.createBitmap(1848,2048,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(output)
        val report=File("build/reports/zwielicht/static-times.txt")
        requireNotNull(report.parentFile).mkdirs()
        report.writeText("Robolectric software canvas, median redraw in microseconds, 1848 by 2048\n")
        for(i in 0..1){
            val scene=Ribbon(Metro(fluent=true,backdrop=i,waves=false))
            scene.setBounds(0,0,1848,2048)
            fun measure()=List(5){val start=System.nanoTime();scene.draw(canvas);(System.nanoTime()-start)/1000}.sorted()[2]
            val direct=measure()
            val before=output.getPixel(835,875)
            scene.warm()
            assertTrue(scene.frozen)
            val cached=measure()
            assertEquals(before,output.getPixel(835,875))
            report.appendText("${listOf("Ribbons","Aurora")[i]} direct=$direct cached=$cached\n")
            scene.setBounds(0,0,700,1650)
            assertFalse(scene.frozen)
        }
    }
}
