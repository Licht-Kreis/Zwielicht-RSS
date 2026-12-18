package org.lichtkreis.rss

import android.app.Activity
import android.graphics.*
import android.view.View
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MilestoneTest{
    private val c=RuntimeEnvironment.getApplication()
    @Before fun reset(){c.prefs().edit().clear().commit()}
    @Test fun powerAndSchedule(){
        assertEquals(15,Schedule.effective(60,15,0,1))
        assertEquals(120,Schedule.effective(60,-1,0,2))
        assertEquals(90,Schedule.effective(60,-2,180,1))
        assertEquals(60,Schedule.effective(60,-2,0,0))
        assertEquals(0,Schedule.effective(0,30,0,0))
        assertEquals(0,Schedule.effective(60,0,0,0))
        assertEquals(0,Schedule.effective(60,30,0,3))
        assertFalse(Schedule.due(100000,1000,15))
        assertTrue(Schedule.due(901000,1000,15))
        assertFalse(Schedule.due(901000,1000,0))
    }
    @Test fun connectivity(){
        assertNotNull(Schedule.networkBlock(false,false,false,false,true))
        assertNotNull(Schedule.networkBlock(true,false,false,true,true))
        assertNotNull(Schedule.networkBlock(true,true,true,true,false))
        assertNull(Schedule.networkBlock(true,true,false,true,false))
        assertNull(Schedule.networkBlock(true,false,true,false,true))
    }
    @Test fun energySaver(){
        val manager=c.getSystemService(android.os.PowerManager::class.java)
        Shadows.shadowOf(manager).setIsPowerSaveMode(true)
        assertEquals("Battery Saver",Schedule.blocked(c))
        c.prefs().edit().putBoolean("respectSaver",false).commit()
        assertNotEquals("Battery Saver",Schedule.blocked(c))
        Shadows.shadowOf(manager).setIsPowerSaveMode(false)
    }
    @Test fun customIntervals(){
        val custom=Subscription("https://example.org",period=30)
        Subscriptions.save(c,listOf(custom))
        assertEquals(custom,Subscription.read(c,custom.url))
        assertEquals(30,Schedule.tick(c,180))
        c.prefs().edit().putInt("plugged",1).commit()
        assertEquals(15,Schedule.tick(c,180))
        Subscriptions.save(c,listOf(custom.copy(period=-2)))
        Subscriptions.record(c,custom.url,JSONObject().put("cadence",180))
        assertEquals(180,Subscriptions.health(c,custom.url).getInt("cadence"))
        assertEquals(15,Schedule.tick(c,180))
    }
    @Test fun alertsStayBounded(){
        repeat(105){Journal.add(c,"$it","hello","body","https://example.org")}
        Journal.add(c,"104","updated","body","file:///x")
        val items=Journal.entries(c)
        assertEquals(100,items.size)
        assertEquals("updated",items.first().getString("title"))
        assertEquals("",items.first().getString("link"))
        assertEquals("5",items.last().getString("key"))
        Journal.clear(c);assertTrue(Journal.entries(c).isEmpty())
    }
    @Test fun independentLimits(){
        c.prefs().edit().putInt("imageCache",64).putInt("videoCache",512).commit()
        assertEquals(64*Offline.MB,BrowsingCache.limit(c,"imageCache"))
        assertEquals(512*Offline.MB,BrowsingCache.limit(c,"videoCache"))
        assertEquals(256,Offline.limit(c))
    }
    @Test fun foldProfiles(){
        c.prefs().edit().putInt("columns",2).putString("layout","LIST").commit()
        assertEquals(2,Metro.load(c).columns)
        Metro(columns=1,density=2).save(c);Layout.SQUARE.save(c)
        RuntimeEnvironment.setQualifiers("w744dp-h830dp-mdpi")
        assertEquals(Layout.LIST,Layout.read(c))
        Metro(columns=4,density=0).save(c);Layout.MASONRY.save(c)
        RuntimeEnvironment.setQualifiers("w390dp-h844dp-mdpi")
        assertEquals(1,Metro.load(c).columns);assertEquals(2,Metro.load(c).density)
        assertEquals(Layout.SQUARE,Layout.read(c))
        RuntimeEnvironment.setQualifiers("w744dp-h830dp-mdpi")
        assertEquals(4,Metro.load(c).columns);assertEquals(Layout.MASONRY,Layout.read(c))
    }
    @Test fun seamlessMotion(){
        val out=File("build/reports/zwielicht/motion").apply{mkdirs()}
        val ribbon=Ribbon(Metro(fluent=true,waves=true))
        val aurora=Ribbon(Metro(fluent=true,waves=true,backdrop=1))
        val bitmap=Bitmap.createBitmap(768,864,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        fun frame(ms:Long){
            for((i,art) in listOf(ribbon,aurora).withIndex()){
                art.setBounds(0,i*432,768,i*432+432);art.elapsed=ms;art.draw(canvas)
            }
        }
        frame(0)
        val start=bitmap.copy(Bitmap.Config.ARGB_8888,false)
        frame(3000);assertFalse(start.sameAs(bitmap))
        frame(84000);assertTrue(start.sameAs(bitmap))
        if(System.getenv("RENDER_MOTION")=="1"){
            repeat(200){n->
                frame(50L*n)
                File(out,"%03d.jpg".format(n)).outputStream().use{bitmap.compress(Bitmap.CompressFormat.JPEG,96,it)}
            }
        }
    }
}
