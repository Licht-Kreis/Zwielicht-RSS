package org.lichtkreis.rss

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import org.json.JSONObject

internal object Schedule {
    val feeds=linkedMapOf(-1 to "Use default",-2 to "Adaptive").apply{putAll(Subscriptions.schedules)}
    val policies=listOf("Normal","Twice as often","Half as often","Pause")
    fun saver(c:Context)=c.getSystemService(PowerManager::class.java).isPowerSaveMode
    fun charging(c:Context)=c.getSystemService(BatteryManager::class.java).isCharging
    fun policy(c:Context,plugged:Boolean=charging(c))=c.prefs().getInt(if(plugged)"plugged" else "portable",0)
    fun effective(default:Int,feed:Int,learned:Int,policy:Int):Int{
        if(default==0 || feed==0 || policy==3)return 0
        val base=when(feed){-2->if(learned>0)learned else default;-1->default;else->feed}
        return when(policy){1->base/2;2->base*2;else->base}.coerceIn(15,1440)
    }
    fun minutes(c:Context,sub:Subscription,info:JSONObject)=effective(Subscriptions.interval(c),sub.period,info.optInt("cadence"),policy(c))
    fun due(now:Long,last:Long,period:Int)=period>0 && (last==0L || now<last || now-last>=period*60000L-45000L)
    fun tick(c:Context,default:Int):Int{
        if(default==0)return 0
        val policies=listOf(policy(c,true),policy(c,false))
        val periods=c.sources().map{Subscription.read(c,it).period}.filter{it!=0}
        val times=periods.flatMap{period->policies.map{effective(default,period,15,it)}}.filter{it>0}
        if(times.isEmpty())return 0
        // Use the greatest common interval to avoid skipping a faster override.
        fun gcd(a:Int,b:Int):Int=if(b==0)a else gcd(b,a%b)
        return times.reduce(::gcd).coerceAtLeast(15)
    }
    fun networkBlock(connected:Boolean,wifi:Boolean,metered:Boolean,onlyWifi:Boolean,allowMetered:Boolean):String?=when{
        !connected->"No active connection"
        onlyWifi && !wifi->"Waiting for Wi-Fi"
        !allowMetered && metered->"Waiting for unmetered network"
        else->null
    }
    fun blocked(c:Context):String?{
        val p=c.prefs()
        val cm=c.getSystemService(ConnectivityManager::class.java)
        val network=cm.activeNetwork
        val wifi=cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true
        return when{
            policy(c)==3->"Paused by power profile"
            p.getBoolean("respectSaver",true) && saver(c)->"Battery Saver"
            else->networkBlock(network!=null,wifi,cm.isActiveNetworkMetered,p.getBoolean("syncWifi",false),p.getBoolean("metered",true))
        }
    }
    private val temporary=Regex("""HTTP (408|425|429|5[0-9]{2})\b""")
    fun transientError(message:String)=message.contains("Network · ") || temporary.containsMatchIn(message)
    fun log(c:Context,message:String){
        c.prefs().edit().putString("jobNote",message).putLong("jobTime",System.currentTimeMillis()).apply()
    }
}
