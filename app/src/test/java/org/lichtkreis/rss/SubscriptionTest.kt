package org.lichtkreis.rss

import android.app.Activity
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class SubscriptionTest {
    private val url="https://example.org/feed"
    private lateinit var c:Activity
    @Before fun setup(){
        c=Robolectric.buildActivity(Activity::class.java).setup().get()
        c.prefs().edit().clear().putStringSet("sources",setOf(url)).commit()
    }
    @Test fun upgradeAndMove(){
        assertTrue(Subscriptions.notify(c,url))
        assertEquals(Subscription(url),Subscriptions.all(c).single())
        val muted=Subscription(url,"Art","Games / Art",false)
        val other=Subscription("https://example.org/b","Other","Games2")
        Subscriptions.save(c,listOf(muted,other))
        Subscriptions.save(c,listOf(Subscription(url)),onlyNew=true)
        assertFalse(Subscriptions.notify(c,url))
        Subscriptions.move(c,"Games","Work")
        assertEquals(muted.copy(folder="Work / Art"),Subscription.read(c,url))
        assertEquals(other,Subscription.read(c,other.url))
        assertEquals(listOf("Games2","Work","Work / Art"),Subscriptions.folders(c))
        Subscriptions.remove(c,url)
        assertEquals(other,Subscriptions.all(c).single())
        assertFalse(Subscriptions.notify(c,url))
    }
    @Test fun healthRecovers(){
        val success=JSONObject().put("count",3)
        Subscriptions.record(c,url,success,now=100)
        Subscriptions.record(c,url,null,"HTTP 503",200)
        val h=Subscriptions.health(c,url)
        assertEquals(100L,h.getLong("ok"))
        assertEquals(200L,h.getLong("attempt"))
        assertEquals(3,h.getInt("count"))
        assertEquals("HTTP 503",h.getString("error"))
        Subscriptions.record(c,url,success,now=300)
        assertEquals("",Subscriptions.health(c,url).getString("error"))
        Subscriptions.remove(c,url)
        Subscriptions.record(c,url,success,now=400)
        assertEquals(0,Subscriptions.health(c,url).length())
    }
    @Test fun folderHeaderUsesActualPath(){
        var path:String?=null
        val panel=FeedPanel(c,{},{},{},{},{},{path=it})
        panel.list.performItemClick(null,0,0L)
        assertEquals("",path)
        Subscriptions.save(c,listOf(Subscription(url,folder="unfiled")))
        panel.refresh()
        panel.list.performItemClick(null,0,0L)
        assertEquals("unfiled",path)
    }
}
