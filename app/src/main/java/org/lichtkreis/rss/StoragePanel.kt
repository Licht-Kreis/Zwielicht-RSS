package org.lichtkreis.rss

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.*
import android.widget.*
import java.io.File
import java.util.concurrent.Executor
import java.util.Locale

internal data class Usage(val bytes:Long,val files:Int,val feeds:Long,val reading:Long){
    companion object{
        fun read(c:Context):Usage{
            val media=Offline.folder(c).listFiles().orEmpty()
            return Usage(media.sumOf{it.length()},media.size,
                c.filesDir.listFiles().orEmpty().filter{it.name.matches(Regex("[0-9a-f]{64}"))}.sumOf{it.length()},
                File(c.filesDir,"reading.json").length())
        }
    }
}
internal class StoragePanel(context:Context,private val io:Executor,done:()->Unit):LinearLayout(context){
    private val accent=Metro.load(context).accent
    private val prefs=context.prefs()
    private val body=LinearLayout(context).apply{orientation=VERTICAL}
    private fun dp(v:Int)=(resources.displayMetrics.density*v).toInt()
    private fun text(value:String,size:Int,ink:Int=Color.WHITE)=TextView(context).apply{
        text=value;textSize=size.toFloat();setTextColor(ink);metroType();chrome();gravity=Gravity.CENTER_VERTICAL
    }
    private fun action(value:String,click:()->Unit)=text(value,17,accent).apply{
        command(value.ifBlank{"limit"});setOnClickListener{click()}
        if(value!="done" && value!="stop"){gravity=Gravity.CENTER_VERTICAL;setPadding(dp(14),0,dp(10),0)}
    }
    private val amount=text("",22)
    private fun heading(value:String)=text(value,21,accent).apply{
        setPadding(0,dp(16),0,dp(6))
        androidx.core.view.ViewCompat.setAccessibilityHeading(this,true)
    }
    private val bar=ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply{
        max=1000;progressTintList=ColorStateList.valueOf(accent)
    }
    private val details=text("",15,Color.LTGRAY)
    private val status=text("",15,accent)
    private val limit=action(""){chooseLimit()}
    private fun size(bytes:Long)=String.format(Locale.US,"%.1f MiB",bytes.toDouble()/Offline.MB)
    fun showUsage(u:Usage){
        val budget=Offline.limit(context)
        amount.text=size(u.bytes)+"  /  $budget MiB"
        bar.progress=(1000*u.bytes/(budget*Offline.MB)).toInt().coerceIn(0,bar.max)
        bar.contentDescription="Offline media uses "+size(u.bytes)+" of $budget MiB"
        details.text="${u.files} offline files\nFeed snapshots   "+size(u.feeds)+"\nBookmarks & history   "+size(u.reading)
        limit.text="media limit   ·   $budget MiB  ▾"
        status.text=prefs.getString("offlineStatus","Ready")
    }
    private val tick=object:Runnable{
        override fun run(){
            if(!isAttachedToWindow)return
            io.execute{
                val usage=Usage.read(context)
                post{if(isAttachedToWindow){showUsage(usage);postDelayed(this,2500)}}
            }
        }
    }
    override fun onAttachedToWindow(){super.onAttachedToWindow();post(tick)}
    override fun onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow()}
    private fun chooseLimit(){
        ActionDialog(context).setTitle("offline media limit")
            .setSingleChoiceItems(Offline.sizes.map{"$it MiB"}.toTypedArray(),Offline.sizes.indexOf(Offline.limit(context))){d,i->
                prefs.edit().putInt("budget",Offline.sizes[i]).apply()
                limit.text="media limit   ·   ${Offline.sizes[i]} MiB  ▾"
                update();d.dismiss()
            }.show()
    }
    private fun cacheButton(label:String,key:String){
        fun current()="$label   ·   ${BrowsingCache.limit(context,key)/Offline.MB} MiB  ▾"
        val field=action(current()){}
        field.symbol(if(key=="videoCache")"play videos on open" else "source",accent)
        field.setOnClickListener{
            val at=Offline.sizes.indexOf((BrowsingCache.limit(context,key)/Offline.MB).toInt())
            ActionDialog(context).setTitle(label).setSingleChoiceItems(Offline.sizes.map{"$it MiB"}.toTypedArray(),at){d,i->
                prefs.edit().putInt(key,Offline.sizes[i]).apply();field.text=current();d.dismiss()
            }.show()
        }
        body.addView(field,-1,-2)
    }
    private fun update(){
        Offline.stop(context)
        Offline.queue(context,prefs.getBoolean("autoOffline",false))
        if(!prefs.getBoolean("autoOffline",false))Offline.status(context,"Manual downloads")
    }
    private fun toggle(name:String,key:String,initial:Boolean=false){
        body.addView(Switch(context).apply{
            text=name;textSize=16f;setTextColor(Color.WHITE);minHeight=dp(48)
            symbol(name,accent);isChecked=prefs.getBoolean(key,initial)
            thumbTintList=ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(accent,Color.GRAY))
            setOnCheckedChangeListener{_,v->prefs.edit().putBoolean(key,v).apply();if(key!="publicWifi")update()}
        },-1,-2)
    }
    private fun clear(){
        ActionDialog(context).setTitle("Clear offline media?")
            .setMessage("This stops pending offline transfers. Saved text, history, feed snapshots and public downloads stay on this device.")
            .setNegativeButton("cancel",null).setPositiveButton("clear"){_,_->
                Offline.stop(context)
                io.execute{
                    val result=runCatching{Offline.trim(Offline.folder(context),emptyList(),0)}
                    Offline.status(context,if(result.isSuccess)"Offline media cleared" else "Could not clear all files")
                }
            }.show()
    }
    init{
        orientation=VERTICAL;isClickable=true;surface()
        val side=dp(maxOf(18,(resources.configuration.screenWidthDp-650)/2));setPadding(side,dp(6),side,0)
        val head=LinearLayout(context).apply{gravity=Gravity.CENTER_VERTICAL}
        head.addView(text(if(Metro.load(context).fluent)"Zwielicht RSS" else "ZWIELICHT   /   RSS",13,accent).apply{wordmark(Metro.load(context).fluent);isSingleLine=true;ellipsize=android.text.TextUtils.TruncateAt.END},LayoutParams(0,-2,1f))
        head.addView(action("done",done))
        addView(head,-1,-2)
        addView(text("storage",if(Metro.load(context).fluent)36 else 44),-1,-2)
        addView(ScrollView(context).apply{addView(body,-1,-2)},LayoutParams(-1,0,1f))
        body.addView(heading("offline media"))
        val usage=LinearLayout(context).apply{
            orientation=VERTICAL
            glass()
            setPadding(dp(12),dp(10),dp(12),dp(10))
            addView(amount)
            addView(bar,-1,dp(16))
            addView(details.apply{setLineSpacing(dp(3).toFloat(),1f);setPadding(0,0,0,dp(6))})
            addView(limit,-1,-2)
        }
        body.addView(usage,-1,-2)
        body.addView(heading("browsing cache"))
        cacheButton("images","imageCache");cacheButton("videos","videoCache")
        body.addView(text("New disk limits take effect on the next cold start. Saved offline files have their own budget.",14,Color.LTGRAY))
        body.addView(heading("saved posts"))
        body.addView(text("Text stays on your device. Newer posts get priority when space runs low.",15,Color.LTGRAY))
        toggle("Download media on save","autoOffline")
        toggle("Include direct videos","videoFiles")
        toggle("Offline copies on Wi-Fi only","offlineWifi",true)
        toggle("Public downloads on Wi-Fi only","publicWifi")
        body.addView(status)
        val stack=resources.configuration.run{screenWidthDp<350*fontScale}
        val commands=LinearLayout(context).apply{if(stack)orientation=VERTICAL}
        commands.addView(action("prepare saved posts"){Offline.queue(context,true);status.text="Queued"},
            if(stack)LayoutParams(-1,-2) else LayoutParams(0,-2,1f))
        commands.addView(action("stop"){Offline.stop(context);status.text="Stopped"},if(stack)-1 else -2,-2)
        body.addView(commands,-1,-2)
        body.addView(action("clear offline media",::clear))
    }
}
