package org.lichtkreis.rss

import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.request.target.DrawableImageViewTarget
import org.json.JSONObject

// The next invalidation is enqueued only by a draw. Hidden, detached and
// offscreen media don't maintain an animator or post a continuous callback.
internal class LoadingSheen(val look:Metro,val motion:Boolean):Drawable(){
    private val start=SystemClock.uptimeMillis()
    private val highlight=Paint(Paint.ANTI_ALIAS_FLAG)
    private val dash=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=(look.accent and 0xffffff) or 0x94_000000.toInt()}
    private val tick=Runnable{invalidateSelf()}
    private val matrix=Matrix()
    internal val started get()=SystemClock.uptimeMillis()-start>=125
    override fun onBoundsChange(b:Rect){
        val w=b.width().coerceAtLeast(1)*.58f
        highlight.shader=LinearGradient(0f,0f,w,w*.23f,
            intArrayOf(0x00ffffff,0x1fffffff,0x00ffffff),null,Shader.TileMode.CLAMP)
    }
    override fun draw(c:Canvas){
        if(bounds.isEmpty)return
        val now=SystemClock.uptimeMillis()
        if(!started){scheduleSelf(tick,start+125);return}
        val phase=if(motion)((now-start-125)%1480L)/1480f else .5f
        val w=bounds.width().toFloat()
        val h=bounds.height().toFloat()
        c.save();c.clipRect(bounds);c.translate(bounds.left.toFloat(),bounds.top.toFloat())
        c.drawColor(0x24274368)
        matrix.setTranslate((phase*2f-.82f)*w,0f)
        highlight.shader?.setLocalMatrix(matrix)
        c.drawRect(0f,0f,w,h,highlight)
        val thickness=(h*.014f).coerceIn(2f,6f)
        val x=w*(.32f+phase*.24f)
        c.drawRoundRect(x,h*.5f-thickness/2,x+.12f*w,h*.5f+thickness/2,thickness,thickness,dash)
        c.restore()
        if(motion){unscheduleSelf(tick);scheduleSelf(tick,now+33)}
    }
    override fun setAlpha(a:Int){highlight.alpha=a}
    override fun setColorFilter(f:ColorFilter?){highlight.colorFilter=f}
    @Deprecated("legacy") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
internal fun View.beginLoading(){
    val look=Metro.load(context)
    foreground=LoadingSheen(look,!look.reduced && !Schedule.saver(context))
}
internal fun View.endLoading(reveal:Boolean){
    val loading=foreground as? LoadingSheen?:return
    foreground=null
    if(!reveal || !loading.motion || !loading.started || !isShown || width==0)return
    revealMedia(loading.look)
}
internal fun View.revealMedia(look:Metro){
    if(look.reduced || Schedule.saver(context)){alpha=1f;return}
    val fluent=look.fluent
    alpha=if(fluent)0f else .37f
    if(fluent){scaleX=.966f;scaleY=.966f}
    else translationY=minOf(height*.20f,52*resources.displayMetrics.density)
    animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
        .setInterpolator(DecelerateInterpolator(1.65f)).setStartDelay(0)
        .setDuration(if(fluent)285L else 235L).start()
}
internal fun View.resetLoading(){
    endLoading(false)
    animate().cancel()
    alpha=1f;translationY=0f;scaleX=1f;scaleY=1f
}
internal class MediaTarget(private val image:ImageView,private val media:JSONObject?,private val onFailure:(()->Unit)?=null):DrawableImageViewTarget(image){
    override fun onLoadStarted(placeholder:Drawable?){
        image.resetLoading()
        super.onLoadStarted(placeholder)
        if(placeholder==null)image.beginLoading()
    }
    override fun onLoadCleared(placeholder:Drawable?){
        image.resetLoading()
        image.setTag(R.id.cover_request,null)
        super.onLoadCleared(placeholder)
    }
    override fun setResource(resource:Drawable?){
        super.setResource(resource)
        image.setTag(R.id.cover_request,null)
        if(resource!=null){
            image.endLoading(true)
            if(media!=null)VideoCovers.inspect(image,media,resource)
        }
    }
    override fun onLoadFailed(errorDrawable:Drawable?){
        image.resetLoading()
        super.onLoadFailed(errorDrawable)
        onFailure?.invoke()
        if(media!=null)VideoCovers.inspect(image,media,null)
    }
}
internal fun RequestBuilder<Drawable>.coverInto(image:ImageView,media:JSONObject?=null,onFailure:(()->Unit)?=null){
    image.resetLoading()
    image.setTag(R.id.cover_request,null)
    if(media?.optString("type")=="video")disallowHardwareConfig()
    into(MediaTarget(image,media,onFailure))
}
