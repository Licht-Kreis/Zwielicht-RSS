package org.lichtkreis.rss
import android.app.Activity
import android.view.View
import android.view.View.MeasureSpec.*
import android.graphics.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w390dp-h844dp-xhdpi")
class RenderTest {
    @Test fun render()=settings(false)
    @Test fun fluentSettings()=settings(true)
    private fun settings(fluent:Boolean){
        val context=Robolectric.buildActivity(Activity::class.java).setup().get()
        Metro(accent=0xffffcc54.toInt(),fluent=fluent).save(context)
        val panel=SettingsPanel(context,{},{},{},{})
        panel.measure(makeMeasureSpec(780,EXACTLY),makeMeasureSpec(1688,EXACTLY))
        panel.layout(0,0,780,1688)
        val out=Bitmap.createBitmap(panel.width,panel.height,Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(out))
        if(!fluent)org.junit.Assert.assertEquals(Color.BLACK,out.getPixel(0,0))
        // The selected acrylic surface tints the accent with its light gradient.
        val goldPixels=(0 until out.height).count{
            val p=out.getPixel(240,it)
            Color.red(p)>215 && Color.green(p) in 162..230 && Color.blue(p) in 50..145
        }
        org.junit.Assert.assertTrue("Selected control should retain the gold accent",goldPixels>35)
        val file=java.io.File("build/reports/zwielicht/"+if(fluent)"settings-fluent.png" else "settings-gold.png")
        file.parentFile?.mkdirs()
        file.outputStream().use{out.compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun narrowSettings(){
        val c=Robolectric.buildActivity(Activity::class.java).setup().get()
        for(fluent in listOf(false,true)){
            Metro(fluent=fluent).save(c)
            val panel=SettingsPanel(c,{},{},{},{})
            panel.measure(makeMeasureSpec(640,EXACTLY),makeMeasureSpec(1480,EXACTLY))
            panel.layout(0,0,640,1480)
            fun check(view:View){
                if(view is android.widget.TextView && view.text in listOf("Metro","Fluent","Ribbons","Aurora")){
                    org.junit.Assert.assertTrue(view.lineCount>0 && view.layout.getEllipsisCount(0)==0)
                    org.junit.Assert.assertTrue(view.textSize>=20f)
                }
                if(view is android.view.ViewGroup)for(i in 0 until view.childCount)check(view.getChildAt(i))
            }
            check(panel)
        }
    }
    @Test fun feedView(){
        val context=Robolectric.buildActivity(Activity::class.java).setup().get()
        context.prefs().edit().clear().putStringSet("sources",emptySet()).commit()
        Metro(accent=0xffffcc54.toInt()).save(context)
        val entries=listOf(Subscription(ARCHIVE,"Licht Kreis","archive"),
            Subscription("https://example.org/lens","Through the Lens","culture",false),
            Subscription("https://example.org/music","New releases","culture"),
            Subscription("https://example.org/tech","Developer notes","technology"))
        Subscriptions.save(context,entries)
        entries.forEachIndexed{i,e->
            Subscriptions.record(context,e.url,org.json.JSONObject().put("count",listOf(161,48,23,12)[i]),now=1797452430000L)
        }
        Subscriptions.record(context,entries.last().url,null,"HTTP 503")
        val panel=FeedPanel(context,{},{},{},{},{},{})
        panel.measure(makeMeasureSpec(780,EXACTLY),makeMeasureSpec(1688,EXACTLY))
        panel.layout(0,0,780,1688)
        val out=Bitmap.createBitmap(panel.width,panel.height,Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(out))
        // Moving the archive to "archive" keeps its four children. The number
        // of attached views depends on the viewport, so check the entire adapter.
        org.junit.Assert.assertEquals(3+entries.size+4,panel.list.count)
        for((i,name) in listOf("Ananta","Miresi","Neverness to Everness","Rewinding Cadence").withIndex()){
            val child=panel.list.getChildAt(i+1)
            org.junit.Assert.assertTrue(child.contentDescription.contains("Open channel $name,"))
            org.junit.Assert.assertTrue(child.contentDescription.endsWith("in archive"))
            org.junit.Assert.assertTrue(child.paddingStart>panel.list.getChildAt(0).paddingStart)
        }
        val file=java.io.File("build/reports/zwielicht/feeds-gold.png")
        file.parentFile?.mkdirs()
        file.outputStream().use{out.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun storageView(){
        val context=Robolectric.buildActivity(Activity::class.java).setup().get()
        context.prefs().edit().clear().putString("offlineStatus","42 ready · 0 skipped · 0 failed").commit()
        Metro(accent=0xffffcc54.toInt()).save(context)
        val panel=StoragePanel(context,{it.run()},{})
        panel.showUsage(Usage(95*Offline.MB,42,3*Offline.MB,220000))
        panel.measure(makeMeasureSpec(780,EXACTLY),makeMeasureSpec(1688,EXACTLY))
        panel.layout(0,0,780,1688)
        val out=Bitmap.createBitmap(panel.width,panel.height,Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(out))
        org.junit.Assert.assertEquals(Color.BLACK,out.getPixel(0,0))
        val file=java.io.File("build/reports/zwielicht/storage-gold.png")
        file.parentFile?.mkdirs()
        file.outputStream().use{out.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
}
