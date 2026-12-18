package org.lichtkreis.rss

import android.content.Context
import android.graphics.*
import android.graphics.drawable.*
import android.view.*
import android.widget.*
import com.bumptech.glide.Glide
import org.json.JSONObject

internal fun View.glass(radius:Int=16){
    val look=Metro.load(context)
    acrylic(look,radius=radius,panel=true)
    clipToOutline=look.fluent
}
internal fun View.surface(){
    val look=Metro.load(context)
    if(look.fluent || look.metroArt!=0)background=Ribbon(look) else setBackgroundColor(Color.BLACK)
}

internal class Portrait(context:Context):FrameLayout(context){
    private val letter=TextView(context).apply{
        gravity=Gravity.CENTER;textSize=13f;setTextColor(Color.BLACK);setTypeface(null,Typeface.BOLD)
    }
    private val photo=ImageView(context)
    init{
        background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Metro.load(context).accent)}
        clipToOutline=true;addView(letter,-1,-1);addView(photo,-1,-1)
    }
    fun clear(){Glide.with(context.applicationContext).clear(photo)}
    fun bind(p:JSONObject){
        val name=p.optString("author").ifBlank{p.optString("channel")}.trim().trimStart('@')
        letter.text=if(name.isEmpty())"•" else name.substring(0,name.offsetByCodePoints(0,1)).uppercase()
        if(Metro.load(context).fluent){
            val colors=intArrayOf(0xff81e6ff.toInt(),0xffb6acff.toInt(),0xffffbf9c.toInt(),0xff81edca.toInt(),0xffffb5dc.toInt())
            (background as GradientDrawable).setColor(colors[Math.floorMod(name.hashCode(),colors.size)])
        }
        contentDescription="Avatar · $name"
        val url=p.optString("avatar")
        val loader=Glide.with(context)
        if(url.isBlank()){loader.clear(photo);photo.setImageDrawable(null)}
        else loader.load(url).override((resources.displayMetrics.density*36).toInt()).dontAnimate().circleCrop().into(photo)
    }
}

// Compact line icons for the four destinations in the Fluent dock.
internal class DockIcon(private val section:String,ink:Int,size:Int):Drawable(){
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{
        color=ink;style=Paint.Style.STROKE;strokeWidth=1.75f;strokeJoin=Paint.Join.ROUND;strokeCap=Paint.Cap.ROUND
    }
    init{setBounds(0,0,size,size)}
    override fun draw(canvas:Canvas)=with(canvas){
        save();scale(bounds.width()/24f,bounds.height()/24f)
        when(section){
            "latest"->{
                drawRoundRect(3f,4f,21f,20f,3f,3f,pen)
                drawLine(7f,9f,17f,9f,pen);drawLine(7f,14f,13f,14f,pen)
            }
            "channels"->{
                drawCircle(5f,6f,2.5f,pen);drawCircle(5f,18f,2.5f,pen)
                drawLine(11f,5f,22f,5f,pen);drawLine(11f,9f,18f,9f,pen)
                drawLine(11f,16f,22f,16f,pen);drawLine(11f,20f,18f,20f,pen)
            }
            "media"->{
                drawRoundRect(2f,4f,22f,20f,3f,3f,pen)
                drawCircle(8f,9f,1.5f,pen)
                drawLine(5f,19f,14f,11f,pen);drawLine(14f,11f,21f,17f,pen)
            }
            "unread"->{
                drawArc(3f,3f,21f,21f,3f,264f,false,pen)
                drawCircle(18f,6f,2.8f,pen)
            }
            else->drawPath(Path().apply{moveTo(5f,3f);lineTo(19f,3f);lineTo(19f,21f);lineTo(12f,16f);lineTo(5f,21f);close()},pen)
        }
        restore()
    }
    override fun setAlpha(alpha:Int){pen.alpha=alpha}
    override fun setColorFilter(filter:ColorFilter?){pen.colorFilter=filter}
    @Deprecated("legacy") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
