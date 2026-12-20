package org.lichtkreis.rss

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.View.MeasureSpec.*
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.work.WorkManager
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowAlertDialog
import java.io.File
import java.util.concurrent.ExecutorService

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w390dp-h844dp-mdpi")
class DirectoryTest{
    private val c=RuntimeEnvironment.getApplication()
    private val key=Offline.key(ARCHIVE)+"|MyriaSands"
    private val original=listOf("NTE","Ananta","Miresi","ReCadence")
    private fun snapshot(names:List<String>,extra:Boolean=false){
        val posts=JSONArray()
        for((i,name) in names.withIndex()){
            posts.put(JSONObject().put("id","post$i").put("channel",name)
                .put("author",if(i==5)"@artist" else "@$name")
                .put("text","Edition $i").put("time",1797452430000L-i)
                .put("media",JSONArray()).put("links",JSONArray()).put("metrics",JSONObject()))
        }
        val state=JSONObject().put("posts",posts)
        if(extra)state.put("directory",JSONObject().put("Next",JSONObject().put("name","Next channel")))
        File(c.filesDir,Offline.key(ARCHIVE)).writeText(state.toString())
    }
    @Test fun filteredChannelStaysSelectedWhenArchiveMoves(){
        c.prefs().edit().clear().commit()
        val path="News / Games"
        Subscriptions.save(c,listOf(Subscription(ARCHIVE,folder=path)))
        snapshot(original+listOf("MyriaSands","MyriaSands"),true)
        fun page(q:String)=Publications.page(c,"channels",key,q,path,null,PostType.ALL)
        val hidden=page("missing")
        assertEquals(key,hidden.active)
        assertEquals(0,hidden.items.size)
        assertEquals(0,hidden.choices.single{it.key==key}.count)
        assertEquals(2,hidden.directory!!.single{it.key==key}.count)
        assertTrue(hidden.choices.any{it.name=="Next channel" && it.count==0})
        assertEquals(path,hidden.title)
        val shown=page("")
        assertEquals(2,shown.items.size)
        assertEquals("@artist",shown.items.last().getString("author"))
        snapshot(original)
        assertEquals("",page("").active)
        assertFalse(page("").choices.any{it.key==key})
    }
    private fun View.walk():Sequence<View> = sequence{
        yield(this@walk)
        if(this@walk is ViewGroup)for(i in 0 until childCount)yieldAll(getChildAt(i).walk())
    }
    @Test fun metroDirectory()=flow(false)
    @Test fun fluentDirectory()=flow(true)
    private fun flow(fluent:Boolean){
        c.prefs().edit().clear().putBoolean("asked",true).putBoolean("launchSync",false).commit()
        Metro(fluent=fluent,motion=Motion.REDUCED,accent=if(fluent)0xff8eddea.toInt() else 0xffffcc54.toInt()).save(c)
        if(!WorkManager.isInitialized())WorkManager.initialize(c,androidx.work.Configuration.Builder().build())
        snapshot(original)
        val life=Robolectric.buildActivity(Reader::class.java).setup()
        val activity=life.get()
        val io=Reader::class.java.getDeclaredField("io").apply{isAccessible=true}.get(activity) as ExecutorService
        val root=activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
        fun settle(){
            repeat(4){
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                io.submit{}.get()
                root.measure(makeMeasureSpec(390,EXACTLY),makeMeasureSpec(844,EXACTLY))
                root.layout(0,0,390,844)
            }
        }
        fun capture(view:View,file:String){
            val out=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(out))
            val dest=File("build/reports/zwielicht").apply{mkdirs()}
            val theme=if(fluent)"fluent" else "metro"
            File(dest,"$file-$theme.png").outputStream().use{out.compress(Bitmap.CompressFormat.PNG,100,it)}
        }
        settle()
        root.walk().first{it.contentDescription=="Feed group, Archive"}.performClick()
        settle()
        val dialog=ShadowAlertDialog.getLatestAlertDialog()
        val list=dialog.listView
        fun labels()=(0 until list.count).map{list.adapter.getItem(it).toString()}
        assertFalse("MyriaSands" in labels())
        snapshot(original+listOf("MyriaSands","MyriaSands"))
        Subscriptions.record(c,ARCHIVE,JSONObject().put("count",6))
        settle()
        assertEquals(listOf(ARCHIVE_GROUP,"Ananta","Miresi","MyriaSands","Neverness to Everness","Rewinding Cadence","Manage feeds  ›"),labels())
        val decor=dialog.window!!.decorView
        decor.measure(makeMeasureSpec(372,EXACTLY),makeMeasureSpec(780,AT_MOST))
        decor.layout(0,0,decor.measuredWidth,decor.measuredHeight)
        capture(decor,"picker")
        val index=labels().indexOf("MyriaSands")
        assertTrue(list.getChildAt(index).paddingStart>list.getChildAt(0).paddingStart)
        list.performItemClick(null,index,index.toLong())
        settle()
        val feed=root.walk().filterIsInstance<RecyclerView>().first()
        assertEquals(2,feed.adapter!!.itemCount)
        assertTrue(root.walk().any{it.contentDescription=="MyriaSands, 2 posts" && it.isSelected})
        root.walk().filterIsInstance<TextView>().first{it.text=="feeds"}.performClick()
        settle()
        val panel=root.walk().filterIsInstance<FeedPanel>().single()
        assertEquals(7,panel.list.count)
        capture(panel,"directory")
        val row=panel.list.getChildAt(index)
        assertTrue(row.contentDescription.contains("MyriaSands"))
        assertTrue(row.contentDescription.contains(ARCHIVE_GROUP))
        snapshot(original+listOf("MyriaSands","MyriaSands","Another"))
        Subscriptions.record(c,ARCHIVE,JSONObject().put("count",7))
        settle()
        assertEquals(8,panel.list.count)
        val pos=(0 until panel.list.childCount).first{panel.list.getChildAt(it).contentDescription.contains("MyriaSands")}
        panel.list.performItemClick(null,pos,pos.toLong())
        settle()
        assertEquals(2,feed.adapter!!.itemCount)
        life.pause().stop().destroy()
    }
}
