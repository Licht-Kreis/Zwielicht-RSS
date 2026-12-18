package org.lichtkreis.rss

import android.app.Activity
import android.app.DownloadManager
import android.view.MotionEvent
import android.view.View
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="mdpi")
class MediaTest {
    private lateinit var activity:Activity
    private lateinit var stage:MediaStage
    private var step=0
    private var dismissed=false
    @Before fun create(){
        activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        stage=MediaStage(activity).apply{
            hasNext=true;hasPrevious=true
            page={ step=it };dismiss={dismissed=true}
        }
        val image=ZoomPhoto(activity)
        stage.photo=image
        stage.addView(image,-1,-1)
        stage.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY))
        stage.layout(0,0,400,600)
    }
    private fun finger(action:Int,x:Float,y:Float){
        val now=SystemClock.uptimeMillis()
        val e=MotionEvent.obtain(now,now,action,x-stage.translationX,y-stage.translationY,0)
        stage.dispatchTouchEvent(e)
        e.recycle()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(25,TimeUnit.MILLISECONDS)
    }
    private fun drag(dx:Float,dy:Float,y:Float=300f){
        finger(MotionEvent.ACTION_DOWN,200f,y)
        finger(MotionEvent.ACTION_MOVE,200f+dx/2,y+dy/2)
        finger(MotionEvent.ACTION_MOVE,200f+dx,y+dy)
        finger(MotionEvent.ACTION_UP,200f+dx,y+dy)
    }
    @Test fun focusAndClamp(){
        val v=PhotoTransform()
        v.bounds(400,600,800,600)
        v.zoom(2f,300f,300f)
        assertEquals(-100f,v.x,.01f)
        v.pan(999f,999f)
        assertEquals(200f,v.x,.01f)
        assertEquals(0f,v.y,.01f)
        v.zoom(30f,200f,300f)
        assertEquals(5f,v.scale,.001f)
        v.zoom(.2f,20f,40f)
        assertEquals(1f,v.scale,.001f)
        assertEquals(0f,v.x,.001f);assertEquals(0f,v.y,.001f)
    }
    @Test fun horizontalChangesPage(){drag(-130f,4f);assertEquals(1,step);assertFalse(dismissed)}
    @Test fun verticalBrowsingKeepsHorizontalGallery(){
        var post=0
        stage.vertical={post+=it;stage.settle()}
        drag(2f,-162f)
        assertEquals(1,post)
        assertFalse(dismissed)
        assertEquals(0,step)
    }
    @Test fun positionHistory(){
        val url="https://example.test/video.mp4"
        Playback.remember(activity,url,12111,43000,false)
        assertEquals(12111L,Playback.read(activity,url))
        assertEquals(0L,Playback.read(activity,url+"2"))
        Playback.remember(activity,url,42800,43000,false)
        assertEquals(0L,Playback.read(activity,url))
        repeat(105){ Playback.remember(activity,url+it,5000,10000,false) }
        assertEquals(0L,Playback.read(activity,url+"0"))
        assertEquals(5000L,Playback.read(activity,url+"104"))
    }
    @Test fun verticalDismisses(){drag(4f,155f);assertTrue(dismissed);assertEquals(0,step)}
    @Test fun shortDragIsCancelled(){drag(0f,34f);assertFalse(dismissed);assertEquals(0,step)}
    @Test fun noWrapAtFirst(){stage.hasPrevious=false;drag(145f,2f);assertEquals(0,step)}
    @Test fun playerControlsKeepTouch(){stage.video=true;drag(-125f,1f,570f);assertEquals(0,step)}
    @Test fun pinchTakesPriorityOverDismiss(){
        val down=SystemClock.uptimeMillis()
        val props=Array(2){i->MotionEvent.PointerProperties().apply{id=i;toolType=MotionEvent.TOOL_TYPE_FINGER}}
        fun touch(action:Int,span:Float){
            val coords=Array(2){i->MotionEvent.PointerCoords().apply{
                x=200f+(if(i==0)-span else span)/2
                y=300f;pressure=1f;size=.1f
            }}
            val e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,2,props,coords,0,0,1f,1f,0,0,android.view.InputDevice.SOURCE_TOUCHSCREEN,0)
            stage.dispatchTouchEvent(e)
            e.recycle()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(22,TimeUnit.MILLISECONDS)
        }
        finger(MotionEvent.ACTION_DOWN,140f,300f)
        touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),120f)
        for(span in 160..360 step 40)touch(MotionEvent.ACTION_MOVE,span.toFloat())
        touch(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),360f)
        finger(MotionEvent.ACTION_UP,20f,300f)
        assertTrue(stage.photo!!.enlarged)
        assertEquals(0,step)
        assertFalse(dismissed)
    }
    @Test fun doubleTapThenDrag(){
        repeat(2){
            finger(MotionEvent.ACTION_DOWN,120f,200f)
            finger(MotionEvent.ACTION_UP,120f,200f)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(75,TimeUnit.MILLISECONDS)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(500,TimeUnit.MILLISECONDS)
        assertTrue(stage.photo!!.enlarged)
        drag(-160f,0f)
        drag(0f,180f)
        assertFalse(dismissed);assertEquals(0,step)
        stage.photo!!.reset()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(500,TimeUnit.MILLISECONDS)
        assertFalse(stage.photo!!.enlarged)
    }
    @Test fun systemDownload(){
        val spec=JSONObject("""{"url":"https://example.org/a.mp4?tag=1","stem":"Zwielicht-video-01","extension":"mp4","mime":"video/mp4"}""")
        val id=Downloads.start(activity,spec)
        val manager=Shadows.shadowOf(activity.getSystemService(DownloadManager::class.java))
        val request=Shadows.shadowOf(manager.getRequest(id))
        assertEquals("video/mp4",request.mimeType.toString())
        assertEquals(spec.getString("url"),request.uri.toString())
        assertTrue(request.destination.path!!.contains("/Download/Zwielicht/Zwielicht-video-01-"))
        assertTrue(request.destination.path!!.endsWith(".mp4"))
    }
}
