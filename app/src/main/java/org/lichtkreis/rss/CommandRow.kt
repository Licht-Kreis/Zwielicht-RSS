package org.lichtkreis.rss

import android.content.Context
import android.graphics.Color
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Keep primary commands in view, even when folding or moving to split screen.
 * Prefer inline labels, then captions below icons, then labelled icon buttons. */
internal class CommandRow(c:Context):LinearLayout(c){
    private val measuring=TextPaint()
    private var lastWidth=-1
    private var previous=emptyList<Pair<TextView,String>>()
    init{gravity=Gravity.CENTER;isBaselineAligned=false}
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        val width=MeasureSpec.getSize(widthMeasureSpec)-paddingLeft-paddingRight
        val buttons=(0 until childCount).mapNotNull{
            (getChildAt(it) as? TextView)?.takeIf{b->b.visibility!=View.GONE}?.let{b->b to b.text.toString()}
        }
        if(buttons.isNotEmpty() && width>0 && (width!=lastWidth || previous!=buttons)){
            lastWidth=width
            previous=buttons
            val metrics=resources.displayMetrics
            fun px(n:Int)=(metrics.density*n+.5f).toInt()
            fun widths(sp:Float,extra:Int)=buttons.map{(button,label)->
                measuring.set(button.paint)
                measuring.textSize=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,sp,metrics)
                maxOf(px(48),measuring.measureText(context.uiTitle(label)).toInt()+px(extra))
            }
            var sizes=widths(14f,52)
            val stacked=sizes.sum()>width
            if(stacked)sizes=widths(12f,17)
            val icons=sizes.sum()>width
            if(icons)sizes=List(buttons.size){px(48)}
            val free=(width-sizes.sum()).coerceIn(0,px(50)*buttons.size)
            val look=Metro.load(context)
            buttons.forEachIndexed{i,(button,role)->
                val active=role=="saved"
                button.isSelected=active
                button.setTextColor(if(active)Color.BLACK else look.accent)
                button.command(role,icons)
                button.contentDescription=context.uiTitle(when(role){
                    "saved"->"remove bookmark"
                    "sync again"->"Sync in progress, queue another check"
                    "queued"->"Sync queued"
                    "HD"->"load high resolution image"
                    "original ↗"->"open original"
                    else->role
                })
                if(icons)button.tooltipText=button.contentDescription
                if(active)button.acrylic(look,true,inset=true)
                if(stacked && !icons){
                    button.setPadding(px(4),px(7),px(4),px(7))
                    button.textSize=12f
                    button.symbol(role,button.currentTextColor,18,true)
                }else if(active && !icons)button.symbol(role,Color.BLACK,18)
                button.maxLines=1
                button.layoutParams.width=sizes[i]+free/buttons.size
            }
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
}
