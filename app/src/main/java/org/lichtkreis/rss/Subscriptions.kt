package org.lichtkreis.rss

import android.content.Context
import android.net.Uri
import androidx.work.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class Subscription(val url:String,val title:String="",val folder:String="",val alerts:Boolean=true,val period:Int=-1,val pinned:Boolean=false,val rank:Int=Int.MAX_VALUE){
    fun json():JSONObject=JSONObject().put("url",url).put("title",title).put("folder",folder).put("alerts",alerts).put("period",period).put("pinned",pinned).put("rank",rank)
    val label get()=title.ifBlank{if(url==ARCHIVE)"Licht Kreis" else Uri.parse(url).host?:url}
    val address get()=url.substringBefore('?').substringBefore('#')
    fun inside(path:String?)=path==null || folder==path || (path.isNotEmpty() && folder.startsWith("$path / "))
    companion object{
        fun from(o:JSONObject)=Subscription(o.getString("url"),o.optString("title"),o.optString("folder"),o.optBoolean("alerts",true),o.optInt("period",-1).takeIf{it in Schedule.feeds}?:-1,o.optBoolean("pinned"),o.optInt("rank",Int.MAX_VALUE))
        fun read(c:Context,url:String):Subscription{
            val data=c.prefs().getString("sub:$url",null)?.let{JSONObject(it)}
            val item=data?.let{from(it)}?:Subscription(url)
            // Older default subscriptions had no folder. Explicit moves after
            // this upgrade (including moving to the root) must remain editable.
            return if(url==ARCHIVE && item.folder.isBlank() && data?.optBoolean("placed")!=true)
                item.copy(folder=ARCHIVE_GROUP) else item
        }
    }
}

internal object Subscriptions{
    val schedules=linkedMapOf(15 to "15 minutes",30 to "30 minutes",60 to "1 hour",180 to "3 hours",
        360 to "6 hours",720 to "12 hours",1440 to "24 hours",0 to "off")
    fun interval(c:Context)=c.prefs().getInt("interval",15).takeIf{it in schedules}?:15
    fun schedule(c:Context,minutes:Int=interval(c)){
        require(minutes in schedules)
        val battery=c.prefs().getBoolean("battery",true)
        val tick=Schedule.tick(c,minutes)
        val unmetered=!c.prefs().getBoolean("metered",true)
        val charging=Schedule.policy(c,false)==3
        val spec="v14-$tick-$battery-$unmetered-$charging"
        val changed=spec!=c.prefs().getString("jobSpec","")
        c.prefs().edit().putInt("interval",minutes).putString("jobSpec",spec).apply()
        val work=WorkManager.getInstance(c)
        if(tick==0){work.cancelUniqueWork("feeds");return}
        val request=PeriodicWorkRequest.Builder(Refresh::class.java,tick.toLong(),TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,1,TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(battery).setRequiresCharging(charging)
                .setRequiredNetworkType(if(unmetered)NetworkType.UNMETERED else NetworkType.CONNECTED).build()).build()
        work.enqueueUniquePeriodicWork("feeds",if(changed)ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,request)
    }
    fun normalize(path:String)=path.split('/').map{it.trim()}.filter{it.isNotEmpty()}.joinToString(" / ")
    fun valid(path:String)=path.toByteArray().size<=1024 && path.split(" / ").size<=16
    fun all(c:Context)=c.sources().map{Subscription.read(c,it)}.sortedWith(compareBy({it.folder.lowercase()},{it.folder},{!it.pinned},{it.rank},{it.label.lowercase()}))
    fun folders(c:Context):List<String>{
        val paths=sortedSetOf<String>()
        paths.addAll(groups(c).keys().asSequence())
        for(sub in all(c)){
            var prefix=""
            for(part in sub.folder.split(" / ")){
                prefix=if(prefix.isEmpty())part else "$prefix / $part"
                paths.add(prefix)
            }
        }
        paths.remove("")
        return paths.toList()
    }
    fun save(c:Context,entries:List<Subscription>,onlyNew:Boolean=false){
        val set=c.sources().toMutableSet()
        val editor=c.prefs().edit()
        for(item in entries){
            if(onlyNew && item.url in set)continue
            set.add(item.url)
            editor.putString("sub:"+item.url,item.json().put("placed",true).toString())
        }
        editor.putStringSet("sources",set).apply()
    }
    fun move(c:Context,from:String,to:String){
        require(from.isNotBlank())
        val edits=all(c).filter{it.inside(from)}.map{
            val rest=it.folder.removePrefix(from).removePrefix(" / ")
            it.copy(folder=normalize("$to / $rest"))
        }
        require(edits.all{valid(it.folder)}){"Folder path is too long"}
        val meta=groups(c)
        val moving=meta.keys().asSequence().filter{it==from || it.startsWith("$from / ")}.toList()
        val copies=moving.associate{normalize("$to / "+it.removePrefix(from).removePrefix(" / ")) to meta.getJSONObject(it)}
        require(copies.keys.all(::valid))
        moving.forEach{meta.remove(it)}
        copies.forEach{(key,value)->if(key.isNotBlank())meta.put(key,value)}
        c.prefs().edit().putString("groups",meta.toString()).apply()
        save(c,edits)
    }
    val icons=listOf("folders","media","saved","feeds","skyline","transit","prism","mosaic","favorite","activity")
    fun groups(c:Context)=JSONObject(c.prefs().getString("groups","{}")!!)
    fun decorate(c:Context,path:String,icon:String,color:Int){
        require(path.isNotEmpty() && valid(path) && icon in icons)
        val data=groups(c).put(path,JSONObject().put("icon",icon).put("color",color))
        c.prefs().edit().putString("groups",data.toString()).apply()
    }
    fun drop(c:Context,source:String,path:String,target:String?,after:Boolean){
        val items=all(c)
        val feed=items.find{it.url==source}?:return
        if(source==target || !valid(path))return
        val destination=items.filter{it.url!=source && it.folder==path && it.pinned==feed.pinned}.toMutableList()
        val i=destination.indexOfFirst{it.url==target}
        destination.add(if(i<0)0 else if(after)i+1 else i,feed.copy(folder=path))
        save(c,destination.mapIndexed{rank,item->item.copy(rank=rank)})
    }
    fun remove(c:Context,url:String){
        val set=c.sources().toMutableSet()
        set.remove(url)
        c.prefs().edit().putStringSet("sources",set).remove("sub:$url").remove("health:$url").apply()
    }
    fun export(c:Context):String{
        val entries=JSONArray()
        all(c).forEach{entries.put(it.json().put("title",it.label))}
        return Core.call("opmlExport","entries" to entries).getString("xml")
    }
    fun preview(c:Context,xml:String)=Core.call("opmlImport","xml" to xml,"existing" to JSONArray(c.sources()))
    fun health(c:Context,url:String)=JSONObject(c.prefs().getString("health:$url","{}")!!)
    fun record(c:Context,url:String,result:JSONObject?,error:String="",now:Long=System.currentTimeMillis()){
        if(!c.hasSource(url))return
        val info=health(c,url).put("attempt",now).put("error",error.take(160))
        if(result!=null){
            info.put("cadence",result.optInt("cadence")).put("ok",now).put("count",result.optInt("count")).put("unchanged",result.optBoolean("unchanged"))
            if(result.optString("title").isNotBlank())info.put("title",result.optString("title").take(180))
        }
        c.prefs().edit().putString("health:$url",info.toString()).apply()
    }
    fun notify(c:Context,url:String)=c.hasSource(url) && Subscription.read(c,url).alerts
}
