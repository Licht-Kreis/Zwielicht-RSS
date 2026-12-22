package org.lichtkreis.rss

import android.app.*
import android.content.*
import android.os.*
import java.text.DateFormat
import java.util.Date

// Keep operational keys, notification history, searches and caches out of the
// portable snapshot. Only portable.xml is eligible for Android backup.
internal object Backup {
    private val allowed=("contrast sources groups favorites collections mutes filter oldest deduplicate "+
        "fluent cityMotion citySpeed liveTiles tileSeconds sideways tileEffect tileDirection metroArt color typeSize motion immersive autoplay waves backdrop speed strength opacity "+
        "columns density layout preview quality interval portable plugged battery metered launchSync syncWifi fx respectSaver "+
        "alertGroup alertStyle onlyAlerts noAlerts quiet quietStart quietEnd autoOffline offlineWifi publicWifi budget videoFiles imageCache videoCache").split(" ").toSet()
    private val profiles=setOf("density.wide","columns.wide","layout.wide","density.compact","columns.compact","layout.compact")
    fun includes(key:String)=key in allowed || key.startsWith("sub:") || key in profiles
    private fun file(c:Context,name:String)=c.getSharedPreferences(name,Context.MODE_PRIVATE)
    private fun transfer(values:Map<String,*>,target:SharedPreferences,stamp:Long?=null){
        val edit=target.edit()
        for(k in target.all.keys)if(includes(k) && k !in values)edit.remove(k)
        for((k,v) in values)if(includes(k))when(v){
            is String->edit.putString(k,v)
            is Boolean->edit.putBoolean(k,v)
            is Int->edit.putInt(k,v)
            is Set<*>->edit.putStringSet(k,v.filterIsInstance<String>().toSet())
        }
        if(stamp!=null)edit.putLong("created",stamp)
        edit.apply()
    }
    fun capture(c:Context){
        val next=c.prefs().all.filterKeys(::includes).toMutableMap<String,Any?>()
        if("sources" !in next)next["sources"]=setOf(ARCHIVE)
        val current=file(c,"snapshot")
        val old=current.all
        if(old.filterKeys(::includes)!=next){
            if("created" in old)transfer(old,file(c,"previous"),current.getLong("created",0))
            transfer(next,current,System.currentTimeMillis())
        }
        val portable=file(c,"portable")
        if(c.prefs().getBoolean("deviceBackup",false)){
            if(portable.all.filterKeys(::includes)!=next)transfer(next,portable,System.currentTimeMillis())
        }else if(portable.contains("created"))portable.edit().clear().apply()
    }
    fun restore(c:Context,name:String):Boolean{
        val source=file(c,name)
        if(!source.contains("created") || !source.contains("sources"))return false
        transfer(source.all,c.prefs())
        if(name=="portable")c.prefs().edit().putBoolean("deviceBackup",true).apply()
        return true
    }
    fun start(c:Context){
        if(c.prefs().all.none{includes(it.key)}){
            if(!restore(c,"snapshot"))restore(c,"portable")
        }
        val handler=Handler(Looper.getMainLooper())
        val task=Runnable{capture(c)}
        listener=SharedPreferences.OnSharedPreferenceChangeListener{_,k->
            if(k!=null && (includes(k)||k=="deviceBackup")){
                handler.removeCallbacks(task);handler.postDelayed(task,650)
            }
        }
        c.prefs().registerOnSharedPreferenceChangeListener(listener)
        capture(c)
    }
    private var listener:SharedPreferences.OnSharedPreferenceChangeListener?=null
    fun dialog(a:Activity){
        capture(a)
        val previous=file(a,"previous").getLong("created",0)
        val enabled=a.prefs().getBoolean("deviceBackup",false)
        fun stamp(ms:Long)=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(ms))
        val menu=ActionDialog(a).setTitle("backup & restore")
            .setMessage("Local snapshot · "+stamp(file(a,"snapshot").getLong("created",0))+
                "\n\nSettings, feed URLs, groups, favorites and smart collections are saved after changes. Cached posts, history, bookmarks and media stay on this device."+
                "\n\nAndroid backup · "+(if(enabled)"enabled" else "off")+
                "\nWhen enabled, Android can back up and restore this snapshot on reinstall or device transfer. Feed URLs can contain private tokens. Availability depends on your device backup settings.")
            .setPositiveButton(if(enabled)"disable" else "enable"){_,_->
                a.prefs().edit().putBoolean("deviceBackup",!enabled).apply();capture(a)
            }.setNegativeButton("close",null)
        if(previous>0)menu.setNeutralButton("restore"){_,_->
            ActionDialog(a).setTitle("Restore previous snapshot?").setMessage("Replace the current configuration with the copy from "+stamp(previous)+"?")
                .setPositiveButton("restore"){_,_->
                    if(restore(a,"previous")){capture(a);Subscriptions.schedule(a);NewsWidget.refresh(a);a.recreate()}
                }.setNegativeButton("cancel",null).show()
        }
        menu.show()
    }
}

class ReaderApp:Application(){
    override fun onCreate(){super.onCreate();Portable.startup(this);Backup.start(this)}
}
