package org.lichtkreis.rss

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.view.*
import android.widget.*
import androidx.core.graphics.PathParser

private fun glyph(label:String):String=when(label.lowercase().substringBefore(" ▾")){
    "archive settings"->"M2 5H6M10 5H22M2 12H14M18 12H22M2 19H8M12 19H22M6 3H10V7H6ZM14 10H18V14H14ZM8 17H12V21H8Z"
    "app icon"->"M4 3H20V21H4ZM8 8H16L8 16H16"
    "github updates"->"M5 13V19H19V13M12 15V3M7 8L12 3L17 8"
    "high contrast"->"M12 2A10 10 0 1 1 11.99 2M12 2V22M15 6V18M18 9V15"
    "account profile"->"M16 7a4 4 0 1 1 -8 0a4 4 0 1 1 8 0M4 21Q4 14 12 14Q20 14 20 21"
    "all posts"->"M3 4H10V11H3ZM14 4H21V11H14ZM3 15H10V21H3ZM14 15H21V21H14Z"
    "videos only"->"M2 4H22V20H2ZM10 8L16 12L10 16Z"
    "images + videos"->"M3 3H16V9M3 3V16H7M9 10H22V21H9ZM14 13L18 15L14 18Z"
    "text only"->"M4 5H20M4 10H20M4 15H20M4 20H13"
    "offline gallery","any media","images only","media"->"M3 4H21V20H3ZM3 17L10 10L15 15L18 12L21 15"
    "pin"->"M9 3H19L17 6V12L20 15H6L9 12V6L7 3ZM13 15L12 22"
    "favorite","unfavorite"->"M12 2L15 9L22 9L17 14L19 22L12 18L5 22L7 14L2 9L9 9Z"
    "combine duplicate posts"->"M8 8H21V21H8ZM4 15H3V3H15V4M11 14L14 17L18 12"
    "reading activity","activity"->"M3 3V21H22M7 17V12M12 17V5M17 17V9"
    "portable backup","automatic backup","backup & restore","restore"->"M3 12A9 9 0 1 1 5 18M3 6V12H9M12 7V12L16 15"
    "all","select posts"->"M3 3H21V21H3ZM7 12L10 16L17 8"
    "sections","actions"->"M3 6H6M10 6H21M3 12H6M10 12H21M3 18H6M10 18H21"
    "discover"->"M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12M16 8L13 13L8 16L11 11Z"
    "black"->"M3 3H21V21H3ZM7 7H17V17H7Z"
    "prism"->"M12 2L22 20H2ZM12 2L14 15L2 20M14 15L22 20"
    "mosaic"->"M2 3H12V11H2ZM16 3H22V11H16ZM2 15H8V21H2ZM12 15H22V21H12Z"
    "skyline"->"M2 21V12H7V21M7 21V5H15V21M11 5V2M15 21V9H22V21ZM10 9H12M10 13H12"
    "transit"->"M2 18H8L18 8H22M2 5H6L18 17H22M7 18a2 2 0 1 0 0 .1M17 8a2 2 0 1 0 0 .1"
    "rotate gallery covers"->"M3 7H17V21H3ZM7 3H21V17M5 17L9 13L12 16L15 14"
    "shuffle"->"M3 6H6Q9 6 12 12T18 18H21M18 15L21 18L18 21M3 18H6Q8 18 10 15M14 9Q16 6 18 6H21M18 3L21 6L18 9"
    "direction"->"M12 2V22M2 12H22M9 5L12 2L15 5M9 19L12 22L15 19M5 9L2 12L5 15M19 9L22 12L19 15"
    "slide up"->"M12 20V4M5 11L12 4L19 11"
    "slide left"->"M20 12H4M11 5L4 12L11 19"
    "aurora"->"M2 18Q6 1 11 10T22 5M2 22Q8 6 13 15T22 11"
    "dusk"->"M2 16H22M6 16A6 6 0 0 1 18 16M5 20H19M12 4V7"
    "ink"->"M12 2Q4 12 5 16A7 7 0 0 0 19 16Q20 12 12 2Z"
    "compact"->"M3 5H21M3 10H21M3 15H21M3 20H21"
    "balanced"->"M3 5H21M3 12H21M3 19H21"
    "spacious"->"M3 5H21M3 19H21"
    "source"->"M2 5H22V19H2ZM3 17L9 11L13 15L17 11L22 16"
    "medium"->"M5 7H19V17H5Z"
    "original"->"M2 3H22V21H2ZM7 12H17M12 7V17"
    "search"->"M17 10a7 7 0 1 1 -14 0a7 7 0 1 1 14 0M15 15L21 21"
    "feeds","manage feeds  ›","use licht kreis archive"->"M4 4A16 16 0 0 1 20 20M4 10A10 10 0 0 1 14 20M6 19a1 1 0 1 1 -2 0a1 1 0 1 1 2 0"
    "connect","retry","sync","sync again","syncing…","sync this feed","add & sync"->"M20 10A8 8 0 0 0 6 6L4 9M4 4V9H9M4 14A8 8 0 0 0 18 18L20 15M15 15H20V20"
    "filters"->"M3 5H21L14 13V19L10 21V13Z"
    "all channels","folders","groups"->"M3 6Q3 4 5 4H10L12 7H21V19H3Z"
    "masonry"->"M3 3H10V14H3ZM14 3H21V9H14ZM14 13H21V21H14ZM3 18H10V21H3Z"
    "square grid","metro"->"M3 3H10V10H3ZM14 3H21V10H14ZM3 14H10V21H3ZM14 14H21V21H14Z"
    "list"->"M3 5H4M8 5H21M3 12H4M8 12H21M3 19H4M8 19H21"
    "fluent"->"M2 9L12 3L22 9L12 15ZM2 14L12 20L22 14"
    "done","apply","keep read","mark read"->"M4 12L10 18L21 6"
    "mute words & authors"->"M3 9H7L12 5V19L7 15H3ZM16 9L22 15M16 15L22 9"
    "switch to newest first"->"M6 20V4L2 8M6 4L10 8M13 6H21M13 12H19M13 18H17"
    "switch to oldest first"->"M6 4V20L2 16M6 20L10 16M13 6H17M13 12H19M13 18H21"
    "edit active filter"->"M4 16L17 3L21 7L8 20L3 21ZM14 6L18 10"
    "clear collection","delete","remove","remove feed","clear","clear offline media"->"M3 6H21M9 6V3H15V6M6 6L7 21H17L18 6M10 10V17M14 10V17"
    "close","cancel","clear search"->"M5 5L19 19M5 19L19 5"
    "back","previous"->"M15 4L7 12L15 20"
    "next"->"M9 4L17 12L9 20"
    "save preview","downloads","download","import","prepare saved posts","download media on save"->"M12 3V15M7 10L12 15L17 10M4 16V21H20V16"
    "export"->"M12 16V3M7 8L12 3L17 8M4 16V21H20V16"
    "save","save post","saved","remove bookmark"->"M5 3H19V21L12 16L5 21Z"
    "share"->"M7 12a2.5 2.5 0 1 1 -5 0a2.5 2.5 0 1 1 5 0M21 5a2.5 2.5 0 1 1 -5 0a2.5 2.5 0 1 1 5 0M21 19a2.5 2.5 0 1 1 -5 0a2.5 2.5 0 1 1 5 0M7 11L16 6M7 13L16 18"
    "full screen","open in full screen"->"M3 9V3H9M15 3H21V9M3 15V21H9M15 21H21V15"
    "hd"->"M3 6V18M10 6V18M3 12H10M14 6H16Q22 6 22 12Q22 18 16 18H14Z"
    "zoom"->"M17 10a7 7 0 1 1 -14 0a7 7 0 1 1 14 0M15 15L21 21M7 10H13M10 7V13"
    "small","standard","large","extra large"->"M4 20L11 4H13L20 20M7 14H17"
    "alerts & background","notification settings  ↗"->"M5 16V10A7 7 0 1 1 19 10V16L21 18H3ZM10 21H14"
    "schedule","queued"->"M21 12a9 9 0 1 1 -18 0a9 9 0 1 1 18 0M12 6V12L16 14"
    "diagnostics"->"M2 12H7L10 4L14 20L17 12H22"
    "notification history"->"M4 10A9 9 0 1 1 4 16M4 5V10H9M12 7V12L16 14"
    "issues"->"M12 3L22 20H2ZM12 9V13M12 16V17"
    "muted feed previews","play videos on open","include direct videos"->"M6 3V21L21 12Z"
    "stop","reduced","reduce motion"->"M5 5H19V19H5Z"
    "add","+ add","new collection"->"M3 12H21M12 3V21"
    "offline & storage  ›","limit"->"M3 14L6 5H18L21 14V19H3ZM3 14H21M16 17H17"
    "offline copies on wi-fi only","public downloads on wi-fi only"->"M2 8Q12 -1 22 8M5 12Q12 6 19 12M9 16Q12 13 15 16M12 20V19"
    "animate background","ribbons"->"M2 9Q7 3 12 9T22 9M2 16Q7 10 12 16T22 16"
    "slide"->"M3 12H21M15 6L21 12L15 18"
    "turnstile"->"M5 5L16 2V22L5 19ZM19 5H21V19H19M12 12H13"
    "palette"->"M12 21A9 9 0 1 1 21 12Q21 15 17 15H14Q12 15 14 19Q15 21 12 21M7 11V10M11 7H12M16 9V10"
    "mark unread","unread only"->"M3 6H21V19H3ZM3 6L12 13L21 6"
    "view","read post"->"M2 12Q12 -3 22 12Q12 27 2 12ZM15 12a3 3 0 1 1 -6 0a3 3 0 1 1 6 0"
    else->"M10 5H4V20H19V14M13 3H21V11M21 3L10 14"
}

private class Symbol(name:String,ink:Int,size:Int):Drawable(){
    private val path=PathParser.createPathFromPathData(glyph(name))!!
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{
        style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND;strokeWidth=1.8f;color=ink
    }
    init{setBounds(0,0,size,size)}
    override fun draw(c:Canvas){
        c.save();c.translate(bounds.left.toFloat(),bounds.top.toFloat())
        c.scale(bounds.width()/24f,bounds.height()/24f);c.drawPath(path,pen);c.restore()
    }
    override fun setAlpha(alpha:Int){pen.alpha=alpha}
    override fun setColorFilter(filter:ColorFilter?){pen.colorFilter=filter}
    @Deprecated("legacy") override fun getOpacity()=PixelFormat.TRANSLUCENT
}

internal fun TextView.symbol(name:String=text.toString(),ink:Int=currentTextColor,size:Int=19,above:Boolean=false){
    val d=resources.displayMetrics.density
    val icon=Symbol(name,ink,(d*size).toInt())
    compoundDrawablePadding=(d*if(above)3 else 7).toInt()
    setCompoundDrawablesRelative(if(above)null else icon,if(above)icon else null,null,null)
}
internal fun TextView.command(role:String=text.toString(),compact:Boolean=false){
    val look=Metro.load(context)
    val d=resources.displayMetrics.density
    val accent=look.accent
    acrylic(look,inset=true)
    chrome()
    foreground=null;tooltipText=null;includeFontPadding=true
    minHeight=(48*d).toInt();minWidth=minHeight
    gravity=Gravity.CENTER;isFocusable=true
    if(!compact){maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END}
    val inset=if(compact)0 else (10*d).toInt()
    setPadding(inset,0,inset,0)
    symbol(role,accent,if(compact)22 else 18,compact)
    if(compact){
        contentDescription=context.uiTitle(role);tooltipText=contentDescription
        textSize=0f;includeFontPadding=false;compoundDrawablePadding=0
        setCompoundDrawables(null,null,null,null)
        val side=(22*d).toInt()
        foreground=LayerDrawable(arrayOf(Symbol(role,if(isSelected)currentTextColor else accent,side))).apply{
            setLayerGravity(0,Gravity.CENTER);setLayerSize(0,side,side)
        }
    }else{textSize=14f}
}

internal class ActionDialog(c:Context):AlertDialog.Builder(c){
    override fun setTitle(title:CharSequence?):AlertDialog.Builder=super.setTitle(title?.let{context.uiTitle(it.toString())})
    override fun setItems(items:Array<out CharSequence>,listener:android.content.DialogInterface.OnClickListener?):AlertDialog.Builder{
        val ink=Metro.load(context).accent
        val groups=Subscriptions.groups(context)
        val rows=object:ArrayAdapter<CharSequence>(context,android.R.layout.simple_list_item_1,items.toList()){
            override fun getView(position:Int,recycled:View?,parent:ViewGroup):View{
                val item=super.getView(position,recycled,parent) as TextView
                val label=items[position].toString()
                val role=when{
                    label in listOf("theme","background","accent","Dusk","Fjord")->"palette"
                    label=="live tiles"->"rotate gallery covers"
                    label=="reading size"->"large"
                    label=="accessibility"->"high contrast"
                    label=="motion"->"turnstile"
                    label=="feed layout" || label=="masonry"->"masonry"
                    label=="media"->"media"
                    label=="photo downloads"->"downloads"
                    label=="library"->"limit"
                    label=="sources & alerts"->"alerts & background"
                    label.startsWith("★")->"favorite"
                    label.startsWith("pin ·")->"pin"
                    label=="Manage feeds  ›"->"feeds"
                    label=="new group"->"add"
                    label=="account profile" || label=="select posts"->label
                    label.startsWith("◇")->"filters"
                    label in listOf("read post","save post","remove bookmark","share","mark read","mark unread",
                    "new collection","edit active filter","clear collection","mute words & authors") || label.startsWith("switch to ")->label
                    else->"folders"
                }
                item.barFace(Metro.load(context))
                item.text=label.removePrefix("◇   ");item.chrome()
                val style=groups.optJSONObject(label.removePrefix("folder · "))
                item.symbol(style?.optString("icon")?:role,style?.optInt("color",ink)?:ink)
                item.compoundDrawablePadding=(16*item.resources.displayMetrics.density).toInt()
                return item
            }
        }
        return setAdapter(rows,listener)
    }
    override fun create():AlertDialog=super.create().also{dialog->
        dialog.setOnShowListener{
            val look=Metro.load(context)
            val accent=look.accent
            val dp=context.resources.displayMetrics.density
            val contrast=context.prefs().getBoolean("contrast",false)
            val blur=android.os.Build.VERSION.SDK_INT>=31 && !contrast &&
                context.getSystemService(android.view.WindowManager::class.java).isCrossWindowBlurEnabled
            if(blur)dialog.window?.setBackgroundBlurRadius((dp*22).toInt())
            val base=GradientDrawable().apply{
                cornerRadius=if(look.fluent)dp*8 else 0f
                setColor(if(blur)0x54000000 else 0xff090c14.toInt())
            }
            dialog.window?.setBackgroundDrawable(InsetDrawable(LayerDrawable(arrayOf(base,
                Acrylic(null,if(look.fluent)dp*8 else 0f,accent,false,true,false,contrast))),(dp*10).toInt()))
            dialog.window?.decorView?.styleControls(look)
            dialog.listView?.apply{
                fun decorate(v:View){if(v is CheckedTextView){v.barFace(look);v.chrome()}}
                for(i in 0 until childCount)decorate(getChildAt(i))
                setOnHierarchyChangeListener(object:ViewGroup.OnHierarchyChangeListener{
                    override fun onChildViewAdded(parent:View,child:View){decorate(child)}
                    override fun onChildViewRemoved(parent:View,child:View){}
                })
            }
            for(which in listOf(-1,-2,-3)){
                val button=dialog.getButton(which)?:continue
                if(button.visibility==View.VISIBLE){
                    val primary=look.fluent && which==android.content.DialogInterface.BUTTON_POSITIVE
                    button.acrylic(look,primary,inset=true)
                    button.isAllCaps=false;button.chrome();button.setTextColor(if(primary)Color.BLACK else accent)
                    button.symbol(size=16);button.textSize=14f
                    button.setPadding((10*dp).toInt(),0,(10*dp).toInt(),0)
                }
            }
        }
    }
}

// Keep stable command IDs and the original spelling of feed and post content.
internal fun Context.uiTitle(value:String):String{
    if(!prefs().getBoolean("fluent",false) || value.trimStart().startsWith("https://"))return value
    val i=value.indexOfFirst{it.isLetterOrDigit() || it=='@'}
    return if(i<0 || !value[i].isLowerCase())value else value.replaceRange(i,i+1,value[i].uppercase())
}
private object SentenceCase:android.text.method.TransformationMethod{
    override fun getTransformation(source:CharSequence?,view:View):CharSequence =
        view.context.uiTitle(source?.toString().orEmpty())
    override fun onFocusChanged(view:View?,sourceText:CharSequence?,focused:Boolean,direction:Int,previouslyFocusedRect:Rect?){}
}
internal fun TextView.chrome(){
    if(context.prefs().getBoolean("fluent",false))transformationMethod=SentenceCase
}
