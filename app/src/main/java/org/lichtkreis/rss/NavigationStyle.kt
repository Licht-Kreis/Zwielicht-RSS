package org.lichtkreis.rss

import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.view.*
import android.widget.*
import androidx.core.graphics.ColorUtils

// Transparent command faces share the material of the bar underneath.
internal fun View.barFace(look:Metro,selected:Boolean=false){
    val d=resources.displayMetrics.density
    val radius=if(look.fluent)4f*d else 0f
    val color=if(selected)0x19ffffff else Color.TRANSPARENT
    fun shape(fill:Int)=GradientDrawable().apply{cornerRadius=radius;setColor(fill)}
    val face=StateListDrawable().apply{
        addState(intArrayOf(android.R.attr.state_focused),shape(0x35ffffff))
        addState(intArrayOf(android.R.attr.state_hovered),shape(0x21ffffff))
        addState(intArrayOf(),shape(color))
    }
    val ripple=RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(look.accent,62)),face,shape(Color.WHITE))
    background=if(selected && look.fluent){
        val indicator=GradientDrawable().apply{cornerRadius=2*d;setColor(look.accent)}
        LayerDrawable(arrayOf(ripple,indicator)).apply{
            setLayerSize(1,(29*d).toInt(),(3*d).toInt())
            setLayerGravity(1,Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        }
    }else ripple
}

internal fun TextView.destination(look:Metro){
    val d=resources.displayMetrics.density
    val contrast=context.prefs().getBoolean("contrast",false)
    val primary=isSelected || contrast
    isFocusable=true
    barFace(look,look.fluent && isSelected)
    if(look.fluent){
        setTextColor(if(primary)Color.WHITE else 0xffd5d7db.toInt())
        val icon=DockIcon(text.toString(),if(isSelected)look.accent else currentTextColor,(20*d).toInt())
        setCompoundDrawables(null,icon,null,null)
        typeface=Typeface.create(if(isSelected)"sans-serif-medium" else "sans-serif",0)
    }else{
        // The pivot is a single continuous line of type, with the next section peeking in.
        setTextColor(if(isSelected)Color.WHITE else if(contrast)look.accent else 0xffb2b4bc.toInt())
        typeface=Typeface.create("sans-serif-light",0)
        letterSpacing=-.035f
        setCompoundDrawables(null,null,null,null)
    }
}

internal fun TextView.wordmark(fluent:Boolean){
    letterSpacing=if(fluent)0f else .095f
    typeface=Typeface.create(if(fluent)"sans-serif-medium" else "sans-serif",0)
    if(fluent)setTextColor(Color.WHITE)
}

// Keep the Android switch's keyboard and TalkBack behavior, including its
// native checked state and drag gesture. Only the two drawables are replaced.
internal fun Switch.styleToggle(look:Metro){
    val density=resources.displayMetrics.density
    fun dp(n:Int)=(density*n+.5f).toInt()
    val high=context.prefs().getBoolean("contrast",false)
    val edge=if(high)Color.WHITE else 0xffb5b5b5.toInt()
    val radius=if(look.fluent)dp(11).toFloat() else 0f
    val on=isChecked
    trackTintList=null
    thumbTintList=null
    splitTrack=false
    switchMinWidth=dp(44)
    trackDrawable=GradientDrawable().apply{
        setSize(dp(44),dp(22))
        cornerRadius=radius
        setColor(if(on)look.accent else 0x18000000)
        if(!on)setStroke(dp(if(high || !look.fluent)2 else 1),edge)
    }
    // Switch subtracts drawable padding when it calculates travel. Keep the
    // full 22 dp footprint and inset the visible thumb only during painting.
    thumbDrawable=object:GradientDrawable(){
        init{
            setSize(dp(22),dp(22))
            cornerRadius=radius
            setColor(if(on)Color.BLACK else Color.WHITE)
        }
        override fun draw(canvas:Canvas){
            val state=canvas.save()
            canvas.scale(14f/22f,14f/22f,bounds.exactCenterX(),bounds.exactCenterY())
            super.draw(canvas)
            canvas.restoreToCount(state)
        }
    }
}
