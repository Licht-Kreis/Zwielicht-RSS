package org.lichtkreis.rss

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.recyclerview.widget.*
import com.bumptech.glide.Glide
import org.json.JSONObject
import kotlin.math.roundToInt

internal val Context.availableDp:Int get()=(this as? Reader)?.windowDp?.takeIf{it>0}?:resources.configuration.screenWidthDp
internal fun Context.screenKey(name:String)=name+if(availableDp>=600)".wide" else ".compact"

internal enum class Layout(val title:String) {
    MASONRY("masonry"), SQUARE("square grid"), LIST("list");

    fun columns(width:Int)=when{
        this==LIST->if(width>=840)2 else 1
        width<310->1
        else->(width/190).coerceIn(2,6)
    }
    fun readableSpans(width:Int,look:Metro,fontScale:Float):Int{
        val requested=spans(width,look)
        if(fontScale<=1.2f || this==LIST)return requested
        val minWidth=(if(this==SQUARE)172 else 158)*fontScale.coerceAtMost(2f)
        return minOf(requested,(width/minWidth).toInt().coerceAtLeast(1))
    }
    fun spans(width:Int,look:Metro):Int{
        if(this!=MASONRY)return columns(width)
        val cap=(width/150).coerceIn(1,6)
        if(look.columns>0)return look.columns.coerceAtMost(cap)
        val preferred=when(look.density){0->155;2->245;else->190}
        return if(width<310)1 else (width/preferred).coerceIn(if(look.density==2)1 else 2,6)
    }
    fun manager(context:Context, widthDp:Int):RecyclerView.LayoutManager {
        val columns=readableSpans(widthDp,Metro.load(context),context.resources.configuration.fontScale)
        return when(this){
            MASONRY -> StaggeredGridLayoutManager(columns,RecyclerView.VERTICAL)
            SQUARE -> GridLayoutManager(context,columns)
            LIST -> if(columns==1)LinearLayoutManager(context) else GridLayoutManager(context,columns)
        }
    }
    fun save(context:Context) = context.prefs().edit().putString(context.screenKey("layout"),name).apply()
    companion object {
        fun read(context:Context)=entries.find { it.name==context.prefs().getString(context.screenKey("layout"),context.prefs().getString("layout",null)) }?:MASONRY
    }
}

internal object PreviewRatios{
    private val ratios=android.util.LruCache<String,Float>(768)
    fun initial(key:String,fallback:Float)=ratios.get(key)?:fallback.coerceIn(.4f,3.5f)
    fun remember(key:String,w:Int,h:Int):Float{
        val ratio=(w.toFloat()/h).coerceIn(.4f,3.5f)
        ratios.put(key,ratio)
        return ratio
    }
}

internal class ProportionalFrame(context:Context):FrameLayout(context){
    var aspect=1f
        set(value){ if(field!=value){field=value;requestLayout()} }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        if(MeasureSpec.getMode(heightMeasureSpec)==MeasureSpec.EXACTLY){
            super.onMeasure(widthMeasureSpec,heightMeasureSpec);return
        }
        val w=MeasureSpec.getSize(widthMeasureSpec)
        super.onMeasure(widthMeasureSpec,MeasureSpec.makeMeasureSpec((w/aspect).roundToInt(),MeasureSpec.EXACTLY))
    }
}

private const val MATCH=ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP=ViewGroup.LayoutParams.WRAP_CONTENT
private fun View.px(n:Int)=(n*resources.displayMetrics.density).roundToInt()
private fun View.caption(size:Int,color:Int=Color.WHITE)=TextView(context).apply{
    textSize=size.toFloat()
    setTextColor(color)
    ellipsize=TextUtils.TruncateAt.END
    maxLines=1
}

// Keep gallery pages out of the recycled feed. Both themes can stage one more cover.
internal class Tile(context:Context,private val square:Boolean):FrameLayout(context){
    private val body=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL}
    private val photo=ProportionalFrame(context)
    val thumbnail:View get()=photo
    var previewMedia:JSONObject?=null;private set
    private var coverKey=""
    var live:LiveCover?=null;private set
    fun running(on:Boolean){live?.running(on)}
    override fun onDetachedFromWindow(){running(false);super.onDetachedFromWindow()}
    private val image=object:ImageView(context){
        init{scaleType=ScaleType.FIT_CENTER}
        override fun setImageDrawable(drawable:Drawable?){
            super.setImageDrawable(drawable)
            if(!square && drawable!=null && drawable.intrinsicHeight>0 && drawable.intrinsicWidth>0 && coverKey.isNotEmpty()){
                photo.aspect=PreviewRatios.remember(coverKey,drawable.intrinsicWidth,drawable.intrinsicHeight)
            }
        }
    }
    private val badge=caption(12).apply{
        acrylic(Metro.load(context),radius=7,panel=true)
        setPadding(px(6),px(3),px(6),px(3))
    }
    private val info=LinearLayout(context).apply{
        orientation=LinearLayout.VERTICAL
        setPadding(px(10),px(9),px(10),px(10))
    }
    private val portrait=Portrait(context)
    private val source=caption(14).apply{typeface=android.graphics.Typeface.create("sans-serif-medium",0)}
    private val handle=caption(12,0xffd0dce8.toInt())
    private val date=caption(11,0xffc1d0df.toInt()).apply{maxLines=2;setPadding(0,px(5),0,px(3))}
    private val summary=caption(12,0xffb4bcc1.toInt())
    private val headline=caption(16).apply{
        typeface=android.graphics.Typeface.DEFAULT_BOLD
        ellipsize=android.text.TextUtils.TruncateAt.END
        setPadding(0,px(4),0,0)
    }
    private val text=caption(15)
    init{
        setPadding(px(4),px(4),px(4),px(4))
        val surface=if(square) ProportionalFrame(context) else FrameLayout(context)
        surface.glass()
        addView(surface,MATCH,WRAP)
        photo.addView(image,MATCH,MATCH)
        photo.addView(badge,LayoutParams(WRAP,WRAP,Gravity.TOP or Gravity.END).apply{
            topMargin=px(6);marginEnd=px(6)
        })
        if(square){
            body.addView(photo,LinearLayout.LayoutParams(MATCH,0,1f))
            body.addView(info,MATCH,WRAP)
            surface.addView(body,MATCH,MATCH)
            info.setPadding(px(6),px(4),px(6),px(4))
            date.textSize=10f
        }else{
            body.addView(photo,MATCH,WRAP)
            body.addView(info,MATCH,WRAP)
            surface.addView(body,MATCH,WRAP)
        }
        val identity=LinearLayout(context).apply{gravity=Gravity.CENTER_VERTICAL}
        identity.addView(portrait,px(26),px(26))
        source.maxLines=if(square)2 else 3;source.ellipsize=android.text.TextUtils.TruncateAt.END
        val names=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;addView(source);addView(handle)}
        identity.addView(names,LinearLayout.LayoutParams(0,WRAP,1f).apply{marginStart=px(6)})
        info.addView(identity,MATCH,WRAP);info.addView(date,MATCH,WRAP)
        text.setPadding(0,px(3),0,0)
        info.addView(headline,MATCH,WRAP)
        info.addView(text,MATCH,WRAP)
        summary.setPadding(0,px(7),0,0)
        info.addView(summary,MATCH,WRAP)
    }
    fun recycle(){live?.reset();live=null;image.resetLoading();image.setTag(R.id.cover_request,null);Glide.with(context.applicationContext).clear(image);portrait.clear()}
    fun onAccount(open:()->Unit){portrait.setOnClickListener{open()}}
    fun onOptions(open:()->Unit){
        for(v in listOf(this,info,photo))v.setOnLongClickListener{open();true}
    }
    fun bind(p:JSONObject,onRead:()->Unit,onOpen:(Int)->Unit){
        live?.reset();live=null
        image.resetLoading()
        val card=p.getJSONObject("card")
        val files=p.getJSONArray("media")
        val n=files.length()
        val poster=card.optString("cover")
        photo.tag=p.readerKey()
        val index=card.optInt("index")
        previewMedia=files.optJSONObject(index)

        val hasMedia=n>0
        val look=Metro.load(context)
        if(!square){
            val gap=px(2+look.density*2)
            setPadding(gap,gap,gap,gap)
            val pad=px(7+look.density*3)
            info.setPadding(pad,pad,pad,pad)
        }
        source.textSize=if(square)13f else 14f
        source.typeface=android.graphics.Typeface.create(if(look.fluent)"sans-serif-medium" else "sans-serif",0)
        date.textSize=if(square)10f else 12f
        text.textSize=(look.size.sp-1).toFloat()
        text.setLineSpacing(px(1).toFloat(),1.04f)
        portrait.bind(p)
        portrait.contentDescription="Open profile for ${p.accountName()}"
        androidx.core.view.ViewCompat.setAccessibilityHeading(source,true)
        androidx.core.view.ViewCompat.setStateDescription(info,
            (if(p.optBoolean("read"))"Read" else "Unread")+if(p.optBoolean("saved"))", saved" else "")
        androidx.core.view.ViewCompat.setScreenReaderFocusable(info,true)
        source.text=p.accountName()
        handle.text=p.accountHandle()
        handle.visibility=if(handle.text.isBlank())GONE else VISIBLE
        date.text=p.published()
        date.contentDescription=p.published(true)
        source.contentDescription=markers(p)+source.text
        source.setTextColor(if(p.optBoolean("read"))0xffc4cdd6.toInt() else look.accent)
        headline.text=p.optString("title")
        headline.textSize=look.size.sp.toFloat()
        headline.maxLines=if(square)2 else 3
        headline.visibility=if(headline.text.isBlank() || (square && hasMedia))GONE else VISIBLE
        text.text=card.optString("caption")
        text.maxLines=when{
            square && hasMedia -> 1
            square -> 4
            hasMedia -> 4
            else -> 10
        }
        text.visibility=if(text.text.isEmpty() || (square && hasMedia))GONE else VISIBLE
        summary.text=(if(p.optBoolean("saved"))"★  " else "")+card.optString("summary")
        summary.visibility=if(square || summary.text.isEmpty())GONE else VISIBLE
        photo.visibility=if(hasMedia)VISIBLE else GONE
        coverKey=poster.ifBlank{previewMedia?.optString("url").orEmpty()}
        photo.aspect=if(square)1f else PreviewRatios.initial(coverKey,card.optDouble("aspect",1.0).toFloat())
        val loader=Glide.with(context)
        if(poster.isNotEmpty()){
            val width=context.availableDp
            val target=px((width/((if(square)Layout.SQUARE else Layout.MASONRY).readableSpans(width,look,resources.configuration.fontScale))).coerceAtLeast(120)).coerceIn(180,1080)
            loader.load(Offline.model(context,poster)).override(target,if(square)target else (target*2.5f).toInt())
                .fitCenter().dontAnimate().coverInto(image,previewMedia)
        }else {
            loader.clear(image);image.setImageDrawable(null);image.setTag(R.id.cover_request,null)
            previewMedia?.let{VideoCovers.inspect(image,it,null)}
        }
        val cycle=look.cycle && n>1 && LiveCover.next(files,index,index)!=null
        fun marker(i:Int){
            val media=files.optJSONObject(i)
            val type=media?.optString("type")
            badge.text=listOfNotNull(
                when(type){"video-thumbnail"->context.uiTitle("preview");"video"->"▶";else->null},
                if(cycle)"${i+1} / $n" else if(n>1)"▧ $n" else null
            ).joinToString("  ")
            badge.visibility=if(badge.text.isEmpty())GONE else VISIBLE
            val kind=if(type=="video")"video" else if(type=="video-thumbnail")"video preview" else "image"
            photo.contentDescription="Open $kind ${i+1} of $n from ${p.accountName()}"
            badge.importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        marker(index)
        if(cycle){
            // Only stills rotate here. Live playback stays off during the cycle.
            previewMedia=null
            live=LiveCover(photo,files,look,index,::marker)
        }
        photo.setOnClickListener{onOpen(live?.selected()?:index)}
        info.setOnClickListener{onRead()}
        setOnClickListener{onRead()}
    }
}

internal class Filmstrip(context:Context,files:List<JSONObject>,select:(Int)->Unit):HorizontalScrollView(context){
    private val look=Metro.load(context)
    private val track=LinearLayout(context).apply{gravity=Gravity.CENTER}
    private var active=-1
    init{
        isFillViewport=true
        isHorizontalScrollBarEnabled=false
        addView(track,WRAP,MATCH)
        files.forEachIndexed { i,m->
            val frame=FrameLayout(context).apply{
                setPadding(px(2),px(2),px(2),px(2))
                contentDescription="Attachment ${i+1} of ${files.size}"
                setOnClickListener{select(i)}
            }
            val thumb=ImageView(context).apply{
                scaleType=ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(0xff24282b.toInt())
            }
            frame.addView(thumb,MATCH,MATCH)
            if(m.cover().isNotEmpty())Glide.with(context).load(Offline.model(context,m.cover())).override(px(66),px(54)).dontAnimate().centerCrop().coverInto(thumb,m)
            else VideoCovers.inspect(thumb,m,null)
            if(m.optString("type").startsWith("video")){
                frame.addView(caption(14).apply{
                    gravity=Gravity.CENTER;text="▶";setBackgroundColor(0x55000000)
                },MATCH,MATCH)
            }
            track.addView(frame,LinearLayout.LayoutParams(px(66),px(54)).apply{
                marginStart=px(3);marginEnd=px(3)
            })
        }
    }
    fun highlight(index:Int){
        if(index !in 0 until track.childCount)return
        val previous=active
        val first=previous<0
        active=index
        fun paintItem(i:Int){
            val item=track.getChildAt(i)
            item.isSelected=i==index
            item.alpha=if(item.isSelected)1f else .55f
            item.acrylic(look,item.isSelected,radius=9)
            item.clipToOutline=look.fluent
        }
        if(first)for(i in 0 until track.childCount)paintItem(i)
        else if(previous!=index){paintItem(previous);paintItem(index)}
        post{
            if(index==active){
                val item=track.getChildAt(index)
                val offset=item.left+(item.width-width)/2
                if(first || look.reduced)scrollTo(offset,0) else smoothScrollTo(offset,0)
            }
        }
    }
}

internal fun markers(p:JSONObject):String =
    (if(p.optBoolean("saved"))"★ " else "")+(if(p.optBoolean("read"))"" else "• ")
