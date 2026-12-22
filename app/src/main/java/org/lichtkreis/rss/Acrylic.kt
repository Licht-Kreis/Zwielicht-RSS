package org.lichtkreis.rss

import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.graphics.ColorUtils

// All surfaces in a window share the wallpaper's diffused bitmap.
internal class Acrylic(private val owner:View?,private val radius:Float,private val tone:Int,private val selected:Boolean,
                      private val panel:Boolean,private val swatch:Boolean,private val contrast:Boolean):Drawable(){
    companion object{
        private val grain by lazy {
            val r=java.util.Random(71)
            Bitmap.createBitmap(IntArray(64*64){ if(r.nextBoolean())0x04ffffff else 0x03000000 },
                64,64,Bitmap.Config.ARGB_8888)
        }
    }
    private val sheet=Paint(Paint.ANTI_ALIAS_FLAG)
    private val texture=Paint().apply{shader=BitmapShader(grain,Shader.TileMode.REPEAT,Shader.TileMode.REPEAT)}
    private val rim=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=1.5f}
    private val area=RectF()
    private var opacity=255
    private var source:Bitmap?=null
    private val haze=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val offset=IntArray(2)
    private val transform=Matrix()
    private fun diffuse(c:Canvas){
        val host=owner?:return
        if(swatch || selected || contrast)return
        if(radius==0f)return // Metro uses a flat translucent material.
        var parent:View?=host
        while(parent!=null && parent.background !is Ribbon)parent=parent.parent as? View
        val wall=(parent?.background as? Ribbon)?:return
        val bitmap=wall.frost?:return
        if(source!==bitmap){
            haze.shader=BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
            source=bitmap
        }
        host.getLocationInWindow(offset)
        val x=offset[0];val y=offset[1]
        parent.getLocationInWindow(offset)
        transform.setScale(parent.width.toFloat()/bitmap.width,parent.height.toFloat()/bitmap.height)
        transform.postTranslate((offset[0]-x-host.scrollX).toFloat(),(offset[1]-y-host.scrollY).toFloat())
        haze.shader.setLocalMatrix(transform)
        haze.alpha=opacity*(if(panel)185 else 132)/255
        c.drawRoundRect(area,radius,radius,haze)
    }
    override fun onBoundsChange(b:Rect){
        if(b.isEmpty)return
        area.set(b)
        val metro=radius==0f
        val stroke=if(contrast)2f else 1f
        rim.strokeWidth=stroke
        area.inset(stroke*.5f,stroke*.5f)
        val base=when{
            selected->tone
            metro->if(panel)0xd2111111.toInt() else 0xc52a2a2a.toInt()
            panel->0xad17191f.toInt()
            else->0x9e292c33.toInt()
        }
        val colors=when{
            contrast && !selected->intArrayOf(Color.BLACK,Color.BLACK,Color.BLACK)
            swatch || metro->intArrayOf(base,base,base)
            selected->intArrayOf(ColorUtils.blendARGB(base,Color.WHITE,.10f),
                ColorUtils.setAlphaComponent(base,242),ColorUtils.setAlphaComponent(base,224))
            else->intArrayOf(ColorUtils.blendARGB(base,Color.WHITE,if(panel).024f else .044f),
                base,if(panel)0xbb13151b.toInt() else 0xb3212328.toInt())
        }
        sheet.shader=LinearGradient(0f,area.top,0f,area.bottom,colors,floatArrayOf(0f,.48f,1f),Shader.TileMode.CLAMP)
        rim.shader=LinearGradient(area.left,area.top,area.left+area.width()*.18f,area.bottom,
            if(contrast)Color.WHITE else if(selected)0xbaffffff.toInt() else 0x46ffffff,if(contrast)Color.LTGRAY else 0x19cbe5ff,Shader.TileMode.CLAMP)
    }
    override fun draw(c:Canvas){
        if(bounds.isEmpty)return
        diffuse(c)
        c.drawRoundRect(area,radius,radius,sheet)
        if(radius>0f && !swatch && !contrast)c.drawRoundRect(area,radius,radius,texture)
        if(radius>0f || contrast)c.drawRoundRect(area,radius,radius,rim)
    }
    override fun getOutline(out:Outline){out.setRoundRect(bounds,radius)}
    override fun setAlpha(a:Int){opacity=a;sheet.alpha=a;texture.alpha=a;rim.alpha=a;invalidateSelf()}
    override fun getAlpha()=opacity
    override fun setColorFilter(f:ColorFilter?){sheet.colorFilter=f;invalidateSelf()}
    @Deprecated("legacy") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
internal fun View.acrylic(look:Metro,active:Boolean=false,radius:Int=12,inset:Boolean=false,
                          panel:Boolean=false,tone:Int=look.accent,swatch:Boolean=false){
    val d=resources.displayMetrics.density
    val corner=if(!look.fluent)0f else minOf(radius,if(panel)8 else 4)*d
    val glass=Acrylic(this,corner,tone,active,panel,swatch,context.prefs().getBoolean("contrast",false))
    val effect=if(panel)glass else RippleDrawable(ColorStateList.valueOf(
        if(active)0x23000000 else ColorUtils.setAlphaComponent(look.accent,65)),glass,null)
    val horizontal=(2*d).toInt()
    val vertical=((if(look.fluent)5 else 4)*d).toInt()
    val l=paddingLeft;val t=paddingTop;val r=paddingRight;val b=paddingBottom
    background=if(inset)InsetDrawable(effect,horizontal,vertical,horizontal,vertical) else effect
    setPadding(l,t,r,b)
}
internal fun View.styleControls(look:Metro){
    val target=(48*resources.displayMetrics.density).toInt()
    when(this){
        is EditText->{
            minimumHeight=maxOf(minimumHeight,target)
            backgroundTintList=ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused),intArrayOf()),
                intArrayOf(look.accent,0xff9aaabe.toInt()))
            setHintTextColor(0xffb8c3cf.toInt())
        }
        is CompoundButton->{
            minimumHeight=maxOf(minimumHeight,target)
            buttonTintList=ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),
                intArrayOf(look.accent,0xffc4ccdb.toInt()))
            chrome()
        }
        is Button,is ImageButton,is Spinner->{
            minimumHeight=maxOf(minimumHeight,target)
            backgroundTintList=null
            acrylic(look,inset=true)
        }
        is ViewGroup->for(i in 0 until childCount)getChildAt(i).styleControls(look)
    }
}
