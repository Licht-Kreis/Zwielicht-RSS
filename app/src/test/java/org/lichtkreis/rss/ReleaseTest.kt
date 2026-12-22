package org.lichtkreis.rss

import android.app.DownloadManager
import android.widget.TextView
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import java.io.*
import java.util.zip.*

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk=[34])
class ReleaseTest{
    private val app=RuntimeEnvironment.getApplication()
    private val reading=File(app.filesDir,"reading.json")
    private val photo="https://example.org/photo.jpg"

    @Before fun reset(){
        app.prefs().edit().clear().commit()
        reading.delete()
        Offline.folder(app).deleteRecursively()
        app.getSharedPreferences("positions",0).edit().clear().commit()
    }
    @Test fun restoresOriginal015Fixture(){
        // Synthetic library exported by the unmodified 0.15.0 Portable.export.
        val old=javaClass.getResourceAsStream("/portable-015.fixture")!!
        val snapshot=old.use{Portable.stage(app,it)}
        Portable.install(app,snapshot)
        assertEquals("Games",Subscription.read(app,"https://example.org/rss").folder)
        assertEquals("Studio",app.favorites().getString("@studio"))
        assertTrue(Metro.load(app).fluent)
        assertTrue(app.prefs().getString("collections","")!!.contains("Updates"))
        assertEquals(1,Journal.entries(app).size)
        assertEquals(12345L,app.getSharedPreferences("positions",0).getLong(Offline.key(photo),0))
        assertEquals("42",Store.timeline(app,"saved","").getJSONArray("rows").getJSONObject(0).getString("id"))
        assertEquals(0,Store.timeline(app,"unread","").getJSONArray("rows").length())
        assertEquals(1,Store.activity(app).getJSONObject("2026-12-17").getInt("read"))
        assertEquals("image bytes",File(Offline.folder(app),Offline.key(photo)).readText())
    }
    @Test fun portableRoundTrip(){
        Metro(fluent=true,size=ReadingSize.EXTRA,motion=Motion.REDUCED,tileEffect=TileEffect.SHUFFLE,tileDirection=TileDirection.DOWN).save(app)
        Layout.MASONRY.save(app)
        val feed=Subscription("https://example.org/rss","Studio","Games",false,60)
        Subscriptions.save(app,listOf(feed))
        app.favorite("@studio","Studio")
        Journal.add(app,"item","Title","Body","https://example.org/item")
        app.prefs().edit().putString("onlyAlerts","@studio").putString("noAlerts","@news")
            .putString("collections","""[{"name":"Updates","terms":"art"}]""").putBoolean("contrast",true).commit()
        app.getSharedPreferences("positions",0).edit().putLong(Offline.key(photo),12345).commit()
        val key=Offline.key(feed.url)
        val post=JSONObject().put("origin",key).put("id","42").put("author","Studio").put("text","Photo")
            .put("links",JSONArray()).put("metrics",JSONObject()).put("time",1700000000000L)
            .put("media",JSONArray().put(JSONObject().put("type","image").put("url",photo)))
        File(app.filesDir,key).writeText(JSONObject().put("posts",JSONArray().put(post)).toString())
        for(field in listOf("saved","read"))Core.call("reading","library" to reading.path,"posts" to JSONArray().put(post),
            "field" to field,"value" to true,"day" to "2026-12-17")
        val file=File(Offline.folder(app).apply{mkdirs()},Offline.key(photo))
        file.writeText("image bytes")
        val zip=ByteArrayOutputStream()
        Portable.export(app,zip)
        val snapshot=Portable.stage(app,zip.toByteArray().inputStream())
        assertTrue(snapshot.summary.contains("1 saved"))
        reading.delete();file.delete();File(app.filesDir,key).delete()
        app.prefs().edit().clear().putBoolean("asked",true).commit()
        app.getSharedPreferences("positions",0).edit().clear().commit()
        Portable.install(app,snapshot)
        assertEquals(feed,Subscription.read(app,feed.url))
        assertEquals("Studio",app.favorites().getString("@studio"))
        assertEquals("@news",app.prefs().getString("noAlerts",""))
        assertEquals(1,Journal.entries(app).size)
        assertTrue(Metro.load(app).reduced)
        assertEquals(ReadingSize.EXTRA,Metro.load(app).size)
        assertEquals(TileEffect.SHUFFLE,Metro.load(app).tileEffect)
        assertEquals(TileDirection.DOWN,Metro.load(app).tileDirection)
        assertTrue(app.prefs().getBoolean("asked",false))
        assertEquals(12345L,app.getSharedPreferences("positions",0).getLong(Offline.key(photo),0))
        assertEquals(1,Store.timeline(app,"saved","").getJSONArray("rows").length())
        assertEquals(0,Store.timeline(app,"unread","").getJSONArray("rows").length())
        assertEquals(1,Store.activity(app).getJSONObject("2026-12-17").getInt("read"))
        assertTrue(MediaLibrary.files(app).single().getString("url").startsWith("file:"))
        assertEquals("image bytes",file.readText())
        file.delete()
        assertTrue(MediaLibrary.files(app).isEmpty())
    }
    @Test fun brokenArchivesNeverInstall(){
        reading.writeText("""{"saved":{},"read":["kept"]}""")
        val good=ByteArrayOutputStream()
        Portable.export(app,good)
        assertTrue(runCatching{Portable.stage(app,good.toByteArray().copyOf(good.size()/3).inputStream())}.isFailure)
        for(name in listOf("../escape","offline/../../escape","feeds/a","reading.json")){
            val bytes=ByteArrayOutputStream()
            ZipOutputStream(bytes).use{zip->
                for((path,value) in listOf(name to "invalid","settings.json" to """{"version":1,"settings":{"sources":[]},"positions":{}}""","complete" to "Zwielicht RSS")){
                    zip.putNextEntry(ZipEntry(path));zip.write(value.toByteArray());zip.closeEntry()
                }
            }
            assertTrue(runCatching{Portable.stage(app,bytes.toByteArray().inputStream())}.isFailure)
            assertTrue(reading.readText().contains("kept"))
            assertFalse(File(app.cacheDir,"escape").exists())
        }
    }
    @Test fun interruptedRestoreRollsBack(){
        val dir=File(app.noBackupFilesDir,"restore-rollback").apply{mkdirs()}
        File(dir,"reading.json").writeText("previous")
        reading.writeText("partial")
        File(dir,"pending").writeText("""{"previous":{"reading.json":true},"config":{"settings":{"fluent":true},"positions":{}}}""")
        Portable.recover(app);Portable.recover(app)
        assertEquals("previous",reading.readText())
        assertTrue(Metro.load(app).fluent)
        assertFalse(dir.exists())
    }
    @Test fun updatesAndRetries(){
        assertTrue(Updates.newer("v1.0.0","1.0.0-rc.1"))
        assertTrue(Updates.newer("v1.0.0","1.0.0-rc.2"))
        assertTrue(Updates.newer("v1.0.0","1.0.0-rc.4"))
        assertFalse(Updates.newer("v1.0.0","1.0.0"))
        assertFalse(Updates.newer("v1.0.1-rc.1","1.0.0"))
        assertTrue(Updates.newer("v1.0.1","1.0.0"))
        assertFalse(Updates.newer("v1.0.0-rc.2","1.0.0-rc.1"))
        assertTrue(Updates.newer("v0.14.10","0.14.9"))
        assertFalse(Updates.newer("v0.14.0","0.14.0"))
        assertFalse(Updates.newer("v0.14.1-beta","0.14.0"))
        assertFalse(Updates.newer("0.13.10","0.14.0"))
        for(code in listOf(408,429,503))assertTrue(Schedule.transientError("host · HTTP $code"))
        for(msg in listOf("HTTP 404","HTTP 403","Invalid XML"))assertFalse(Schedule.transientError(msg))
        assertTrue(Schedule.transientError("host · Network · Timeout"))
        assertTrue(MediaLibrary.Job(1,"x",photo,"image/jpeg",DownloadManager.STATUS_FAILED,0,0,404).label().contains("Retry"))
        assertFalse(app.prefs().getBoolean("autoCheck",false))
    }
    @Test fun fluentLabelsKeepCommandIds(){
        for(fluent in listOf(false,true)){
            Metro(fluent=fluent).save(app)
            val view=TextView(app).apply{text="reading activity";command()}
            assertEquals("reading activity",view.text.toString())
            val title=view.transformationMethod?.getTransformation(view.text,view)?:view.text
            assertEquals(if(fluent)"Reading activity" else "reading activity",title.toString())
            assertEquals("@example",app.uiTitle("@example"))
        }
    }
}
