package org.lichtkreis.rss

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.*
import android.widget.*
import org.json.JSONObject

internal const val ARCHIVE_GROUP="Licht Kreis Intelligence Archive"
internal enum class PostType(val key:String,val title:String) {
    ALL("all","All posts"), MEDIA("media","Any media"), IMAGES("images","Images only"),
    VIDEOS("movies","Videos only"), BOTH("mixed","Images + videos"), TEXT("text","Text only")
}

// Source IDs are independent of the author. The archive can quote or repost
// another account without moving that item out of its original publication.
internal data class Publication(val key:String,val name:String,val avatar:String="",val count:Int=0)
internal object Publications{
    private val archiveId by lazy{Offline.key(ARCHIVE)}
    private fun entry(raw:String,name:String,photo:String)=Publication("$archiveId|$raw",name,"https://pbs.twimg.com/profile_images/$photo")
    // Bootstrap labels and icons before the first snapshot. Never limit membership to this list.
    val archive by lazy{listOf(
        entry("Ananta","Ananta","1969952047505317888/5LMBg_8L_400x400.jpg"),
        entry("Miresi","Miresi","1958694738779164672/ABvuozTV_400x400.jpg"),
        entry("NTE","Neverness to Everness","1813026692761546754/KZqruaq9_400x400.jpg"),
        entry("ReCadence","Rewinding Cadence","1932440668972224512/BYg1hD3U_400x400.jpg")
    )}
    fun directory(data:JSONObject):List<Publication>?{
        val channels=data.optJSONArray("directory")?:return null
        val known=archive.associateBy{it.key}
        return channels.objects().map{row->
            val raw=row.getString("id")
            val key="$archiveId|$raw"
            val alias=known[key]
            Publication(key,row.optString("name").ifBlank{alias?.name?:raw},
                row.optString("avatar").ifBlank{alias?.avatar.orEmpty()},row.optInt("count"))
        }.sortedWith(compareBy({it.name.lowercase()},{it.key}))
    }
    fun id(p:JSONObject):String{
        val origin=p.optString("origin")
        return if(origin==archiveId)origin+"|"+p.optString("channel") else origin
    }
    fun page(c:Context,mode:String,selected:String,query:String,path:String?,single:String?,type:PostType):Page{
        val data=Store.timeline(c,mode,"",query,path,single,content=type.key)
        val posts=data.getJSONArray("rows").objects()
        val directory=directory(data)
        if(mode!="channels")return Page(posts,directory=directory)
        val groups=posts.groupBy(::id)
        val subscriptions=Subscriptions.all(c).filter{it.inside(path) && (single==null || single==it.url)}
        val entries=linkedMapOf<String,Publication>()
        for(sub in subscriptions){
            if(sub.url==ARCHIVE){
                (directory?:archive).forEach{entries[it.key]=it.copy(count=0)}
            }else{
                val id=Offline.key(sub.url)
                val post=groups[id]?.firstOrNull()
                val name=sub.title.ifBlank{post?.optString("channel").orEmpty().ifBlank{sub.label}}
                entries[id]=Publication(id,name,post?.optString("avatar").orEmpty())
            }
        }
        for((id,items) in groups){
            val p=items.first()
            val item=entries[id]?:Publication(id,p.optString("channel").ifBlank{p.accountName()},p.optString("avatar"))
            entries[id]=item.copy(count=items.size)
        }
        val active=selected.takeIf{it in entries}.orEmpty()
        val title=when{
            subscriptions.size==1 && subscriptions[0].url==ARCHIVE->subscriptions[0].folder.ifBlank{ARCHIVE_GROUP}
            !path.isNullOrBlank()->path
            else->"Publications"
        }
        return Page(if(active.isEmpty())posts else groups[active].orEmpty(),
            listOf(Publication("","All",count=posts.size))+entries.values,active,title,directory)
    }
}
internal data class Page(val items:List<JSONObject>,val choices:List<Publication> = emptyList(),val active:String="",val title:String="",val directory:List<Publication>?=null)

internal class ChannelShelf(c:Context,private val choose:(String)->Unit):LinearLayout(c){
    private fun dp(n:Int)=(n*resources.displayMetrics.density+.5f).toInt()
    private val labelHeight=dp(maxOf(26,(20*resources.configuration.fontScale).toInt()))
    private val chipHeight=dp(maxOf(52,(28*resources.configuration.fontScale).toInt()))
    val extent=labelHeight+chipHeight+dp(8)
    private val title=TextView(c).apply{
        setTextColor(0xffced6df.toInt());textSize=13f;letterSpacing=if(Metro.load(c).fluent)0f else .04f
        gravity=Gravity.CENTER_VERTICAL;isSingleLine=true;ellipsize=TextUtils.TruncateAt.END
    }
    private val row=LinearLayout(c)
    private val scroll=HorizontalScrollView(c).apply{isHorizontalScrollBarEnabled=false;addView(row,-2,-1)}
    init{
        orientation=VERTICAL
        setPadding(dp(3),0,dp(3),dp(6))
        addView(title,-1,labelHeight);addView(scroll,-1,chipHeight)
    }
    fun bind(page:Page){
        val look=Metro.load(context)
        title.text=page.title
        for(i in 0 until row.childCount){
            val chip=row.getChildAt(i) as LinearLayout
            (chip.getChildAt(0) as? Portrait)?.clear()
        }
        row.removeAllViews()
        val wide=context.availableDp>=600
        page.choices.forEachIndexed{i,section->
            val selected=page.active==section.key
            val fg=if(selected)Color.BLACK else Color.WHITE
            val chip=LinearLayout(context).apply{
                gravity=Gravity.CENTER;isSelected=selected
                val inset=dp(if(wide)5 else 9)
                setPadding(inset,0,inset,0)
                acrylic(look,selected,13)
                isFocusable=true;contentDescription="${section.name}, ${section.count} "+if(section.count==1)"post" else "posts"
                setOnClickListener{if(!selected)choose(section.key)}
            }
            if(i!=0){
                val avatar=Portrait(context)
                avatar.bind(JSONObject().put("author",section.name).put("avatar",section.avatar))
                avatar.importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                chip.addView(avatar,LayoutParams(dp(23),dp(23)).apply{marginEnd=dp(5)})
            }
            chip.addView(TextView(context).apply{
                text=section.name;isSingleLine=true;maxWidth=dp(205);ellipsize=TextUtils.TruncateAt.END
                textSize=if(wide && context.availableDp<780)12f else if(wide)13f else 14f;setTextColor(fg)
                if(i==0)symbol("all posts",fg,16)
            })
            chip.addView(TextView(context).apply{
                text=section.count.toString();textSize=11f;setTextColor(if(selected)fg else look.accent)
                gravity=Gravity.CENTER;minWidth=dp(21)
                setPadding(dp(4),dp(2),dp(4),dp(2))
                background=GradientDrawable().apply{
                    cornerRadius=if(look.fluent)dp(9).toFloat() else 0f
                    setColor(if(selected)0x1f000000 else 0x17ffffff)
                }
            },LayoutParams(-2,-2).apply{marginStart=dp(5)})
            row.addView(chip,LayoutParams(-2,-1).apply{if(i>0)marginStart=dp(5)})
            if(selected)scroll.post{
                if(chip.parent===row){
                    if(i==0)scroll.scrollTo(0,0)
                    else if(chip.left<scroll.scrollX || chip.right>scroll.scrollX+scroll.width)
                        scroll.scrollTo(chip.left-(scroll.width-chip.width)/2,0)
                }
            }
        }
    }
}
