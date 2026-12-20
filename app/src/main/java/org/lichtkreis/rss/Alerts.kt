package org.lichtkreis.rss

import android.app.*
import android.content.*
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.widget.*
import com.bumptech.glide.Glide
import org.json.JSONObject
import java.io.File
import java.time.LocalTime
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal object Alerts {
    val styles=listOf("Image and text","Expanded text","Compact")
    val groups=listOf("By account","By feed","Off")
    fun accounts(c:Context)=JSONObject().put("authors",c.prefs().getString("onlyAlerts",""))
        .put("blocked",c.prefs().getString("noAlerts",""))
    fun within(now:Int,start:Int,end:Int)=if(start<=end)now>=start && now<end else now>=start || now<end
    fun quiet(c:Context,now:LocalTime=LocalTime.now()):Boolean{
        val p=c.prefs()
        return p.getBoolean("quiet",false) && within(now.hour*60+now.minute,p.getInt("quietStart",1320),p.getInt("quietEnd",420))
    }
    fun settings(a:Activity){
        val p=a.prefs()
        val pad=(18*a.resources.displayMetrics.density).toInt()
        val body=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(pad,0,pad,pad)}
        fun title(s:String,field:View){
            field.id=View.generateViewId()
            body.addView(TextView(a).apply{
            labelFor=field.id
            text=s;setTextColor(Metro.load(a).accent);setPadding(0,pad,0,pad/3)
        })}
        fun select(s:String,items:List<String>,key:String):Spinner{
            return Spinner(a).apply{
                title(s,this)
                adapter=ArrayAdapter(a,android.R.layout.simple_spinner_dropdown_item,items)
                setSelection(p.getInt(key,0));body.addView(this,-1,pad*3)
            }
        }
        fun handles(s:String,key:String):EditText{
            return EditText(a).apply{
                title(s,this)
                hint="@NTE_GL, @Ananta_EN";setText(p.getString(key,""));body.addView(this,-1,-2)
            }
        }
        val style=select("Notification style",styles,"alertStyle")
        val grouping=select("Group notifications",groups,"alertGroup")
        val only=handles("Only these accounts · blank allows all","onlyAlerts")
        val blocked=handles("Never alert for these accounts","noAlerts")
        body.addView(TextView(a).apply{text="Separate handles with commas. Feed mutes and blocked accounts take priority. Your reading filters stay unchanged."})
        val quiet=CheckBox(a).apply{text="Quiet hours";isChecked=p.getBoolean("quiet",false)}
        body.addView(quiet)
        var start=p.getInt("quietStart",1320)
        var end=p.getInt("quietEnd",420)
        fun clock(label:String,initial:Int,set:(Int)->Unit):Button{
            var time=initial
            fun format()="$label   %02d:%02d".format(time/60,time%60)
            return Button(a).apply{
                text=format();symbol("schedule",Metro.load(a).accent)
                setOnClickListener{TimePickerDialog(a,{_,h,m->time=h*60+m;set(time);text=format()},time/60,time%60,true).show()}
            }
        }
        val clocks=LinearLayout(a)
        val stack=a.resources.configuration.run{screenWidthDp<390*fontScale}
        if(stack)clocks.orientation=LinearLayout.VERTICAL
        fun slot()=if(stack)LinearLayout.LayoutParams(-1,-2) else LinearLayout.LayoutParams(0,-2,1f)
        clocks.addView(clock("From",start){start=it},slot())
        clocks.addView(clock("To",end){end=it},slot())
        fun enabled(on:Boolean){
            for(i in 0 until clocks.childCount)clocks.getChildAt(i).apply{isEnabled=on;alpha=if(on)1f else .55f}
        }
        enabled(quiet.isChecked)
        quiet.setOnCheckedChangeListener{_,on->enabled(on)}
        body.addView(clocks)
        body.addView(TextView(a).apply{text="Local time. Posts received during quiet hours still sync. Their alerts are skipped."})
        val battery=CheckBox(a).apply{text="Pause scheduled checks on low battery";isChecked=p.getBoolean("battery",true)}
        body.addView(battery)
        val dialog=ActionDialog(a).setTitle("alerts & background").setView(ScrollView(a).apply{addView(body)})
            .setNegativeButton("cancel",null).setPositiveButton("save",null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            if(quiet.isChecked && start==end){Toast.makeText(a,"Choose different start and end times",Toast.LENGTH_SHORT).show();return@setOnClickListener}
            p.edit().putInt("alertStyle",style.selectedItemPosition).putInt("alertGroup",grouping.selectedItemPosition)
                .putString("onlyAlerts",only.text.toString()).putString("noAlerts",blocked.text.toString())
                .putBoolean("quiet",quiet.isChecked).putInt("quietStart",start).putInt("quietEnd",end)
                .putBoolean("battery",battery.isChecked).apply()
            Subscriptions.schedule(a);dialog.dismiss()
        }
    }
    fun group(c:Context,source:String,account:String):String?=when(c.prefs().getInt("alertGroup",0)){
        0->"author-"+Offline.key(account.lowercase().ifBlank{source})
        1->"feed-"+source
        else->null
    }
    fun dir(c:Context)=File(c.cacheDir,"alert-actions").apply{mkdirs()}
    fun action(c:Context,key:String,field:String):Notification.Action{
        val intent=Intent(c,AlertReceiver::class.java).setAction(field).setData(Uri.parse("zwielicht://alert/$key"))
        val pi=PendingIntent.getBroadcast(c,0,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c,
            if(field=="saved")android.R.drawable.btn_star_big_on else android.R.drawable.ic_menu_view),
            if(field=="saved")"Save" else "Mark read",pi).build()
    }
    fun post(c:Context,p:JSONObject,url:String){
        val manager=c.getSystemService(NotificationManager::class.java)
        if(!manager.areNotificationsEnabled() || quiet(c) || !Subscriptions.notify(c,url))return
        if(manager.getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE)return
        val id=p.getString("id")
        val source=Offline.key(url)
        val key=Offline.key("$source-$id")
        val intent=Intent(c,Reader::class.java).putExtra("post",id).putExtra("origin",source).setData(Uri.parse("zwielicht://post/$key")).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tap=PendingIntent.getActivity(c,0,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title=p.optString("author").ifBlank{p.optString("channel")}
        val text=p.optString("text").take(350)
        val group=group(c,source,p.optString("author"))
        val builder=Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.signal).setContentTitle(title)
            .setContentText(text).setContentIntent(tap).setOnlyAlertOnce(true).setAutoCancel(true)
        if(group!=null)builder.setGroup(group).setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
        val style=c.prefs().getInt("alertStyle",0)
        if(style!=2)builder.setStyle(Notification.BigTextStyle().bigText(text))
        if(style==0 && p.optString("cover").isNotBlank())runCatching{
            val target=Glide.with(c).asBitmap().load(Offline.model(c,p.getString("cover"))).fitCenter().submit(880,520)
            try{
                val bitmap:Bitmap=target.get(5,TimeUnit.SECONDS)
                builder.setStyle(Notification.BigPictureStyle().bigPicture(bitmap.copy(Bitmap.Config.ARGB_8888,false)).setSummaryText(text.take(95)))
            }finally{Glide.with(c).clear(target)}
        }
        if(quiet(c)||!Subscriptions.notify(c,url))return
        val snapshot=p.optJSONObject("snapshot")
        if(snapshot!=null)runCatching{
            val dir=dir(c)
            dir.listFiles()?.sortedByDescending{it.lastModified()}?.forEachIndexed{i,f->
                if(i>=63 || f.lastModified()<System.currentTimeMillis()-604800000L)f.delete()
            }
            File(dir,key).writeText(snapshot.toString())
            builder.addAction(action(c,key,"saved")).addAction(action(c,key,"read"))
        }
        try{
            manager.notify(key,1,builder.build())
        }catch(e:RuntimeException){
            if(style!=0 || e is SecurityException)throw e
            // Rebuild without any bitmap extras if the rich notification was rejected.
            val simple=Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.signal)
                .setContentTitle(title).setContentText(text).setContentIntent(tap)
                .setOnlyAlertOnce(true).setAutoCancel(true).setStyle(Notification.BigTextStyle().bigText(text))
            if(group!=null)simple.setGroup(group)
            if(snapshot!=null && File(dir(c),key).isFile)
                simple.addAction(action(c,key,"saved")).addAction(action(c,key,"read"))
            manager.notify(key,1,simple.build())
        }
        Journal.add(c,key,title,text,snapshot?.optString("link").orEmpty())
        if(group!=null){
            val label=if(group.startsWith("feed-"))Subscription.read(c,url).label else title
            manager.notify(group,2,Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.signal)
                .setContentTitle(label).setContentText("New posts").setGroup(group).setGroupSummary(true)
                .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN).setOnlyAlertOnce(true)
                .setContentIntent(tap).setAutoCancel(true).build())
        }
    }
}

class AlertReceiver:BroadcastReceiver(){
    override fun onReceive(c:Context,intent:Intent){
        val key=intent.data?.lastPathSegment?:return
        val field=intent.action?:return
        if(!key.matches(Regex("[0-9a-f]{64}")) || field !in listOf("read","saved"))return
        val app=c.applicationContext
        val pending=goAsync()
        jobs.execute{
            try{
                val file=File(Alerts.dir(app),key)
                if(file.exists()){
                    Store.change(app,JSONObject(file.readText()),field,true)
                    file.delete()
                    app.prefs().edit().putLong("alertChange",System.nanoTime()).apply()
                }else android.os.Handler(app.mainLooper).post{
                    Toast.makeText(app,"Action expired · open the post in Zwielicht RSS",Toast.LENGTH_LONG).show()
                }
                val manager=app.getSystemService(NotificationManager::class.java)
                val active=manager.activeNotifications
                val group=active.firstOrNull{it.id==1 && it.tag==key}?.notification?.group
                manager.cancel(key,1)
                if(group!=null && active.none{it.id==1 && it.tag!=key && it.notification.group==group}){
                    manager.cancel(group,2)
                }
            }catch(_:Exception){android.util.Log.w("Zwielicht","Could not apply notification action")}
            finally{pending.finish()}
        }
    }
    companion object{private val jobs=Executors.newSingleThreadExecutor()}
}
