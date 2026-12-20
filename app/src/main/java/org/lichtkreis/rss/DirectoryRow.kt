package org.lichtkreis.rss

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.*
import androidx.core.view.ViewCompat
import org.json.JSONObject

/** Same group tree in the scope picker and subscription editor. The line is
 * drawn in the gutter so it cannot overlap an avatar or a wrapped label. */
internal class DirectoryRow(c:Context):FrameLayout(c){
    private val look=Metro.load(c)
    private fun dp(n:Int)=(n*resources.displayMetrics.density+.5f).toInt()
    private val branch=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeWidth=dp(1).coerceAtLeast(1).toFloat()}
    private val card=LinearLayout(c)
    private val portrait=Portrait(c)
    private val name=TextView(c)
    private val info=TextView(c)
    private val badge=TextView(c)
    private var nested=false
    private var last=false
    init{
        setWillNotDraw(false)
        card.orientation=LinearLayout.VERTICAL
        card.minimumHeight=dp(48)
        card.gravity=Gravity.CENTER_VERTICAL
        card.setPadding(dp(12),dp(9),dp(12),dp(9))
        val head=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL}
        head.addView(portrait,LinearLayout.LayoutParams(dp(30),dp(30)).apply{marginEnd=dp(10)})
        name.apply{maxLines=3;ellipsize=TextUtils.TruncateAt.END;metroType()}
        head.addView(name,LinearLayout.LayoutParams(0,-2,1f))
        badge.apply{gravity=Gravity.CENTER;textSize=12f;minWidth=dp(28);setPadding(dp(7),dp(3),dp(7),dp(3))}
        head.addView(badge,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(8)})
        card.addView(head,-1,-2)
        info.apply{textSize=13f;setPadding(0,dp(5),0,0);setLineSpacing(dp(2).toFloat(),1f)}
        card.addView(info,-1,-2)
        addView(card,-1,-2)
    }
    fun bind(label:String,icon:String,ink:Int,heading:Boolean=false,child:Boolean=false,end:Boolean=false,
             publication:Publication?=null,details:String="",error:Boolean=false,active:Boolean=false,
             description:String=label){
        nested=child;last=end
        branch.color=ink;branch.alpha=145
        setPaddingRelative(if(child)dp(27) else 0,if(heading)dp(6) else 0,0,0)
        card.acrylic(look,active,radius=if(heading)14 else 11,panel=heading)
        card.isActivated=active
        ViewCompat.setAccessibilityHeading(this,heading)
        contentDescription=description
        val fg=if(active)Color.BLACK else if(heading)ink else Color.WHITE
        name.text=label
        name.setTextColor(fg)
        name.textSize=if(heading)18f else 16f
        name.typeface=Typeface.create(if(heading && !look.fluent)"sans-serif-light" else "sans-serif-medium",0)
        portrait.visibility=if(publication==null)GONE else VISIBLE
        if(publication!=null){
            portrait.bind(JSONObject().put("author",label).put("avatar",publication.avatar))
            name.setCompoundDrawablesRelative(null,null,null,null)
        }else{
            portrait.clear()
            name.symbol(icon,if(active)Color.BLACK else ink,19)
        }
        badge.visibility=if(publication==null && !active)GONE else VISIBLE
        if(badge.visibility==VISIBLE){
            badge.text=(if(active)"✓" else "")+(publication?.let{if(active)"  "+it.count else it.count.toString()}?:"")
            badge.setTextColor(if(active)Color.BLACK else ink)
            badge.background=GradientDrawable().apply{
                cornerRadius=if(look.fluent)dp(12).toFloat() else 0f
                setColor(if(active)0x19000000 else 0x18ffffff)
            }
        }
        info.visibility=if(details.isBlank())GONE else VISIBLE
        info.text=details
        info.setTextColor(if(error)0xffff9981.toInt() else 0xffbfcddc.toInt())
        invalidate()
    }
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas)
        if(!nested)return
        val rtl=layoutDirection==LAYOUT_DIRECTION_RTL
        val x=if(rtl)width-dp(13).toFloat() else dp(13).toFloat()
        val y=height*.5f
        canvas.drawLine(x,0f,x,if(last)y else height.toFloat(),branch)
        canvas.drawLine(x,y,if(rtl)width-dp(24).toFloat() else dp(24).toFloat(),y,branch)
    }
}

internal data class ScopeEntry(
    val label:String,val icon:String,val ink:Int,val heading:Boolean=false,val parent:String?=null,
    val publication:Publication?=null,val active:Boolean=false,val open:()->Unit
)

internal class ScopeAdapter:BaseAdapter(){
    private var rows=listOf<ScopeEntry>()
    fun update(entries:List<ScopeEntry>){rows=entries;notifyDataSetChanged()}
    override fun getCount()=rows.size
    override fun getItem(position:Int)=rows[position].label
    override fun getItemId(position:Int)=position.toLong()
    fun choose(position:Int){rows.getOrNull(position)?.open?.invoke()}
    override fun getView(position:Int,recycled:android.view.View?,parent:android.view.ViewGroup):android.view.View{
        val row=rows[position]
        val view=recycled as? DirectoryRow?:DirectoryRow(parent.context)
        val caption=buildString{
            if(row.heading)append("Group, ")
            append(row.label)
            row.publication?.let{append(", "+it.count+if(it.count==1)" post" else " posts")}
            row.parent?.let{append(", in $it")}
            if(row.active)append(", selected")
        }
        view.bind(row.label,row.icon,row.ink,row.heading,row.parent!=null,
            rows.getOrNull(position+1)?.parent!=row.parent,row.publication,active=row.active,description=caption)
        return view
    }
}
