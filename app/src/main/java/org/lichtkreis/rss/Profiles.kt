package org.lichtkreis.rss

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.*
import android.widget.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun JSONObject.accountId():String=accountHandle().lowercase(Locale.ROOT).ifBlank{
    optString("origin")+"|"+accountName().lowercase(Locale.ROOT)
}
internal fun Context.favorites()=JSONObject(prefs().getString("favorites","{}")!!)
internal fun Context.favorite(id:String,label:String?){
    val entries=favorites()
    if(label==null)entries.remove(id) else entries.put(id,label)
    prefs().edit().putString("favorites",entries.toString()).apply()
}

internal class ProfilePanel(c:Context,val key:String,back:()->Unit,private val open:(JSONObject)->Unit):LinearLayout(c){
    private val look=Metro.load(c)
    private val accent=look.accent
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun text(value:String,size:Int,ink:Int=Color.WHITE)=TextView(context).apply{
        text=value;textSize=size.toFloat();setTextColor(ink);metroType()
    }
    private val photo=Portrait(c)
    private val name=text(c.favorites().optString(key,"Account"),27)
    private val handle=text("",16,accent)
    private val summary=text("Loading posts…",15,0xffc7d5e3.toInt())
    private val star=text("",14,accent)
    private val list=ListView(c)
    private var items=listOf<JSONObject>()
    private val posts=object:BaseAdapter(){
        override fun getCount()=items.size
        override fun getItem(i:Int)=items[i]
        override fun getItemId(i:Int)=i.toLong()
        override fun getView(i:Int,old:View?,parent:ViewGroup):View{
            val p=items[i]
            val cell=old as? LinearLayout?:LinearLayout(context).apply{
                orientation=VERTICAL
                glass()
                setPadding(dp(14),dp(12),dp(14),dp(12))
                addView(text("",13,accent))
                addView(text("",16).apply{maxLines=4;ellipsize=TextUtils.TruncateAt.END;setPadding(0,dp(5),0,0)})
            }
            val media=p.optJSONArray("media")?.length()?:0
            (cell.getChildAt(0) as TextView).text=markers(p)+p.published()+if(media>0)"    ·    $media media" else ""
            (cell.getChildAt(1) as TextView).text=p.optString("title").ifBlank{p.optString("text")}.ifBlank{"Open post"}
            return cell
        }
    }
    init{
        orientation=VERTICAL;isClickable=true
        val pad=dp(maxOf(16,(resources.configuration.screenWidthDp-680)/2))
        setPadding(pad,dp(6),pad,0)
        val compact=resources.configuration.screenWidthDp<345*resources.configuration.fontScale
        val bar=LinearLayout(c)
        bar.addView(text("back",15,accent).apply{command("back",compact);setOnClickListener{back()}})
        bar.addView(text(if(look.fluent)"Account" else "ACCOUNT",13,accent).apply{wordmark(look.fluent);gravity=Gravity.CENTER},LayoutParams(0,dp(48),1f))
        bar.addView(star);addView(bar,-1,-2)
        fun refresh(){
            star.text=if(c.favorites().has(key))"unfavorite" else "favorite"
            star.isSelected=c.favorites().has(key)
            star.setTextColor(if(star.isSelected)Color.BLACK else accent)
            star.command(star.text.toString(),compact)
            if(star.isSelected){
                star.acrylic(look,true,inset=true)
                if(!compact)star.symbol("favorite",Color.BLACK)
            }
        }
        refresh()
        star.setOnClickListener{
            c.favorite(key,if(c.favorites().has(key))null else (name.text.toString()+" "+handle.text).trim())
            refresh()
        }
        val info=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(17),0,dp(14))}
        info.addView(photo,dp(56),dp(56))
        info.addView(LinearLayout(c).apply{
            orientation=VERTICAL;setPadding(dp(14),0,0,0)
            name.maxLines=2;name.ellipsize=TextUtils.TruncateAt.END;addView(name);addView(handle)
        },LayoutParams(0,-2,1f))
        addView(info,-1,-2)
        summary.setPadding(0,0,0,dp(14));addView(summary,-1,-2)
        list.adapter=posts;list.divider=android.graphics.drawable.ColorDrawable(Color.TRANSPARENT);list.dividerHeight=dp(6)
        list.setOnItemClickListener{_,_,i,_->open(items[i])}
        addView(list,LayoutParams(-1,0,1f))
    }
    fun show(rows:List<JSONObject>){
        items=rows
        val p=items.firstOrNull()
        if(p!=null){
            photo.bind(p);name.text=p.accountName();handle.text=p.accountHandle().ifBlank{p.optString("channel")}
        }
        summary.text=if(items.isEmpty())"No matching posts in the local feed cache."
        else "${items.size} posts    ·    ${items.count{!it.optBoolean("read")}} unread    ·    ${items.count{it.optBoolean("saved")}} saved"
        posts.notifyDataSetChanged()
    }
}
internal object ReadingSummary{
    fun show(c:Context,days:JSONObject){
        val now=LocalDate.now()
        val recent=(0L..29L).map{now.minusDays(it)}
        val accent=Metro.load(c).accent
        fun count(day:LocalDate,field:String)=days.optJSONObject(day.toString())?.optInt(field)?:0
        fun sum(n:Int,field:String)=recent.take(n).sumOf{count(it,field)}
        val body=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL}
        val d=c.resources.displayMetrics.density
        fun line(s:String,sp:Int,color:Int=Color.WHITE){
            body.addView(TextView(c).apply{text=s;textSize=sp.toFloat();setTextColor(color);setPadding(0,(d*7).toInt(),0,(d*3).toInt())})
        }
        val margin=(d*21).toInt();body.setPadding(margin,0,margin,margin)
        line("${sum(7,"read")} read in 7 days",24,accent)
        line("Last 7 days  ·  ${sum(7,"saved")} bookmarks added",15)
        val peak=recent.take(7).maxOf{count(it,"read")}.coerceAtLeast(1)
        for(day in recent.take(7).reversed()){
            val n=count(day,"read")
            line((if(day==now)"Today" else day.format(DateTimeFormatter.ofPattern("EEE d MMM",Locale.ENGLISH)))+"   ·   $n",13)
            body.addView(ProgressBar(c,null,android.R.attr.progressBarStyleHorizontal).apply{
                max=peak;progress=n;progressTintList=android.content.res.ColorStateList.valueOf(accent)
            },-1,(d*9).toInt())
        }
        line("Last 30 days",18,accent)
        line("${sum(30,"read")} read    ·    ${sum(30,"saved")} saved\n${recent.count{count(it,"read")>0}} active reading days",15)
        line("Counts changes to read or saved, including batch actions. Totals stay on this device.",13,Color.LTGRAY)
        ActionDialog(c).setTitle("reading activity").setView(ScrollView(c).apply{addView(body)}).setPositiveButton("done",null).show()
    }
}
