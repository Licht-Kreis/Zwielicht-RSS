package org.lichtkreis.rss

import android.content.Context
import android.graphics.Rect
import android.view.*
import android.widget.FrameLayout
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject
import kotlin.math.abs

internal object Playback {
    fun read(c:Context,url:String)=c.getSharedPreferences("positions",0).getLong(Offline.key(url),0)
    fun remember(c:Context,url:String,ms:Long,duration:Long,ended:Boolean){
        if(url.isBlank())return
        val p=c.getSharedPreferences("positions",0)
        val key=Offline.key(url)
        val entries=p.getString("recent","").orEmpty().split(',').filter{it.isNotEmpty() && it!=key}
        val edit=p.edit()
        if(ended || (duration>0 && ms>=duration-1000)){
            edit.remove(key).putString("recent",entries.joinToString(",")).apply()
        }else if(ms>0){
            entries.drop(99).forEach{edit.remove(it)}
            edit.putLong(key,ms).putString("recent",(listOf(key)+entries.take(99)).joinToString(",")).apply()
        }
    }
}

// An attachment frame is the only host. One muted decoder for the whole feed.
internal class FeedPreview(private val owner:Reader,private val allowed:()->Boolean){
    private var host:FrameLayout?=null
    private var view:PlayerView?=null
    private var player:ExoPlayer?=null
    private var current=""
    private var list:RecyclerView?=null
    private val pick=Runnable{select()}
    fun stop(){
        list?.removeCallbacks(pick)
        view?.player=null
        player?.release();player=null
        host?.removeView(view);view=null;host=null;current=""
    }
    fun rebinding(row:View){
        var currentView:View?=host
        while(currentView!=null){if(currentView===row){stop();break};currentView=currentView.parent as? View}
    }
    fun request(feed:RecyclerView){
        if(list!==feed){stop();list=feed}
        feed.removeCallbacks(pick)
        if(!allowed()){stop();return}
        if(host?.let{!it.isShown || !it.getGlobalVisibleRect(Rect())}==true)stop()
        if(feed.scrollState!=RecyclerView.SCROLL_STATE_SETTLING)feed.postDelayed(pick,175)
    }
    private fun select(){
        val feed=list?:return
        if(!allowed() || !feed.isShown){stop();return}
        val rect=Rect()
        if(!feed.getGlobalVisibleRect(rect)){stop();return}
        val clearArea=Rect(rect)
        clearArea.bottom-=feed.paddingBottom
        if(clearArea.isEmpty){stop();return}
        val middle=clearArea.centerY()
        var best=Int.MAX_VALUE
        var candidate:FrameLayout?=null
        var url=""
        fun consider(frame:FrameLayout,media:JSONObject?){
            if(media?.optString("type")!="video" || !frame.getGlobalVisibleRect(rect))return
            if(!rect.intersect(clearArea) || rect.height()<minOf(clearArea.height(),frame.height)*.58f)return
            val distance=abs(rect.centerY()-middle)
            if(distance<best){best=distance;candidate=frame;url=media.optString("url")}
        }
        for(i in 0 until feed.childCount){
            val row=feed.getChildAt(i)
            if(row is Tile)consider(row.thumbnail as FrameLayout,row.previewMedia)
            else (row.tag as? List<*>)?.forEach{v->
                if(v is FrameLayout)consider(v,v.getTag(R.id.preview_media) as? JSONObject)
            }
        }
        if(candidate===host && url==current)return
        stop()
        val target=candidate?:return
        if(url.isBlank())return
        val pv=owner.layoutInflater.inflate(R.layout.gallery_video,target,false) as PlayerView
        pv.useController=false;pv.isClickable=false;pv.isFocusable=false
        pv.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        pv.alpha=0f
        val ex=BrowsingCache.player(owner,Offline.model(owner,url))
        player=ex;view=pv;host=target;current=url
        target.addView(pv,1,FrameLayout.LayoutParams(-1,-1))
        pv.player=ex
        ex.volume=0f;ex.repeatMode=Player.REPEAT_MODE_ONE
        ex.trackSelectionParameters=ex.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO,true).setMaxVideoSize(854,480).build()
        ex.addListener(object:Player.Listener{
            override fun onRenderedFirstFrame(){if(player===ex)pv.revealMedia(Metro.load(owner))}
            override fun onPlayerError(error:PlaybackException){if(player===ex)stop()}
        })
        ex.setMediaItem(MediaItem.fromUri(Offline.model(owner,url)))
        ex.playWhenReady=true;ex.prepare()
    }
}
