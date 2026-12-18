package org.lichtkreis.rss

import android.animation.*
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.*
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.DrawableImageViewTarget
import org.json.JSONArray

// The card keeps its first measured cover ratio. Only the visible and incoming
// images are held. A late decode can never replace a recycled card's artwork.
internal class LiveCover(
    private val frame:FrameLayout,
    private val files:JSONArray,
    private val settings:Metro,
    start:Int,
    private val display:(Int)->Unit
){
    private val rect=Rect()
    private val first=frame.getChildAt(0) as ImageView
    private var current=first
    private var incoming:ImageView?=null
    private var animator:ValueAnimator?=null
    private var active=false
    private var cursor=start
    private var index=start
    private var pending=start
    private var fraction=0f
    private val cycle=Runnable{advance()}
    private val delay=settings.seconds*1000L
    private val offset=Math.floorMod(frame.tag.hashCode(),1800).toLong()
    private fun eligible():Boolean{
        val list=generateSequence(frame.parent){it.parent}.filterIsInstance<RecyclerView>().firstOrNull()
        return active && settings.cycle && frame.isShown && frame.hasWindowFocus() &&
            !frame.isPressed && frame.getGlobalVisibleRect(rect) &&
            rect.height()>=minOf(list?.height?:frame.height,frame.height)*.45f
    }
    private fun schedule(wait:Long=delay){
        frame.removeCallbacks(cycle)
        if(active)frame.postDelayed(cycle,wait)
    }
    fun running(on:Boolean){
        if(active==on)return
        active=on
        if(on)schedule(delay+offset) else{
            frame.removeCallbacks(cycle)
            settle()
        }
    }
    private fun advance(){
        if(!eligible()){schedule();return}
        val candidate=next(files,index,cursor)
        if(candidate==null){schedule();return}
        cursor=candidate
        val src=files.getJSONObject(candidate).cover()
        val view=ImageView(frame.context).apply{scaleType=ImageView.ScaleType.FIT_CENTER;visibility=View.INVISIBLE}
        prepare(view,candidate)
        Glide.with(frame).load(Offline.model(frame.context,src))
            .override(frame.width.coerceIn(1,1280),frame.height.coerceIn(1,2200))
            .fitCenter().apply{if(files.getJSONObject(candidate).optString("type")=="video")disallowHardwareConfig()}.dontAnimate().into(object:DrawableImageViewTarget(view){
                override fun setResource(resource:Drawable?){
                    super.setResource(resource)
                    if(resource!=null)frame.post{
                        if(incoming===view){
                            if(eligible()){
                                slide(view)
                                VideoCovers.inspect(view,files.getJSONObject(candidate),resource)
                            }else {settle();schedule()}
                        }
                    }
                }
                override fun onLoadFailed(errorDrawable:Drawable?){
                    super.onLoadFailed(errorDrawable)
                    frame.post{if(incoming===view){settle();schedule()}}
                }
            })
    }
    internal fun prepare(view:ImageView,to:Int){
        pending=to
        incoming=view
        frame.addView(view,1,FrameLayout.LayoutParams(-1,-1))
    }
    private fun slide(view:ImageView){
        view.visibility=View.VISIBLE
        position(0f)
        animator=ValueAnimator.ofFloat(0f,1f).apply{
            duration=510
            interpolator=PathInterpolator(.22f,.75f,.23f,1f)
            addUpdateListener{position(it.animatedValue as Float)}
            addListener(object:AnimatorListenerAdapter(){
                override fun onAnimationEnd(animation:Animator){
                    if(incoming===view){position(1f);settle();schedule()}
                }
            })
            start()
        }
    }
    internal fun position(progress:Float){
        val view=incoming?:return
        if(settings.sideways){
            current.translationX=-frame.width*progress;view.translationX=current.translationX+frame.width
        }else{
            current.translationY=-frame.height*progress;view.translationY=current.translationY+frame.height
        }
        if((fraction>=.5f)!=(progress>=.5f))display(if(progress>=.5f)pending else index)
        fraction=progress
    }
    private fun drop(v:ImageView){
        frame.removeView(v)
        Glide.with(frame.context.applicationContext).clear(v)
        v.translationX=0f;v.translationY=0f
    }
    private fun settle(){
        animator?.removeAllListeners();animator?.cancel();animator=null
        val view=incoming?:return
        incoming=null
        if(fraction>=.5f){
            drop(current);current=view;index=pending
        }else drop(view)
        fraction=0f
        current.translationX=0f;current.translationY=0f
    }
    fun selected():Int{settle();schedule();return index}
    fun reset(){
        running(false)
        settle()
        if(current!==first){
            drop(current)
            frame.addView(first,0,FrameLayout.LayoutParams(-1,-1))
        }
    }
    companion object{
        fun next(files:JSONArray,current:Int,after:Int):Int?{
            for(step in 1..files.length()){
                val i=(after+step)%files.length()
                if(i!=current && files.optJSONObject(i)?.cover()?.let{it.isNotBlank() && it!="null"}==true)return i
            }
            return null
        }
    }
}
