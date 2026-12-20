package org.lichtkreis.rss

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.work.WorkManager
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.URL
import java.security.cert.Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w390dp-h844dp-mdpi")
class ManualSyncTest{
    private val c=RuntimeEnvironment.getApplication()
    private val open=FeedHttp.open
    private val file=File(c.filesDir,Offline.key(ARCHIVE))
    private val requests=mutableListOf<Response>()
    private fun archive(size:Int):JSONObject{
        val posts=JSONArray()
        listOf("Ananta","Miresi","NTE","ReCadence","MyriaSands","Sixth").take(size).forEachIndexed{i,name->
            posts.put(JSONObject().put("id","post$i").put("channel",name).put("author","@$name")
                .put("text","Edition $i").put("media",JSONArray()).put("links",JSONArray()).put("metrics",JSONObject()))
        }
        return JSONObject().put("posts",posts).put("updated","2026-12-20T06:30:00Z")
    }
    private class Response(url:URL,val code:Int,val body:String):HttpsURLConnection(url){
        override fun getResponseCode()=code
        override fun getInputStream()=body.byteInputStream()
        override fun getHeaderField(key:String?)=if(key=="ETag")"revision" else null
        override fun getCipherSuite()="test"
        override fun getLocalCertificates():Array<Certificate>?=null
        override fun getServerCertificates()=emptyArray<Certificate>()
        override fun usingProxy()=false
        override fun connect(){}
        override fun disconnect(){}
    }
    @Before fun prepare(){
        c.prefs().edit().clear().putBoolean("asked",true).putBoolean("launchSync",false)
            .putInt("interval",0).putString("jobNote","Previous background check").commit()
        Subscriptions.save(c,listOf(Subscription(ARCHIVE,folder=ARCHIVE_GROUP,alerts=false)))
        file.writeText(archive(5).put("etag","legacy").put("fx",false).toString())
        Subscriptions.record(c,ARCHIVE,JSONObject().put("count",5))
        FeedHttp.open={url->Response(url,200,archive(6).toString()).also{requests.add(it)}}
    }
    @After fun restore(){FeedHttp.open=open}
    @Test fun manualBypassesScheduleAndRevalidatesEveryTap(){
        assertTrue(FeedHttp.next(1000)<FeedHttp.next(1000))
        assertEquals(0,Store.update(c,scheduled=true).checked)
        assertTrue(requests.isEmpty())
        val first=Store.update(c,force=true,only=ARCHIVE)
        assertEquals(1,first.added)
        assertEquals(6,first.posts)
        assertTrue(first.revision>0)
        assertEquals(0,Store.update(c,force=true).added)
        assertEquals(2,requests.size)
        assertNotEquals(requests.first().url,requests.last().url)
        for(r in requests){
            assertTrue(r.url.toString().startsWith(ARCHIVE+"?sync="))
            assertFalse(r.useCaches)
            assertNull(r.getRequestProperty("If-None-Match"))
            assertTrue(r.getRequestProperty("Cache-Control").contains("no-cache"))
        }
        FeedHttp.open={url->Response(url,304,"").also{requests.add(it)}}
        val startup=Store.update(c)
        assertEquals(6,startup.posts)
        assertEquals("revision",requests.last().getRequestProperty("If-None-Match"))
        assertEquals(ARCHIVE,requests.last().url.toString())
        assertEquals(1,Store.update(c,force=true).errors.size)
        assertEquals(6,Store.directory(c)!!.size)
    }
    @Test fun scheduledCheckStillHonorsIntervalAfterManualSync(){
        c.prefs().edit().putInt("interval",15).commit()
        assertEquals(1,Store.update(c,force=true).added)
        assertEquals(0,Store.update(c,scheduled=true).checked)
        assertEquals(1,requests.size)
        // Move the last successful check back without sleeping or changing the system clock.
        Subscriptions.record(c,ARCHIVE,JSONObject().put("count",6),now=System.currentTimeMillis()-900000L)
        FeedHttp.open={url->Response(url,304,"").also{requests.add(it)}}
        val run=Store.update(c,scheduled=true)
        assertEquals(1,run.checked)
        assertTrue(run.errors.isEmpty())
        assertEquals(0,run.added)
        assertEquals(6,run.posts)
        assertEquals("revision",requests.last().getRequestProperty("If-None-Match"))
        assertTrue(c.prefs().getString("jobNote","")!!.contains("1 unchanged"))
    }
    @Test fun customUrlsKeepTheirQuery(){
        val url="https://example.org/news?channel=a%2Bb&key=example"
        Subscriptions.save(c,listOf(Subscription(url,alerts=false)))
        assertEquals(1,Store.update(c,force=true,only=url).checked)
        assertEquals(url,requests.single().url.toString())
        assertFalse(requests.single().useCaches)
    }
    private fun View.walk():Sequence<View> = sequence{
        yield(this@walk)
        if(this@walk is ViewGroup)for(i in 0 until childCount)yieldAll(getChildAt(i).walk())
    }
    @Test fun manualQueuedDuringLaunchAndHomeRetryAfterFailure(){
        if(!WorkManager.isInitialized())WorkManager.initialize(c,androidx.work.Configuration.Builder().build())
        Metro(motion=Motion.REDUCED).save(c)
        val started=CountDownLatch(1)
        val release=CountDownLatch(1)
        c.prefs().edit().putBoolean("launchSync",true).commit()
        assertNull(Schedule.blocked(c))
        FeedHttp.open={url->
            val reply=if(requests.isEmpty()){
                started.countDown()
                check(release.await(15,TimeUnit.SECONDS))
                Response(url,304,"")
            }else Response(url,200,archive(6).toString())
            requests.add(reply)
            reply
        }
        val life=Robolectric.buildActivity(Reader::class.java).setup()
        val activity=life.get()
        val root=activity.findViewById<ViewGroup>(android.R.id.content)
        fun executor(name:String)=Reader::class.java.getDeclaredField(name).apply{isAccessible=true}.get(activity) as ExecutorService
        val io=executor("io")
        val network=executor("networkIo")
        fun settle(wait:Boolean=true){
            repeat(5){
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if(wait)network.submit{}.get(10,TimeUnit.SECONDS)
                io.submit{}.get(10,TimeUnit.SECONDS)
            }
        }
        fun View.button(name:String)=walk().filterIsInstance<TextView>().first{it.text==name}
        try{
            assertTrue(started.await(5,TimeUnit.SECONDS))
            settle(false)
            val home=root.button("sync")
            root.button("feeds").performClick()
            settle(false)
            val panel=root.walk().filterIsInstance<FeedPanel>().single()
            assertEquals(7,panel.list.count)
            val button=panel.button("sync again")
            assertTrue(button.isEnabled)
            button.performClick()
            assertFalse(button.isEnabled)
            assertEquals("Sync queued",org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
            assertEquals("queued",button.text.toString())
            home.performClick()
            release.countDown()
            settle()
            assertEquals(2,requests.size)
            assertEquals("legacy",requests.first().getRequestProperty("If-None-Match"))
            assertNull(requests.last().getRequestProperty("If-None-Match"))
            assertEquals(8,panel.list.count)
            assertEquals("1 new post",org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
            assertEquals(6,root.walk().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first().adapter!!.itemCount)
            assertTrue(Store.directory(c)!!.any{it.name=="Sixth"})
            assertTrue(c.prefs().getString("manualNote","")!!.contains("1 new"))
            assertEquals("Previous background check",c.prefs().getString("jobNote",""))
            assertTrue(c.prefs().getLong("manualArchiveTime",0)>0)
            panel.button("done").performClick()
            settle()
            FeedHttp.open={url->Response(url,503,"")}
            home.performClick()
            settle()
            assertTrue(c.prefs().getString("manualNote","")!!.contains("1 failed"))
            assertEquals(6,Store.directory(c)!!.size)
            FeedHttp.open={url->Response(url,200,archive(6).toString())}
            home.performClick()
            settle()
            assertTrue(c.prefs().getString("manualNote","")!!.contains("0 failed"))
            assertEquals("",Subscriptions.health(c,ARCHIVE).optString("error"))
        }finally{
            release.countDown()
            life.pause().stop().destroy()
        }
    }
}
