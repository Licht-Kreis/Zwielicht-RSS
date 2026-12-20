package org.lichtkreis.rss

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.view.ViewGroup
import android.widget.*
import org.json.*
import java.text.DateFormat
import java.util.Date

internal object Journal{
    fun entries(c:Context)=JSONArray(c.prefs().getString("journal","[]")).objects()
    @Synchronized fun add(c:Context,key:String,title:String,text:String,link:String){
        val next=JSONArray().put(JSONObject().put("key",key).put("title",title.take(96)).put("text",text.take(350))
            .put("at",System.currentTimeMillis()).put("link",link.takeIf{it.startsWith("https://") && it.length<=2048}.orEmpty()))
        entries(c).filter{it.optString("key")!=key}.take(99).forEach{next.put(it)}
        c.prefs().edit().putString("journal",next.toString()).apply()
    }
    @Synchronized fun clear(c:Context){c.prefs().edit().remove("journal").apply()}
    fun show(c:Context){
        val items=entries(c)
        val dialog=ActionDialog(c).setTitle("Notification history").setNegativeButton("close",null)
        if(items.isEmpty()){dialog.setMessage("Your last 100 post alerts will appear here.").show();return}
        val list=ListView(c)
        val d=c.resources.displayMetrics.density
        val pad=(14*d).toInt()
        val stamp=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT)
        val accent=Metro.load(c).accent
        list.divider=android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        list.dividerHeight=(5*d).toInt()
        list.adapter=object:BaseAdapter(){
            override fun areAllItemsEnabled()=false
            override fun isEnabled(position:Int)=items[position].optString("link").startsWith("https://")
            override fun getCount()=items.size
            override fun getItem(i:Int)=items[i]
            override fun getItemId(i:Int)=i.toLong()
            override fun getView(i:Int,recycled:android.view.View?,parent:ViewGroup):android.view.View{
                val item=items[i]
                val cell=recycled as? LinearLayout?:LinearLayout(c).apply{
                    orientation=LinearLayout.VERTICAL;glass();setPadding(pad,pad,pad,pad)
                    addView(TextView(c).apply{setTextColor(accent);textSize=16f;typeface=android.graphics.Typeface.DEFAULT_BOLD})
                    addView(TextView(c).apply{setTextColor(Color.WHITE);textSize=15f;setPadding(0,pad/3,0,pad/2)})
                    addView(TextView(c).apply{textSize=13f;setTextColor(Color.LTGRAY)})
                }
                (cell.getChildAt(0) as TextView).text=item.optString("title")
                (cell.getChildAt(1) as TextView).text=item.optString("text")
                (cell.getChildAt(2) as TextView).text=stamp.format(Date(item.getLong("at")))+if(isEnabled(i))"    Open original ↗" else ""
                return cell
            }
        }
        list.setOnItemClickListener{_,_,i,_->
            val link=items[i].optString("link")
            if(link.startsWith("https://"))runCatching{c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(link)))}
                .onFailure{Toast.makeText(c,"No browser available",Toast.LENGTH_SHORT).show()}
        }
        dialog.setView(list).setNeutralButton("clear"){_,_->clear(c)}.show()
    }
}
