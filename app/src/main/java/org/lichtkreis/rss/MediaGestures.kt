package org.lichtkreis.rss

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.min

/** Coordinates are relative to the fitted image's center. */
internal class PhotoTransform {
    var scale=1f; private set
    var x=0f; private set
    var y=0f; private set
    private var halfW=0f
    private var halfH=0f
    private var fitW=0f
    private var fitH=0f
    fun bounds(w:Int,h:Int,iw:Int,ih:Int){
        if(w<=0 || h<=0 || iw<=0 || ih<=0)return
        halfW=w/2f;halfH=h/2f
        val fit=min(halfW/iw,halfH/ih)
        fitW=fit*iw;fitH=fit*ih
        pan(0f,0f)
    }
    fun zoom(target:Float,fx:Float,fy:Float){
        if(!target.isFinite())return
        val next=target.coerceIn(1f,5f)
        val factor=next/scale
        x=x*factor+(fx-halfW)*(1-factor)
        y=y*factor+(fy-halfH)*(1-factor)
        scale=next
        pan(0f,0f)
    }
    fun pan(dx:Float,dy:Float){
        val maxX=(fitW*scale-halfW).coerceAtLeast(0f)
        val maxY=(fitH*scale-halfH).coerceAtLeast(0f)
        x=(x+dx).coerceIn(-maxX,maxX)
        y=(y+dy).coerceIn(-maxY,maxY)
    }
}

internal class ZoomPhoto(context:Context):ImageView(context){
    private val image=PhotoTransform()
    private var zoomAnimation:ValueAnimator?=null
    val enlarged get()=image.scale>1.001f || zoomAnimation?.isRunning==true
    private var lastX=0f
    private var lastY=0f
    private val pinch=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScaleBegin(detector:ScaleGestureDetector):Boolean{
            zoomAnimation?.cancel()
            lastX=detector.focusX;lastY=detector.focusY
            return true
        }
        override fun onScale(d:ScaleGestureDetector):Boolean{
            image.zoom(image.scale*d.scaleFactor,lastX,lastY)
            image.pan(d.focusX-lastX,d.focusY-lastY)
            lastX=d.focusX;lastY=d.focusY
            invalidate()
            return true
        }
    }).apply{isQuickScaleEnabled=false}
    private val taps=GestureDetector(context,object:GestureDetector.SimpleOnGestureListener(){
        override fun onDown(e:MotionEvent)=true
        override fun onSingleTapConfirmed(e:MotionEvent)=performClick()
        override fun onDoubleTap(e:MotionEvent):Boolean{
            toggle(e.x,e.y)
            return true
        }
    })
    init { scaleType=ScaleType.FIT_CENTER;isClickable=true }
    fun reset(){animateScale(1f,width/2f,height/2f)}
    fun toggle(x:Float=width/2f,y:Float=height/2f){
        animateScale(if(image.scale>1.01f)1f else 2.5f,x,y)
    }
    private fun animateScale(to:Float,x:Float,y:Float){
        zoomAnimation?.cancel()
        if(Metro.load(context).reduced){
            image.zoom(to,x,y);invalidate();return
        }
        zoomAnimation=ValueAnimator.ofFloat(image.scale,to).apply{
            duration=225;interpolator=DecelerateInterpolator(1.7f)
            addUpdateListener{image.zoom(it.animatedValue as Float,x,y);invalidate()}
            start()
        }
    }
    override fun onDraw(canvas:Canvas){
        val d=drawable ?: return
        image.bounds(width,height,d.intrinsicWidth,d.intrinsicHeight)
        val restore=canvas.save()
        canvas.translate(image.x,image.y)
        canvas.scale(image.scale,image.scale,width/2f,height/2f)
        super.onDraw(canvas)
        canvas.restoreToCount(restore)
    }
    override fun onTouchEvent(event:MotionEvent):Boolean{
        pinch.onTouchEvent(event)
        taps.onTouchEvent(event)
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{lastX=event.x;lastY=event.y}
            MotionEvent.ACTION_MOVE->if(event.pointerCount==1 && enlarged){
                image.pan(event.x-lastX,event.y-lastY)
                lastX=event.x;lastY=event.y;invalidate()
            }
            MotionEvent.ACTION_POINTER_UP->if(event.pointerCount==2){
                val remaining=1-event.actionIndex
                lastX=event.getX(remaining);lastY=event.getY(remaining)
            }
            MotionEvent.ACTION_UP->if(image.scale in 1.001f..1.05f)reset()
        }
        return true
    }
    override fun onDetachedFromWindow(){zoomAnimation?.cancel();super.onDetachedFromWindow()}
}

/** One gesture belongs to exactly one of the photo, player, pager or dismiss action. */
internal class MediaStage(context:Context):FrameLayout(context){
    var page:(Int)->Unit={}
    var vertical:((Int)->Unit)?=null
    var dismiss:()->Unit={}
    var fade:(Float)->Unit={}
    var hasPrevious=false
    var hasNext=false
    var video=false
    var photo:ZoomPhoto?=null
    private var downX=0f
    private var downY=0f
    private var axis=0
    private var blocked=false
    private val density=resources.displayMetrics.density
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    init { isClickable=true }
    fun settle(){
        animate().cancel()
        if(Metro.load(context).reduced){
            translationX=0f;translationY=0f;scaleX=1f;scaleY=1f;alpha=1f;fade(1f);return
        }
        animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f).alpha(1f)
            .setDuration(190).setInterpolator(DecelerateInterpolator()).start()
        fade(1f)
    }
    override fun dispatchTouchEvent(e:MotionEvent):Boolean{
        val dx=e.x+translationX-downX
        val dy=e.y+translationY-downY
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{
                axis=0;downX=e.x+translationX;downY=e.y+translationY
                blocked=photo?.enlarged==true || (video && e.y>height-98*density)
            }
            MotionEvent.ACTION_POINTER_DOWN->{
                blocked=true
                if(axis!=0){settle();axis=3}
            }
            MotionEvent.ACTION_MOVE->{
                if(!blocked && axis==0 && e.pointerCount==1 && photo?.enlarged!=true){
                    axis=when{
                        abs(dy)>slop && abs(dy)>abs(dx)*1.25f -> 2
                        abs(dx)>slop && abs(dx)>abs(dy)*1.25f -> 1
                        else->0
                    }
                    if(axis!=0){
                        val cancel=MotionEvent.obtain(e)
                        cancel.action=MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel);cancel.recycle()
                        animate().cancel()
                    }
                }
                if(axis==1){
                    val edge=if(dx>0)!hasPrevious else !hasNext
                    translationX=dx*(if(edge).13f else .52f)
                }
                if(axis==2){
                    translationY=dy*.8f
                    fade(1f-(abs(dy)/height.coerceAtLeast(1)).coerceAtMost(.68f))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL->if(axis!=0){
                val mode=axis;axis=0
                val up=e.actionMasked==MotionEvent.ACTION_UP
                val move=if(dx<0)1 else -1
                when{
                    up && mode==2 && abs(dy)>min(104*density,height*.23f)->vertical?.invoke(if(dy<0)1 else -1)?:dismiss()
                    up && mode==1 && abs(dx)>min(62*density,width*.22f) &&
                        (if(move>0)hasNext else hasPrevious)->page(move)
                    else->settle()
                }
                return true
            }
        }
        return if(axis!=0)true else super.dispatchTouchEvent(e)
    }
}
