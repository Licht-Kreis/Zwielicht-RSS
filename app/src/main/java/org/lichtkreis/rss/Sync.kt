package org.lichtkreis.rss

import android.app.*
import android.content.*
import android.graphics.Bitmap

import androidx.work.*
import com.bumptech.glide.Glide
import org.json.*
import java.io.File
import java.net.*
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

const val ARCHIVE="https://raw.githubusercontent.com/Licht-Kreis/licht-kreis.github.io/main/archive/feeds.json"
const val CHANNEL="posts"
fun Context.prefs()=getSharedPreferences("reader",0)
fun Context.hasSource(url:String)=url in prefs().getStringSet("sources",setOf(ARCHIVE))!!
fun Context.sources()=prefs().getStringSet("sources",setOf(ARCHIVE))!!.toList().sorted()
fun JSONArray.objects()=(0 until length()).map { getJSONObject(it) }
fun JSONObject.cover()=if(optString("type")=="video") optString("poster") else optString("url")

object Core {
    init { System.loadLibrary("zwielicht") }
    @JvmStatic external fun run(arg:String):String
    fun call(op:String, vararg args:Pair<String,Any?>):JSONObject {
        val input=JSONObject().put("op",op)
        args.forEach { input.put(it.first,it.second) }
        return JSONObject(run(input.toString())).also { check(!it.has("error")){it.optString("error")} }
    }
    @JvmStatic fun download(url:String,etag:String,short:Boolean):String = try {
        val response=get(url,etag,short)
        if(response==null)JSONObject().put("unchanged",true).toString()
        else JSONObject().put("body",response.first).put("etag",response.second).toString()
    }catch(e:Exception){
        val prefix=if(e is java.io.IOException && e !is javax.net.ssl.SSLException)"Network · " else ""
        JSONObject().put("error",prefix+(e.message?:"Download failed")).toString()
    }
    fun discover(site:String):List<JSONObject>{
        val address=call("feedUrl","url" to site).getString("url")
        val page=get(address)?:error("Website unavailable")
        return call("discover","url" to page.third,"body" to page.first).getJSONArray("feeds").objects()
    }
    private fun get(url:String,etag:String="",short:Boolean=false):Triple<String,String,String>? {
        val endpoint=if(url==ARCHIVE&&etag.isEmpty()) "$url?sync=${System.currentTimeMillis()/60000}" else url
        val http=URL(endpoint).openConnection() as javax.net.ssl.HttpsURLConnection
        try {
            http.connectTimeout=if(short) 3500 else 9000
            http.readTimeout=http.connectTimeout
            http.setRequestProperty("User-Agent","ZwielichtRSS/1.0.0-rc.1 Android")
            if(etag.isNotEmpty()) http.setRequestProperty("If-None-Match",etag)
            if(http.responseCode==304) return null
            check(http.responseCode==200){"HTTP ${http.responseCode}"}
            val data=java.io.ByteArrayOutputStream()
            http.inputStream.use { stream->
                val buffer=ByteArray(16384)
                while(true){
                    val n=stream.read(buffer)
                    if(n<0) break
                    check(data.size()+n<=4_000_000){"Feed exceeds 4 MB"}
                    data.write(buffer,0,n)
                }
            }
            return Triple(data.toString("UTF-8"),http.getHeaderField("ETag").orEmpty(),http.url.toString())
        }finally{http.disconnect()}
    }

}

object Store {
    private fun file(c:Context,url:String):File {
        val key=MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')}
        return File(c.filesDir,key)
    }
    @Synchronized fun remove(c:Context,url:String){if(!c.hasSource(url))file(c,url).delete()}
    private fun library(c:Context)=File(c.filesDir,"reading.json").absolutePath
    fun change(c:Context,post:JSONObject,field:String,value:Boolean)=changeMany(c,listOf(post),field,value)
    val readingLock=Any()
    fun changeMany(c:Context,posts:List<JSONObject>,field:String,value:Boolean)=synchronized(readingLock){
        Core.call("reading","library" to library(c),"posts" to JSONArray(posts),"field" to field,"value" to value,
            "day" to java.time.LocalDate.now().toString())
        NewsWidget.refresh(c)
        if(field=="saved")Offline.queue(c,c.prefs().getBoolean("autoOffline",false))
    }
    fun activity(c:Context)=Core.call("activity","library" to library(c)).optJSONObject("days")?:JSONObject()
    fun timeline(c:Context,mode:String,channel:String,query:String="",folder:String?=null,source:String?=null,allAccounts:Boolean=false,content:String="all",widget:Boolean=false,widgetLimit:Int=2):JSONObject {
        Offline.index(c)
        val files=c.sources().filter{(source==null || it==source) && (folder==null||Subscription.read(c,it).inside(folder))}.map{file(c,it)}
        val origins=if(folder==null && source==null)null else JSONArray(files.map{it.name})
        return Core.call("timeline","widget" to widget,"widgetLimit" to widgetLimit,"paths" to JSONArray(files.map{it.absolutePath}),"library" to library(c),
            "rules" to (if(allAccounts)Rules.global(c) else Rules.current(c)).put("deduplicate",c.prefs().getBoolean("deduplicate",true)),"origins" to origins,"query" to query,"content" to content,"mode" to mode,"channel" to channel)
    }
    @Synchronized private fun sync(c:Context,url:String,force:Boolean):JSONObject{
        if(!c.hasSource(url))return JSONObject().put("new",JSONArray())
        val fx=url!=ARCHIVE && c.prefs().getBoolean("fx",false)
        return Core.call("sync","url" to url,"path" to file(c,url).absolutePath,
            "fx" to fx,"force" to force,"mutes" to Rules.global(c),"accounts" to Alerts.accounts(c))
    }
    fun update(c:Context,force:Boolean=false,only:String?=null,scheduled:Boolean=false,
               stopped:()->Boolean={false}):List<String>{
        val started=android.os.SystemClock.elapsedRealtime()
        val errors=mutableListOf<String>()
        var alertsFailed=0
        var unchanged=0
        var checked=0
        var skipped=0
        var waiting:String?=null
        for(url in c.sources()){
            if(stopped())break
            if((only!=null && url!=only))continue
            if(scheduled){
                waiting=Schedule.blocked(c)
                if(waiting!=null)break
                val info=Subscriptions.health(c,url)
                val minutes=Schedule.minutes(c,Subscription.read(c,url),info)
                if(!Schedule.due(System.currentTimeMillis(),info.optLong("ok"),minutes)){skipped++;continue}
            }
            checked++
            val result=try{sync(c,url,force)}catch(e:Exception){
                val reason=e.message?.substringBefore('?')?.take(160)?:"Download failed"
                Subscriptions.record(c,url,null,reason)
                errors.add("${UriHost(url)} · $reason")
                continue
            }
            if(result.optBoolean("unchanged"))unchanged++
            Subscriptions.record(c,url,result)
            for(p in result.getJSONArray("new").objects()){
                if(stopped()||!Subscriptions.notify(c,url))break
                runCatching{Alerts.post(c,p,url)}.onFailure{alertsFailed++;android.util.Log.w("Zwielicht RSS","Could not display alert")}
            }
        }
        if(scheduled){
            val elapsed=android.os.SystemClock.elapsedRealtime()-started
            val note=listOfNotNull(waiting,if(stopped())"Interrupted" else null,
                "$checked checked","$unchanged unchanged","$skipped not due","${errors.size} failed",
                "$alertsFailed alert errors","${elapsed} ms",if(Schedule.charging(c))"Charging" else "On battery")
            Schedule.log(c,note.joinToString(" · "))
            if(waiting=="No active connection")errors.add("Network · Disconnected")
        }
        if(checked>0)NewsWidget.refresh(c)
        return errors
    }
    private fun UriHost(url:String)=android.net.Uri.parse(url).host.orEmpty()

}

class Refresh(c:Context,args:WorkerParameters):Worker(c,args){
    override fun doWork():Result {
        if(Subscriptions.interval(applicationContext)==0)return Result.success()
        val errors=Store.update(applicationContext,scheduled=true){isStopped}
        return if(runAttemptCount<2 && errors.any(Schedule::transientError)){
            val p=applicationContext.prefs()
            Schedule.log(applicationContext,p.getString("jobNote","")+" · Retry ${runAttemptCount+1} queued")
            Result.retry()
        }else Result.success()
    }
}
