package org.lichtkreis.rss

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.*
import android.util.LruCache
import android.widget.ImageView
import org.json.JSONObject
import java.io.DataInputStream
import java.lang.ref.WeakReference
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

// The retriever can seek to an MP4 index at the end of a large movie. Never
// hand it an unrestricted network URL or download an entire movie via Glide.
internal class RangeVideo(private val request:(Long,Long)->Pair<Long,ByteArray>):MediaDataSource(){
    private val blocks=mutableMapOf<Long,ByteArray>()
    private val deadline=SystemClock.elapsedRealtime()+10000L
    private var length=-1L
    private var stopped=false
    private val block=256*1024
    private fun chunk(start:Long):ByteArray{
        blocks[start]?.let{return it}
        check(!stopped && blocks.size<16 && SystemClock.elapsedRealtime()<deadline)
        val (total,bytes)=request(start,start+block-1)
        check(total>start && (length<0L || length==total) && bytes.size.toLong()==minOf(block.toLong(),total-start))
        length=total
        blocks[start]=bytes
        return bytes
    }
    @Synchronized override fun getSize():Long=try{
        if(length<0)chunk(0)
        length
    }catch(_:Exception){stopped=true;-1L}
    @Synchronized override fun readAt(position:Long,buffer:ByteArray,offset:Int,size:Int):Int{
        if(stopped || position<0 || (length>=0 && position>=length))return -1
        if(size==0)return 0
        return try{
            var done=0
            while(done<size && (length<0 || position+done<length)){
                val next=position+done
                val start=next-next%block
                val bytes=chunk(start)
                val within=(next-start).toInt()
                val n=minOf(size-done,bytes.size-within)
                bytes.copyInto(buffer,offset+done,within,within+n)
                done+=n
            }
            if(done>0)done else -1
        }catch(_:Exception){stopped=true;-1}
    }
    @Synchronized override fun close(){stopped=true;blocks.clear()}
    companion object{
        fun remote(url:URL,network:Network,manager:ConnectivityManager)=RangeVideo{first,last->
            check(manager.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)==true)
            val http=network.openConnection(url) as HttpsURLConnection
            try{
                http.instanceFollowRedirects=false
                http.connectTimeout=3200;http.readTimeout=3200
                http.setRequestProperty("Range","bytes=$first-$last")
                http.setRequestProperty("Accept-Encoding","identity")
                check(http.responseCode==206)
                val parts=Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(http.getHeaderField("Content-Range").orEmpty())!!.groupValues
                val end=parts[2].toLong()
                val total=parts[3].toLong()
                check(first==parts[1].toLong() && end in first..last && end==minOf(last,total-1))
                val bytes=ByteArray((end-first+1).toInt())
                DataInputStream(http.inputStream).use{it.readFully(bytes)}
                total to bytes
            }finally{http.disconnect()}
        }
    }
}

internal object VideoCovers{
    private val queue=Executors.newSingleThreadExecutor{r->Thread(r,"Video covers").apply{isDaemon=true}}
    private val images=object:LruCache<String,Bitmap>(8*1024*1024){
        override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount
    }
    private val failed=LruCache<String,Long>(96)
    private val main=Handler(Looper.getMainLooper())
    fun blank(image:Bitmap):Boolean{
        if(image.isRecycled || image.config==Bitmap.Config.HARDWARE)return false
        var white=0;var black=0
        for(y in 0..9)for(x in 0..9){
            val color=image.getPixel(image.width*(2*x+1)/20,image.height*(2*y+1)/20)
            val r=color shr 16 and 255;val g=color shr 8 and 255;val b=color and 255
            if(maxOf(r,g,b)<26)black++
            if(minOf(r,g,b)>229)white++
        }
        return white>=94 || black>=94
    }
    fun times(durationMs:Long):List<Long>{
        if(durationMs<=0)return listOf(1800L,3500L)
        return listOf(minOf(2000L,durationMs/3),minOf(5000L,durationMs*2/3)).distinct()
    }
    private fun extract(c:Context,url:String):Bitmap?{
        if(Schedule.saver(c))return null
        val model=Offline.model(c,url)
        val source=if(model.startsWith("file:"))null else{
            val cm=c.getSystemService(ConnectivityManager::class.java)
            val network=cm.activeNetwork?:return null
            if(cm.isActiveNetworkMetered)return null
            RangeVideo.remote(URL(url),network,cm)
        }
        val reader=MediaMetadataRetriever()
        try{
            if(source!=null)reader.setDataSource(source) else reader.setDataSource(Uri.parse(model).path!!)
            val duration=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0
            return choose(duration){ms->
                val option=MediaMetadataRetriever.OPTION_CLOSEST
                if(Build.VERSION.SDK_INT>=27)reader.getScaledFrameAtTime(ms*1000L,option,640,640)
                else reader.getFrameAtTime(ms*1000L,option)
            }
        }finally{try{reader.release()}finally{source?.close()}}
    }
    internal fun choose(duration:Long,decode:(Long)->Bitmap?):Bitmap?{
        for(ms in times(duration)){
            val frame=decode(ms)?:continue
            if(blank(frame)){frame.recycle();continue}
            val edge=maxOf(frame.width,frame.height)
            if(edge<=640)return frame
            return Bitmap.createScaledBitmap(frame,(frame.width*640/edge).coerceAtLeast(1),
                (frame.height*640/edge).coerceAtLeast(1),true).also{frame.recycle()}
        }
        return null
    }

    // Main thread owns pending work. Check visibility again after the previous
    // seek finishes, so flinging past a card cannot create a network backlog.
    private class Job(val url:String,val current:()->ImageView?)
    private val pending=java.util.ArrayDeque<Job>()
    private var busy=false
    private var generation=0
    fun trim(){
        generation++
        pending.clear()
        images.evictAll()
    }
    private fun pump(){
        while(!busy && pending.isNotEmpty()){
            val job=pending.removeFirst()
            val target=job.current()?:continue
            val url=job.url
            val ready=images.get(url)
            if(ready!=null){target.setImageBitmap(ready);continue}
            if((failed.get(url)?:0)>SystemClock.elapsedRealtime())continue
            val c=target.context.applicationContext
            val ref=WeakReference(target)
            target.beginLoading()
            val effect=target.foreground
            busy=true
            val epoch=generation
            queue.execute{
                val frame=try{extract(c,url)}catch(_:Exception){null}catch(_:OutOfMemoryError){null}
                main.post{
                    busy=false
                    val host=ref.get()
                    if(host!=null && host.foreground===effect)host.endLoading(frame!=null && job.current()===host)
                    if(frame==null)failed.put(url,SystemClock.elapsedRealtime()+60000)
                    else{
                        if(epoch==generation)images.put(url,frame)
                        job.current()?.setImageBitmap(frame)
                    }
                    pump()
                }
            }
        }
    }
    fun inspect(view:ImageView,media:JSONObject,poster:Drawable?){
        if(media.optString("type")!="video")return
        val url=media.optString("url")
        if(!url.startsWith("https://") || !url.substringBefore('?').endsWith(".mp4",true))return
        if(poster!=null && !blank((poster as? BitmapDrawable)?.bitmap?:return))return
        images.get(url)?.let{view.setImageBitmap(it);return}
        val token=Any()
        view.setTag(R.id.cover_request,token)
        val ref=WeakReference(view)
        val original=poster?.let{WeakReference(it)}
        fun current():ImageView?=ref.get()?.takeIf{
            it.getTag(R.id.cover_request)===token && it.drawable===original?.get() &&
                it.isAttachedToWindow && it.windowVisibility==android.view.View.VISIBLE && it.isShown && it.getGlobalVisibleRect(android.graphics.Rect())
        }
        view.postDelayed({
            val target=current()?:return@postDelayed
            images.get(url)?.let{target.setImageBitmap(it);return@postDelayed}
            if(pending.size>=24)pending.removeFirst()
            pending.addLast(Job(url,::current))
            pump()
        },350)
    }
}
