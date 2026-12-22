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

internal enum class TileEffect(val title:String){
    SLIDE("Slide"), TURNSTILE("Turnstile"), SHUFFLE("Shuffle")
}
internal enum class TileDirection(val title:String,val dx:Int,val dy:Int){
    RANDOM("Random",0,0), LEFT("Left",-1,0), RIGHT("Right",1,0), UP("Up",0,-1), DOWN("Down",0,1);

    // Randomize once per transition, without immediately repeating an edge.
    fun choose(last:TileDirection,random:kotlin.random.Random):TileDirection{
        if(this!=RANDOM)return this
        if(last==RANDOM)return entries[random.nextInt(1,entries.size)]
        val pick=random.nextInt(1,entries.size-1)
        return entries[if(pick>=last.ordinal)pick+1 else pick]
    }
}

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
    private var direction=TileDirection.RANDOM
    private var turning=false
    private val cycle=Runnable{advance()}
    private val delay=settings.seconds*1000L
    private val offset=Math.floorMod(frame.tag.hashCode(),1800).toLong()
    private fun eligible():Boolean{
        val list=generateSequence(frame.parent){it.parent}.filterIsInstance<RecyclerView>().firstOrNull()
        return active && settings.cycle && frame.isAttachedToWindow && frame.isShown && frame.hasWindowFocus() && frame.width>0 && frame.height>0 &&
            !frame.isPressed && !frame.isAccessibilityFocused && !frame.isFocused && frame.getGlobalVisibleRect(rect) &&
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
                                transition(view)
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
        val random=kotlin.random.Random.Default
        direction=settings.tileDirection.choose(direction,random)
        turning=when(settings.tileEffect){
            TileEffect.TURNSTILE->true
            TileEffect.SLIDE->false
            TileEffect.SHUFFLE->random.nextBoolean()
        }
        pending=to
        incoming=view
        frame.addView(view,1,FrameLayout.LayoutParams(-1,-1))
    }
    private fun transition(view:ImageView){
        view.visibility=View.VISIBLE
        position(0f)
        animator=ValueAnimator.ofFloat(0f,1f).apply{
            duration=if(turning)640L else 510L
            interpolator=if(turning)PathInterpolator(.42f,0f,.28f,1f) else PathInterpolator(.22f,.75f,.23f,1f)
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
        val dx=direction.dx
        val dy=direction.dy
        val w=frame.width.toFloat()
        val h=frame.height.toFloat()
        current.translationX=dx*w*progress
        current.translationY=dy*h*progress
        view.translationX=dx*w*(progress-1f)
        view.translationY=dy*h*(progress-1f)
        if(turning){
            // Two faces share one moving hinge. Keep the badge and card geometry still.
            val distance=maxOf(w,h)*6f
            current.cameraDistance=distance
            view.cameraDistance=distance
            current.pivotX=w*(1-dx)*.5f
            current.pivotY=h*(1-dy)*.5f
            view.pivotX=w-current.pivotX
            view.pivotY=h-current.pivotY
            current.rotationY=dx*90f*progress
            view.rotationY=dx*90f*(progress-1f)
            current.rotationX=-dy*90f*progress
            view.rotationX=-dy*90f*(progress-1f)
            current.alpha=1f-.36f*progress
            view.alpha=.64f+.36f*progress
        }
        if((fraction>=.5f)!=(progress>=.5f))display(if(progress>=.5f)pending else index)
        fraction=progress
    }
    private fun flatten(v:ImageView){
        v.translationX=0f;v.translationY=0f
        v.rotationX=0f;v.rotationY=0f;v.alpha=1f
        if(android.os.Build.VERSION.SDK_INT>=28)v.resetPivot()
        else {v.pivotX=v.width*.5f;v.pivotY=v.height*.5f}
    }
    private fun drop(v:ImageView){
        v.setTag(R.id.cover_request,null)
        frame.removeView(v)
        Glide.with(frame.context.applicationContext).clear(v)
        flatten(v)
    }
    private fun settle(){
        animator?.removeAllListeners();animator?.cancel();animator=null
        val view=incoming?:return
        incoming=null
        if(fraction>=.5f){
            drop(current);current=view;index=pending
        }else drop(view)
        fraction=0f
        flatten(current)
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
