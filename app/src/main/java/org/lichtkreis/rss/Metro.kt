package org.lichtkreis.rss

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.view.*
import android.widget.*
import java.util.Locale

internal enum class Motion(val title:String){ TURNSTILE("turnstile"), SLIDE("slide"), REDUCED("reduced") }
internal enum class ReadingSize(val title:String,val sp:Int){ SMALL("small",14), STANDARD("standard",16), LARGE("large",19), EXTRA("extra large",23) }

internal data class Metro(
    val accent:Int=palette.first().second,
    val size:ReadingSize=ReadingSize.STANDARD,
    val motion:Motion=Motion.TURNSTILE,
    val immersive:Boolean=false,
    val autoplay:Boolean=true,
    val fluent:Boolean=false,
    val waves:Boolean=false,
    val backdrop:Int=0, val speed:Int=100, val strength:Int=85, val opacity:Int=72,
    val columns:Int=0, val density:Int=1, val preview:Boolean=false, val quality:Int=0,
    val metroArt:Int=0,val cityMotion:Boolean=true,val citySpeed:Int=100,
    val liveTiles:Boolean=true,val tileDirection:TileDirection=TileDirection.RANDOM,val seconds:Int=8,
    val tileEffect:TileEffect=TileEffect.SLIDE
){
    fun save(context:Context){
        context.prefs().edit().putInt("color",accent).putString("typeSize",size.name)
            .putString("motion",motion.name).putBoolean("immersive",immersive)
            .putBoolean("autoplay",autoplay).putBoolean("fluent",fluent).putBoolean("waves",waves)
            .putInt("backdrop",backdrop).putInt("speed",speed).putInt("strength",strength).putInt("opacity",opacity)
            .putInt(context.screenKey("columns"),columns).putInt(context.screenKey("density"),density).putBoolean("preview",preview).putInt("quality",quality)
            .putInt("metroArt",metroArt).putBoolean("cityMotion",cityMotion).putInt("citySpeed",citySpeed)
            .putBoolean("liveTiles",liveTiles).remove("sideways")
            .putString("tileDirection",tileDirection.name).putString("tileEffect",tileEffect.name).putInt("tileSeconds",seconds).apply()
    }
    val animated get()=if(fluent)waves && backdrop<2 && opacity>0 && strength>0 else cityMotion && metroArt in 1..2
    val cycle get()=liveTiles && !reduced
    val reduced get()=motion==Motion.REDUCED || !android.animation.ValueAnimator.areAnimatorsEnabled()
    val tint get()=Color.rgb(Color.red(accent)/6+9,Color.green(accent)/6+9,Color.blue(accent)/6+9)
    companion object {
        val dusk=listOf("orchid" to 0xffd6afff.toInt(),"peony" to 0xffff98bc.toInt(),"apricot" to 0xffffaf85.toInt(),"honey" to 0xffffdf8d.toInt())
        val fjord=listOf("lagoon" to 0xff66dfbb.toInt(),"glacier" to 0xffabe9ff.toInt(),"iris" to 0xffa7baff.toInt(),"lichen" to 0xffcbeb95.toInt())
        val palette=listOf("ice" to 0xFF31D6E5.toInt(),"cobalt" to 0xFF75ABFF.toInt(),
            "violet" to 0xFFC09BFF.toInt(),"rose" to 0xFFFF81AE.toInt(),
            "coral" to 0xFFFF886E.toInt(),"gold" to 0xFFFFCC54.toInt(),
            "mint" to 0xFF56E5AE.toInt(),"white" to Color.WHITE)
        fun parseHex(raw:String):Int?{
            val hex=raw.trim().removePrefix("#")
            if(!Regex("[0-9a-fA-F]{6}").matches(hex))return null
            val color=Color.parseColor("#$hex")
            // Keep accent text legible over the dark cards.
            return color.takeIf{(Color.luminance(color)+.05)/(Color.luminance(0xff17191c.toInt())+.05)>=4.5}
        }
        fun load(context:Context):Metro{
            val p=context.prefs()
            return Metro(p.getInt("color",palette.first().second),
                ReadingSize.entries.find{it.name==p.getString("typeSize","")}?:ReadingSize.STANDARD,
                Motion.entries.find{it.name==p.getString("motion","")}?:Motion.TURNSTILE,
                p.getBoolean("immersive",false),p.getBoolean("autoplay",true),p.getBoolean("fluent",false),p.getBoolean("waves",false),
                p.getInt("backdrop",0).coerceIn(0,3),p.getInt("speed",100).coerceIn(25,300),
                p.getInt("strength",85).coerceIn(0,150),p.getInt("opacity",72).coerceIn(0,100),
                p.getInt(context.screenKey("columns"),p.getInt("columns",0)).coerceIn(0,6),p.getInt(context.screenKey("density"),p.getInt("density",1)).coerceIn(0,2),
                p.getBoolean("preview",false),p.getInt("quality",0).coerceIn(0,3),
                p.getInt("metroArt",0).coerceIn(0,4),p.getBoolean("cityMotion",true),p.getInt("citySpeed",100).coerceIn(25,250),
                p.getBoolean("liveTiles",true),
                TileDirection.entries.find{it.name==p.getString("tileDirection",null)}
                    ?:if(p.getBoolean("sideways",false))TileDirection.LEFT else TileDirection.RANDOM,
                p.getInt("tileSeconds",8).coerceIn(4,30),
                TileEffect.entries.find{it.name==p.getString("tileEffect",null)}?:TileEffect.SLIDE)
        }
    }
}

internal fun TextView.metroType(){
    val heading=textSize>=android.util.TypedValue.applyDimension(
        android.util.TypedValue.COMPLEX_UNIT_SP,29f,resources.displayMetrics)
    val fluent=heading && context.prefs().getBoolean("fluent",false)
    typeface=Typeface.create(if(fluent)"sans-serif-medium" else if(heading)"sans-serif-light" else "sans-serif",Typeface.NORMAL)
    if(heading){letterSpacing=if(fluent)-.012f else -.035f;includeFontPadding=false}
}

internal class SettingsPanel(
    context:Context,private val finish:()->Unit,private val feeds:()->Unit,
    private val notifications:()->Unit,private val changed:(Metro)->Unit
):LinearLayout(context){
    var storage:()->Unit={}
    var activitySummary:()->Unit={}
    var filterChanged:()->Unit={}
    private var look=Metro.load(context)
    private val accentViews=mutableListOf<TextView>()
    private val refreshers=mutableListOf<()->Unit>()
    private fun dp(n:Int)=(resources.displayMetrics.density*n+.5f).toInt()
    private fun row(vertical:Boolean=false)=LinearLayout(context).apply{
        orientation=if(vertical)VERTICAL else HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun text(s:String,size:Int,color:Int=Color.WHITE)=TextView(context).apply{
        text=s;textSize=size.toFloat();setTextColor(color);metroType();chrome()
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun button(s:String,click:()->Unit)=text(s,17).apply{
        accentViews.add(this);setOnClickListener{click()}
        val role=s.ifBlank{"palette"}
        command(role)
        if(s!="done"){gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),0,dp(14),0)}
        refreshers.add{symbol(role,look.accent)}
    }
    private val groups=row(true)
    private var body=groups
    val scroll=ScrollView(context)
    private val headings=mutableListOf<Pair<String,TextView>>()
    private fun jump(){
        ActionDialog(context).setTitle("sections")
            .setItems(headings.map{it.first}.toTypedArray()){_,index->
                val heading=headings[index].second
                if(look.reduced)scroll.scrollTo(0,heading.top) else scroll.smoothScrollTo(0,heading.top)
                heading.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED)
            }.show()
    }
    private fun section(s:String){
        if(!look.fluent && groups.childCount>1)groups.addView(View(context).apply{setBackgroundColor(0xff292c31.toInt())},LayoutParams(-1,dp(1)).apply{topMargin=dp(20)})
        groups.addView(text(s,if(look.fluent)18 else 24).apply{
            androidx.core.view.ViewCompat.setAccessibilityHeading(this,true)
            if(look.fluent)typeface=Typeface.create("sans-serif-medium",0)
            else {setTextColor(look.accent);accentViews.add(this)}
            setPadding(dp(2),dp(if(look.fluent)18 else 12),0,dp(9))
        },-1,-2)
        headings.add(s to (groups.getChildAt(groups.childCount-1) as TextView))
        body=row(true)
        if(look.fluent || look.metroArt!=0){
            body.glass(18)
            val pad=dp(11)
            body.setPadding(pad,pad,pad,pad)
        }
        groups.addView(body,-1,-2)
    }
    private fun update(next:Metro){
        look=next
        look.save(context)
        redraw()
        changed(next)
    }
    private fun redraw(){
        groups.setBackgroundColor(if(!look.fluent && look.metroArt!=0)0x45030608.toInt() else Color.TRANSPARENT)
        accentViews.forEach{it.setTextColor(look.accent)}
        refreshers.forEach{it()}
    }
    private fun choices(names:List<String>,selected:()->Int,set:(Int)->Unit){
        val large=resources.configuration.fontScale>=1.3f
        val perRow=when{
            !large->names.size
            resources.configuration.fontScale>=1.8f && context.availableDp<480->1
            names.size>2 && context.availableDp<600->2
            else->names.size
        }
        var group=row()
        names.forEachIndexed{i,name->
            if(i%perRow==0){
                group=row()
                body.addView(group,LayoutParams(-1,-2).apply{if(i>0)topMargin=dp(5)})
            }
            val item=text(name,if(names.size>2)13 else 15).apply{
                gravity=Gravity.CENTER
                minHeight=dp(60)
                maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END
                if(!large && names.size==4 && resources.configuration.screenWidthDp<370)textSize=11f
                setPadding(dp(2),dp(10),dp(2),dp(8))
                setOnClickListener{set(i)}
            }
            group.addView(item,LayoutParams(0,-2,1f).apply{if(i%perRow>0)marginStart=dp(4)})
            refreshers.add{
                item.isSelected=selected()==i
                item.acrylic(look,item.isSelected)
                item.setTextColor(if(item.isSelected)Color.BLACK else Color.WHITE)
                val size=when(name){"small"->15;"large"->22;else->19}
                item.symbol(name,if(item.isSelected)Color.BLACK else look.accent,size,true)
            }
        }
    }
    private fun adjust(label:String,minValue:Int,maxValue:Int,value:Int,unit:String="%",save:(Int)->Unit){
        fun description(n:Int)=(if(unit.isEmpty() && n==0)"Auto" else "$n$unit")
        val sliderTitle=row()
        sliderTitle.addView(text(label,14,0xffd5e1f5.toInt()),LayoutParams(0,-2,1f))
        val title=text(description(value),14,look.accent).apply{typeface=Typeface.DEFAULT_BOLD}
        accentViews.add(title)
        sliderTitle.addView(title)
        sliderTitle.setPadding(dp(5),dp(6),dp(6),0)
        body.addView(sliderTitle,-1,-2)
        body.addView(SeekBar(context).apply{
            min=minValue;max=maxValue;progress=value;contentDescription=context.uiTitle(label)
            androidx.core.view.ViewCompat.setStateDescription(this,description(value))
            refreshers.add{progressTintList=ColorStateList.valueOf(look.accent);thumbTintList=progressTintList}
            var tracking=false
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onStartTrackingTouch(bar:SeekBar){tracking=true}
                override fun onStopTrackingTouch(bar:SeekBar){tracking=false;save(bar.progress)}
                override fun onProgressChanged(bar:SeekBar,n:Int,user:Boolean){
                    title.text=description(n)
                    androidx.core.view.ViewCompat.setStateDescription(bar,description(n))
                    if(user && !tracking)save(n)
                }
            })
        },-1,dp(46))
    }
    private fun toggle(s:String,value:()->Boolean,set:(Boolean)->Unit){
        val item=Switch(context).apply{
            text=context.uiTitle(s);textSize=15f;setTextColor(Color.WHITE);minHeight=dp(54)
            if(look.fluent)barFace(look) else acrylic(look,inset=true)
            setPadding(dp(10),dp(5),dp(10),dp(5))
            switchPadding=dp(14)
            setOnClickListener{set(isChecked)}
        }
        body.addView(item,-1,-2)
        refreshers.add{
            item.symbol(s,look.accent);item.isChecked=value()
            item.styleToggle(look)
        }
    }
    private fun hex()=String.format(Locale.ROOT,"#%06X",look.accent and 0xffffff)
    private fun customColor(){
        val field=EditText(context).apply{
            isSingleLine=true;filters=arrayOf(InputFilter.LengthFilter(7))
            setText(hex());selectAll();hint="#FFCC54"
        }
        val dialog=ActionDialog(context).setTitle("custom accent").setView(field)
            .setNegativeButton("cancel",null).setPositiveButton("apply",null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val color=Metro.parseHex(field.text.toString())
            if(color==null)field.error="Use six hex digits and a lighter color for readable text."
            else{update(look.copy(accent=color));dialog.dismiss()}
        }
    }
    init{
        orientation=VERTICAL
        surface();isClickable=true
        val margin=dp(maxOf(18,(resources.configuration.screenWidthDp-650)/2))
        setPadding(margin,dp(6),margin,0)
        val title=row()
        title.addView(text(if(look.fluent)"Zwielicht RSS" else "ZWIELICHT   /   RSS",13).apply{
            wordmark(look.fluent);if(!look.fluent)accentViews.add(this)
            isSingleLine=true;ellipsize=android.text.TextUtils.TruncateAt.END
        },LayoutParams(0,-2,1f))
        title.addView(text("sections",14).apply{
            accentViews.add(this)
            setOnClickListener{jump()}
            refreshers.add{command("sections",resources.configuration.screenWidthDp<450*resources.configuration.fontScale)}
        })
        title.addView(button("done",finish).apply{gravity=Gravity.CENTER;minWidth=dp(58)})
        addView(title,-1,-2)
        scroll.addView(groups,-1,-2)
        addView(scroll,LayoutParams(-1,0,1f))
        body.addView(text("settings",if(look.fluent)30 else 48).apply{if(look.fluent)typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)},-1,-2)
        section("theme")
        choices(listOf("Metro","Fluent"),{if(look.fluent)1 else 0}){update(look.copy(fluent=it==1))}
        if(look.fluent){
            section("background")
            choices(listOf("Ribbons","Aurora","Dusk","Ink"),{look.backdrop}){update(look.copy(backdrop=it))}
            val first=body.childCount
            toggle("Animate background",{look.waves}){update(look.copy(waves=it))}
            adjust("Speed",25,300,look.speed){update(look.copy(speed=it))}
            adjust("Intensity",0,150,look.strength){update(look.copy(strength=it))}
            adjust("Transparency",0,100,100-look.opacity){update(look.copy(opacity=100-it))}
            val end=body.childCount
            val backgrounds=body
            refreshers.add{for(i in first until end)backgrounds.getChildAt(i).visibility=if(look.backdrop<2)VISIBLE else GONE}
        }else{
            section("background")
            choices(listOf("Black","Prism","Mosaic"),{listOf(0,3,4).indexOf(look.metroArt)}){
                update(look.copy(metroArt=listOf(0,3,4)[it]))
            }
            body.addView(View(context),-1,dp(5))
            choices(listOf("Skyline","Transit"),{if(look.metroArt in 1..2)look.metroArt-1 else -1}){
                update(look.copy(metroArt=it+1))
            }
            val panel=body
            val first=panel.childCount
            toggle("Animate background",{look.cityMotion}){update(look.copy(cityMotion=it))}
            adjust("Speed",25,250,look.citySpeed){update(look.copy(citySpeed=it))}
            refreshers.add{for(i in first until panel.childCount)panel.getChildAt(i).visibility=if(look.metroArt in 1..2)VISIBLE else GONE}
        }
        section("live tiles")
        val tiles=body
        toggle("Rotate gallery covers",{look.liveTiles}){update(look.copy(liveTiles=it))}
        choices(TileEffect.entries.map{it.title},{look.tileEffect.ordinal}){update(look.copy(tileEffect=TileEffect.entries[it]))}
        val direction=button("direction"){
            ActionDialog(context).setTitle("direction")
                .setSingleChoiceItems(TileDirection.entries.map{it.title}.toTypedArray(),look.tileDirection.ordinal){dialog,i->
                    dialog.dismiss()
                    update(look.copy(tileDirection=TileDirection.entries[i]))
                }.show()
        }
        body.addView(direction,-1,-2)
        adjust("Change every",4,30,look.seconds," s"){update(look.copy(seconds=it))}
        val hint=text("",13,Color.LTGRAY).apply{setPadding(dp(6),dp(5),dp(6),dp(5))}
        body.addView(hint,-1,-2)
        refreshers.add{
            direction.text="Direction  ·  "+look.tileDirection.title+"  ▾"
            for(i in 1 until tiles.childCount)tiles.getChildAt(i).visibility=if(look.liveTiles)VISIBLE else GONE
            hint.text=when{
                look.reduced->"Live tiles are paused while motion is reduced."
                look.tileEffect==TileEffect.SHUFFLE->"Shuffle mixes slides and 3D turns on each card. Loading photos and video posters may use mobile data."
                else->"Masonry and square cards cycle photos and video posters. Pauses while scrolling or using Battery Saver. May use mobile data."
            }
        }
        section("accent")
        for(group in (Metro.palette+Metro.dusk+Metro.fjord).chunked(4)){
            if(group.first()==Metro.dusk.first())section("Dusk")
            if(group.first()==Metro.fjord.first())section("Fjord")
            val line=row()
            for((name,color) in group){
                val tile=text("",21,Color.BLACK).apply{
                    contentDescription="$name accent";gravity=Gravity.CENTER
                    acrylic(look,true,tone=color,swatch=true)
                    tooltipText=name;setOnClickListener{update(look.copy(accent=color))}
                }
                line.addView(tile,LayoutParams(0,dp(48),1f).apply{marginEnd=dp(5);bottomMargin=dp(5)})
                refreshers.add{tile.isSelected=color==look.accent;tile.text=if(tile.isSelected)"✓" else ""}
            }
            body.addView(line,-1,-2)
        }
        val custom=button(""){customColor()}
        body.addView(custom,-1,-2)
        refreshers.add{custom.text="custom color   "+hex()}
        body.addView(button("App icon"){Brand.icons(context as android.app.Activity)},-1,-2)
        section("accessibility")
        toggle("High contrast",{context.prefs().getBoolean("contrast",false)}){
            context.prefs().edit().putBoolean("contrast",it).apply()
            (context as? android.app.Activity)?.recreate()
        }
        section("reading size")
        choices(ReadingSize.entries.map{it.title},{look.size.ordinal}){update(look.copy(size=ReadingSize.entries[it]))}
        val sample=row(true).apply{setPadding(dp(14),dp(12),dp(14),dp(14))}
        val name=text("•  Licht Kreis",14)
        val caption=text("A new post is ready to read.",16).apply{setPadding(0,dp(5),0,0)}
        sample.addView(name);sample.addView(caption)
        body.addView(sample,LayoutParams(-1,-2).apply{topMargin=dp(9)})
        refreshers.add{
            name.setTextColor(look.accent);caption.textSize=look.size.sp.toFloat()
            sample.glass()
        }
        section("motion")
        if(look.fluent)toggle("Reduce motion",{look.motion==Motion.REDUCED}){update(look.copy(motion=if(it)Motion.REDUCED else Motion.TURNSTILE))}
        else choices(Motion.entries.map{it.title},{look.motion.ordinal}){update(look.copy(motion=Motion.entries[it]))}
        section("feed layout")
        val wide=resources.configuration.screenWidthDp>=600
        body.addView(text(if(wide)"Wide screen  ·  unfolded or tablet" else "Compact screen  ·  phone or cover",14,look.accent).apply{setPadding(0,0,0,dp(8))})
        choices(Layout.entries.map{it.title},{Layout.read(context).ordinal}){
            Layout.entries[it].save(context);redraw();changed(look)
        }
        section("masonry")
        choices(listOf("Compact","Balanced","Spacious"),{look.density}){update(look.copy(density=it))}
        adjust("Columns",0,6,look.columns,""){update(look.copy(columns=it))}
        body.addView(text("Layout, spacing and columns are saved separately for each screen size.",13))
        section("media")
        toggle("Muted feed previews",{look.preview}){update(look.copy(preview=it))}
        body.addView(text("Plays one visible video at a time. May use mobile data.",13))
        toggle("Open in full screen",{look.immersive}){update(look.copy(immersive=it))}
        toggle("Play videos on open",{look.autoplay}){update(look.copy(autoplay=it))}
        section("photo downloads")
        choices(listOf("Source","Medium","Large","Original"),{look.quality}){update(look.copy(quality=it))}
        body.addView(text("Size choices apply to compatible Twitter photos. Other files keep the source quality.",13))
        body.addView(button("offline & storage  ›"){storage()},-1,-2)
        section("library")
        body.addView(button("reading activity"){activitySummary()},-1,-2)
        body.addView(button("Downloads"){MediaLibrary.downloads(context as android.app.Activity)},-1,-2)
        body.addView(button("Offline gallery"){(context as? Reader)?.showOffline()},-1,-2)
        body.addView(button("Portable backup"){Portable.menu(context as android.app.Activity)},-1,-2)
        body.addView(button("Automatic backup"){Backup.dialog(context as android.app.Activity)},-1,-2)
        toggle("Combine duplicate posts",{context.prefs().getBoolean("deduplicate",true)}){
            context.prefs().edit().putBoolean("deduplicate",it).apply();filterChanged()
        }
        body.addView(text("Combines matching links across feeds. Saved posts retain their original sources.",13))
        section("sources & alerts")
        body.addView(button("manage feeds  ›",feeds),-1,-2)
        body.addView(button("alerts & background"){Alerts.settings(context as android.app.Activity)},-1,-2)
        body.addView(button("notification history"){Journal.show(context)},-1,-2)
        body.addView(button("notification settings  ↗",notifications),-1,-2)
        body.addView(button("GitHub updates"){Updates.dialog(context as android.app.Activity)},-1,-2)
        groups.addView(text("Zwielicht RSS   /   1.1.0",13,Color.LTGRAY).apply{
            setPadding(0,dp(22),0,dp(28))
        },-1,-2)
        redraw()
    }
}
