package org.lichtkreis.rss

import android.app.Activity
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.os.*
import android.view.*
import android.view.View.MeasureSpec.*
import android.widget.*
import androidx.recyclerview.widget.*
import androidx.work.WorkManager
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.request.transition.NoTransition
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w390dp-h840dp-mdpi")
class ContinuityTest{
    private fun View.walk():Sequence<View> = sequence {
        yield(this@walk)
        if(this@walk is ViewGroup)for(i in 0 until childCount)yieldAll(getChildAt(i).walk())
    }
    private val main get()=Shadows.shadowOf(Looper.getMainLooper())
    @Test fun metroResize()=resize(false)
    @Test fun fluentResize()=resize(true)
    private fun resize(fluent:Boolean){
        val app=RuntimeEnvironment.getApplication()
        app.prefs().edit().clear().putBoolean("asked",true).putBoolean("launchSync",false)
            .putStringSet("sources",emptySet()).putString("layout.wide","SQUARE").commit()
        Metro(fluent=fluent,motion=Motion.REDUCED).save(app)
        if(!WorkManager.isInitialized())WorkManager.initialize(app,androidx.work.Configuration.Builder().build())
        val life=Robolectric.buildActivity(Reader::class.java).setup()
        val a=life.get()
        val root=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        main.idle()
        val views=root.walk().filterIsInstance<TextView>().toList()
        val picker=views.first{it.contentDescription?.startsWith("Feed layout,")==true}
        val filter=views.first{it.contentDescription=="Filters and collections"}
        val search=views.first{it.text=="search"}
        val grid=root.walk().filterIsInstance<RecyclerView>().first()
        for(w in listOf(390,744,540,695,360,744,390)){
            repeat(3){
                root.requestLayout()
                root.measure(makeMeasureSpec(w,EXACTLY),makeMeasureSpec(840,EXACTLY))
                root.layout(0,0,w,840)
            }
            assertEquals(w,a.windowDp)
            assertEquals(w<600,search.foreground!=null)
            assertEquals(w>=600,grid.layoutManager is GridLayoutManager)
            assertTrue(picker.text.startsWith(if(w>=600)"square grid" else "masonry"))
            for(button in listOf(picker,filter)){
                val compact=w<520
                assertEquals(compact,button.compoundDrawables[1]!=null)
                assertEquals(!compact,button.compoundDrawables[0]!=null)
                assertEquals(compact,button.textSize==0f)
                assertTrue("window=$w, ${button.text} = ${button.width}x${button.height}, parent=${(button.parent as View).width}",button.width>=48 && button.height>=48)
                assertTrue(button.right<=(button.parent as View).width)
                if(compact)assertEquals(24,button.paddingTop+button.compoundDrawables[1].bounds.height()/2)
            }
        }
        life.pause().stop().destroy()
    }
    @Test fun coldAndWarmCovers(){
        val life=Robolectric.buildActivity(Activity::class.java).setup()
        val c=life.get()
        val image=ImageView(c)
        c.setContentView(image)
        image.layout(0,0,220,180)
        val target=MediaTarget(image,null)
        val cover=ColorDrawable(Color.BLUE)
        for(fluent in listOf(false,true)){
            Metro(fluent=fluent).save(c)
            target.onLoadStarted(null)
            target.onResourceReady(cover,NoTransition.get())
            assertNull(image.foreground)
            assertEquals(1f,image.alpha,0f)
            assertEquals(0f,image.translationY,0f)
            target.onLoadStarted(null)
            val loading=image.foreground as LoadingSheen
            assertFalse(loading.started)
            main.idleFor(240,TimeUnit.MILLISECONDS)
            assertTrue(loading.started)
            assertTrue(loading.motion)
            target.onResourceReady(cover,NoTransition.get())
            assertNull(image.foreground)
            assertTrue(if(fluent)image.scaleX<1f else image.translationY>0)
            target.onLoadCleared(null)
            assertEquals(1f,image.scaleX,0f)
            assertEquals(0f,image.translationY,0f)
            assertEquals(1f,image.alpha,0f)
            target.onLoadStarted(null)
            target.onLoadFailed(null)
            assertNull(image.foreground)
        }
        Metro(motion=Motion.REDUCED).save(c)
        target.onLoadStarted(null)
        assertFalse((image.foreground as LoadingSheen).motion)
        target.onLoadCleared(null)
        life.pause().stop().destroy()
    }
    @Test fun wallpaperFadeRetainsPreviousFrame(){
        for(fluent in listOf(true,false)){
            val look=Metro(fluent=fluent,metroArt=1,cityMotion=true,waves=true)
            val scene=Ribbon(look)
            scene.setBounds(0,0,360,760)
            scene.warm()
            val old=ColorDrawable(Color.RED)
            scene.transitionFrom(old)
            val image=Bitmap.createBitmap(360,760,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(image)
            scene.draw(canvas)
            assertEquals(Color.RED,image.getPixel(130,230))
            main.idleFor(185,TimeUnit.MILLISECONDS)
            scene.draw(canvas)
            val middle=image.getPixel(130,230)
            assertNotEquals(Color.RED,middle)
            assertTrue(scene.transitioning)
            main.idleFor(300,TimeUnit.MILLISECONDS)
            scene.draw(canvas)
            assertNotEquals(middle,image.getPixel(130,230))
            assertFalse(scene.transitioning)
            val reduced=Ribbon(look.copy(motion=Motion.REDUCED))
            reduced.transitionFrom(old)
            assertFalse(reduced.transitioning)
        }
    }
}
