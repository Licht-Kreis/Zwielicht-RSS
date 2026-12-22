package org.lichtkreis.rss

import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.*
import android.text.TextUtils
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.recyclerview.widget.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.work.*
import com.bumptech.glide.Glide
import org.json.*
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val white=Color.WHITE

private val muted=Color.rgb(166,174,182)
private const val full=-1
private const val wrap=-2

class Reader:Activity(){
    internal var windowDp=0
        private set
    private var look=Metro()
    private var foreground=false
    private var saving=false
    private val power=object:BroadcastReceiver(){
        override fun onReceive(c:Context,i:Intent){saving=Schedule.saver(c);updateLayers()}
    }
    private val previews=FeedPreview(this){foreground && !saving && look.preview && root.childCount==1 && peek==null && !isDestroyed}
    private fun checkpoint(){
        val ex=player?:return
        Playback.remember(this,videoUrl,ex.currentPosition,ex.duration,ex.playbackState==Player.STATE_ENDED)
    }
    private var videoUrl=""
    private val accent get()=look.accent
    private var storage:StoragePanel?=null
    private var settings:SettingsPanel?=null
    private lateinit var settingsButton:ImageButton
    private lateinit var picker:TextView
    private val permanentAccent=mutableListOf<TextView>()
    private var direction=1
    private var shownMode="latest"
    private var immersive=false
    private var restoreImmersive:Boolean?=null
    private var controls:((Boolean)->Unit)?=null
    private val io=Executors.newSingleThreadExecutor()
    private lateinit var root:FrameLayout
    private lateinit var feed:RecyclerView
    private lateinit var status:TextView
    private lateinit var rulesButton:TextView
    private lateinit var filter:TextView
    private val modes=listOf("latest","channels","unread","saved")
    private lateinit var pivots:HorizontalScrollView
    private lateinit var emptyTitle:TextView
    private lateinit var emptyHint:TextView
    private lateinit var emptyPanel:LinearLayout
    private lateinit var emptyAction:TextView
    private lateinit var searchChip:TextView
    private var query=""
    private var detailPost:JSONObject?=null
    private var viewerPost:JSONObject?=null
    private var keepUnread=false
    private val networkIo=Executors.newSingleThreadExecutor()
    private val pendingSync=linkedSetOf<String?>()
    private val tabs=mutableListOf<TextView>()
    private var rows=listOf<JSONObject>()
    private lateinit var shelf:ChannelShelf
    private lateinit var mediaButton:TextView
    private var postType=PostType.ALL
    private var lastPage=Page(emptyList())
    @Volatile private var requestId=0
    private var mode="latest"
    private var channel=""
    private var folder:String?=null
    private var source:String?=null
    private var profile:ProfilePanel?=null
    private var widgetOrigin=""
    private val chosen=linkedSetOf<String>()
    private lateinit var batchBar:LinearLayout
    private lateinit var batchCount:TextView
    private var feedsPanel:FeedPanel?=null
    private var target=""
    private var busy=false
    private var activeStage:MediaStage?=null
    private var exitViewer:(()->Unit)?=null
    private var resumeMs=0L
    private var wasPlaying=false
    private var resumePlaying=true
    private var pendingFile:JSONObject?=null
    private var player:ExoPlayer?=null
    private var overlay:View?=null
    private var lastError=""
    private lateinit var feedLayout:Layout
    private var detail:View?=null
    private var detailId=""
    private var viewingId=""
    private var currentIndex=0
    private var restoreDetail=""
    private var restoreViewer=""
    private var restoreIndex=0
    private var initialPosition=0
    private var initialKey=""
    private var initialOffset=0
    private var startX=0f
    private var startY=0f
    private var canPivot=false
    private var velocity:VelocityTracker?=null
    private fun dp(i:Int)=(i*resources.displayMetrics.density).toInt()
    private fun line(vertical:Boolean=false)=LinearLayout(this).apply {
        orientation=if(vertical)LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun label(value:String,size:Int=15,color:Int=white)=TextView(this).apply {
        text=value;textSize=size.toFloat();setTextColor(color)
        metroType()
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun action(value:String,fn:()->Unit)=label(value,16,accent).apply{
        setPadding(dp(9),0,dp(9),0);minHeight=dp(48)
        setOnClickListener{fn()}
        val role=when{
            value.startsWith("back to ")->"back"
            value=="saved"->"save"
            value.isEmpty()->"clear search"
            else->value
        }
        command(role,value in listOf("sync","search","feeds","previous","next","close") && resources.configuration.screenWidthDp<600)
    }
    private fun turn(v:View,delay:Long=0){
        v.animate().cancel()
        v.translationX=0f;v.translationY=0f;v.scaleX=1f;v.scaleY=1f;v.rotationY=0f;v.alpha=1f
        if(look.reduced)return
        if(look.fluent){
            v.translationY=dp(18).toFloat();v.scaleX=.975f;v.scaleY=.975f;v.alpha=0f
            v.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(delay/3)
                .setInterpolator(DecelerateInterpolator(1.7f)).setDuration(260).start()
            return
        }
        if(look.motion==Motion.SLIDE){
            v.translationX=direction*dp(54).toFloat();v.alpha=0f
            v.animate().translationX(0f).alpha(1f).setStartDelay(delay/2).setDuration(240)
                .setInterpolator(DecelerateInterpolator(1.6f)).start()
            return
        }
        val page=v.parent===root
        v.pivotX=0f;v.cameraDistance=dp(2400).toFloat()
        v.rotationY=if(page)-44f else -58f
        v.alpha=0f
        val motion=v.animate().rotationY(0f).alpha(1f).setDuration(if(page)300 else 285).setStartDelay(delay)
            .setInterpolator(android.view.animation.PathInterpolator(.21f,.65f,.23f,1f))
        if(page){
            val under=root.getChildAt(root.indexOfChild(v)-1)
            if(under!=null && under.visibility==View.INVISIBLE){
                // Keep the outgoing content in place until the new page has drawn.
                under.visibility=View.VISIBLE
                under.animate().alpha(0f).setStartDelay(0).setDuration(150)
                    .withEndAction{
                        if(root.getChildAt(root.childCount-1)===v)under.visibility=View.INVISIBLE
                        under.alpha=1f
                    }.start()
            }
            if(v.isHardwareAccelerated){
                v.setLayerType(View.LAYER_TYPE_HARDWARE,null)
                motion.withEndAction{v.setLayerType(View.LAYER_TYPE_NONE,null)}
            }
        }
        motion.start()
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        windowDp=resources.configuration.screenWidthDp
        look=Metro.load(this)
        feedLayout=Layout.read(this)
        if(state==null){
            target=intent.getStringExtra("post").orEmpty()
            widgetOrigin=intent.getStringExtra("origin").orEmpty()
        }
        else{
            query=state.getString("query","")
            keepUnread=state.getBoolean("keepUnread")
            mode=state.getString("mode","latest").takeIf{it in modes}?:"latest"
            postType=PostType.entries.find{it.key==state.getString("postType")}?:PostType.ALL
            channel=state.getString("channel","")
            folder=state.getString("folder");source=state.getString("source")
            initialPosition=state.getInt("anchor")
            initialKey=state.getString("anchorKey","")
            initialOffset=state.getInt("anchorOffset")
            restoreDetail=state.getString("detail","")
            restoreViewer=state.getString("viewer","")
            restoreIndex=state.getInt("index")
            if(restoreViewer.isNotEmpty())restoreImmersive=state.getBoolean("immersive")
            resumeMs=state.getLong("playbackMs")
            resumePlaying=state.getBoolean("playing",true)
            pendingFile=state.getString("pendingFile")?.let{JSONObject(it)}
        }
        root=FrameLayout(this).apply{surface()}
        run{
            root.setOnHierarchyChangeListener(object:ViewGroup.OnHierarchyChangeListener{
                override fun onChildViewAdded(parent:View,child:View)=updateLayers()
                override fun onChildViewRemoved(parent:View,child:View){if(child===viewerLayer)viewerLayer=null;updateLayers()}
            })
        }
        if(Build.VERSION.SDK_INT>=30){
            WindowCompat.setDecorFitsSystemWindows(window,false)
            root.setOnApplyWindowInsetsListener { v,w->
                val i=w.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left,i.top,i.right,i.bottom);w
            }
        }
        val main=object:LinearLayout(this){
            init{orientation=VERTICAL;setPadding(dp(12),0,dp(12),0)}
            var resized:((Int)->Unit)?=null
            override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
                // Update weights, icons and labels before the child measurement pass.
                val pixels=View.MeasureSpec.getSize(widthMeasureSpec)
                if(pixels>0)resized?.invoke((pixels/resources.displayMetrics.density+.5f).toInt())
                super.onMeasure(widthMeasureSpec,heightMeasureSpec)
            }
        }
        val bar=line()
        bar.addView(label(if(look.fluent)"Zwielicht RSS" else "ZWIELICHT RSS",16,accent).apply {
            wordmark(look.fluent);isSingleLine=true;ellipsize=TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithConfiguration(10,16,1,android.util.TypedValue.COMPLEX_UNIT_SP)
        },LinearLayout.LayoutParams(0,wrap,1f))
        bar.addView(action("search"){searchDialog()})
        bar.addView(action("feeds"){sourcesDialog()})
        bar.addView(action("sync"){reload(true)})
        for(i in (if(look.fluent)1 else 0) until bar.childCount)permanentAccent.add(bar.getChildAt(i) as TextView)
        settingsButton=ImageButton(this).apply{
            setImageResource(R.drawable.tune);setColorFilter(accent);contentDescription=uiTitle("settings")
            tooltipText=contentDescription
            barFace(look)
            setOnClickListener{openSettings()}
        }
        bar.addView(settingsButton,dp(48),dp(48))
        if(look.fluent){
            bar.acrylic(look,panel=true)
            bar.setPadding(dp(13),dp(2),dp(3),dp(2))
        }else bar.setPadding(dp(4),0,0,0)
        main.addView(bar,LinearLayout.LayoutParams(full,wrap).apply{topMargin=dp(6);bottomMargin=dp(if(look.fluent)6 else 1)})
        val pivot=line()
        for(name in modes){
            val tab=label(name,if(look.fluent)13 else if(resources.configuration.screenWidthDp>=600)47 else 41,if(mode==name)white else muted).apply{
                if(look.fluent){
                    gravity=Gravity.CENTER;compoundDrawablePadding=dp(2);isSingleLine=true
                    setPadding(0,dp(7),0,0)
                }
                else {
                    minHeight=dp(52)
                    setPadding(dp(4),dp(1),dp(18),dp(7))
                }
                setOnClickListener { if(mode!=name){mode=name;reload(false,true)} }
            }
            tab.chrome()
            tab.contentDescription=uiTitle(name)+", tab "+(tabs.size+1)+" of "+modes.size
            tabs.add(tab)
            if(look.fluent){
                tab.ellipsize=TextUtils.TruncateAt.END
                pivot.addView(tab,LinearLayout.LayoutParams(0,dockHeight()-dp(12),1f))
            }else pivot.addView(tab)
        }
        pivots=HorizontalScrollView(this).apply{
            isHorizontalScrollBarEnabled=false
            addView(pivot,wrap,wrap)
        }
        if(look.fluent){
            pivots.isFillViewport=true;pivots.acrylic(look,radius=19,panel=true);pivots.setPadding(dp(5),dp(5),dp(5),dp(5))
        }else main.addView(pivots,full,wrap)
        searchChip=action(""){query="";reload(false,true)}.apply{
            isSingleLine=true;ellipsize=TextUtils.TruncateAt.END
            acrylic(look,inset=true)
        }
        main.addView(searchChip,full,wrap)
        val sub=line().apply{setPadding(0,0,0,dp(3))}
        filter=action("Archive ▾"){scopeDialog()}
        filter.isSingleLine=true;filter.ellipsize=TextUtils.TruncateAt.END
        sub.addView(filter,LinearLayout.LayoutParams(0,dp(48),1.15f))
        mediaButton=action("All posts ▾"){
            val options=PostType.entries
            ActionDialog(this).setTitle("Post type")
                .setSingleChoiceItems(options.map{it.title}.toTypedArray(),postType.ordinal){dialog,i->
                    dialog.dismiss()
                    postType=options[i];reload(false,true)
                }.show()
        }
        sub.addView(mediaButton,LinearLayout.LayoutParams(0,dp(48),1.32f))
        status=label("loading…",13,muted).apply{gravity=Gravity.END or Gravity.CENTER_VERTICAL}
        rulesButton=action(Rules.label(this)){Rules.open(this){reload(false,true);NewsWidget.refresh(this)}}.apply{
            isSingleLine=true;ellipsize=TextUtils.TruncateAt.END;maxWidth=dp(112);contentDescription="Filters and collections"
        }
        rulesButton.symbol("filters",accent,16)
        sub.addView(rulesButton,LinearLayout.LayoutParams(0,dp(48),1f))
        status.setPadding(dp(4),0,0,dp(3));status.chrome();status.accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE;status.minHeight=dp(25);status.gravity=Gravity.CENTER_VERTICAL
        if(look.fluent){status.textSize=14f;status.setTextColor(0xffd0e1f9.toInt());status.setPadding(dp(5),0,0,dp(6))}
        picker=action(feedLayout.title+" ▾"){}
        picker.contentDescription="Feed layout, ${feedLayout.title}"
        picker.setOnClickListener{
            ActionDialog(this).setTitle("feed layout")
                .setSingleChoiceItems(Layout.entries.map{it.title}.toTypedArray(),feedLayout.ordinal){dialog,i->
                    dialog.dismiss()
                    val next=Layout.entries[i]
                    if(next!=feedLayout){
                        val pos=anchor()
                        feedLayout=next
                        feedLayout.save(this)
                        picker.text=feedLayout.title+" ▾"
                        picker.contentDescription="Feed layout, ${feedLayout.title}"
                        installLayout(pos)
                    }
                }.show()
        }
        permanentAccent.addAll(listOf(picker,filter,searchChip,rulesButton,mediaButton))
        sub.addView(picker)
        main.addView(sub,full,wrap)
        fun fitChrome(){
            val compact=compactTools()
            if(look.fluent){
                val scrollLabels=resources.configuration.fontScale>1.25f && windowDp<500*resources.configuration.fontScale
                for(tab in tabs){
                    tab.layoutParams=LinearLayout.LayoutParams(if(scrollLabels)wrap else 0,dockHeight()-dp(12),1f)
                    val inset=if(scrollLabels)dp(13) else 0
                    tab.setPadding(inset,dp(5),inset,0)
                }
            }
            val wide=windowDp>=680 && resources.configuration.fontScale<=1.35f
            for(i in 1..3){
                val button=bar.getChildAt(i) as TextView
                button.command(button.text.toString(),windowDp<600*resources.configuration.fontScale.coerceAtLeast(1f))
                button.barFace(look)
            }
            if(!look.fluent)tabs.forEach{it.textSize=if(windowDp>=600)47f else 41f}
            val weights=floatArrayOf(1.15f,1.32f,1f,1.1f)
            listOf(filter,mediaButton,rulesButton,picker).forEachIndexed{i,v->
                val iconOnly=compact && i>=2
                v.layoutParams=when{
                    iconOnly->LinearLayout.LayoutParams(dp(50),dp(48))
                    wide->LinearLayout.LayoutParams(wrap,dp(48))
                    else->LinearLayout.LayoutParams(0,dp(48),weights[i])
                }
                v.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
                v.includeFontPadding=true
                v.textSize=14f;v.maxWidth=if(wide)dp(if(i==0)174 else 146) else Int.MAX_VALUE
                v.tooltipText=null;v.isSingleLine=true;v.chrome();v.ellipsize=TextUtils.TruncateAt.END
                val pad=dp(if(wide)12 else 8)
                v.setPadding(pad,0,pad,0)
                if(!wide && !iconOnly)v.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            toolbarIcons()
            (status.parent as? ViewGroup)?.removeView(status)
            if(wide){
                status.gravity=Gravity.END or Gravity.CENTER_VERTICAL
                status.setPadding(dp(6),0,dp(8),0)
                sub.addView(status,LinearLayout.LayoutParams(0,dp(48),1f))
            }else{
                status.gravity=Gravity.CENTER_VERTICAL
                status.setPadding(dp(5),0,0,dp(4))
                main.addView(status,main.indexOfChild(sub)+1,LinearLayout.LayoutParams(full,wrap))
            }
        }
        fitChrome()
        // A fold may change the measured width before Android updates its configuration.
        fun breakpoint(w:Int)=when{w<520->0;w<600->1;w<680->2;w<780->3;else->4}
        main.resized={width->
            if(width>0 && width!=windowDp){
                val before=windowDp
                windowDp=width
                if(breakpoint(width)!=breakpoint(before)){
                    val pos=anchor()
                    if(peek!=null)discardPeek()
                    val old=feedLayout
                    look=Metro.load(this)
                    feedLayout=Layout.read(this)
                    picker.text=feedLayout.title+" ▾"
                    picker.contentDescription="Feed layout, ${feedLayout.title}"
                    fitChrome()
                    feed.setItemViewCacheSize(if(width>=600)6 else 3)
                    if(old!=feedLayout || (width>=600)!=(before>=600))installLayout(pos,width)
                    if(mode=="channels" && lastPage.choices.isNotEmpty())shelf.bind(lastPage)
                }
            }
        }
        batchBar=line().apply{
            visibility=View.GONE
            acrylic(look,panel=true)
            batchCount=label("",15,accent)
            addView(batchCount,LinearLayout.LayoutParams(0,wrap,1f).apply{marginStart=dp(10)})
            val compact=resources.configuration.run{screenWidthDp<350*fontScale}
            addView(action("all"){chosen.addAll(rows.map(::postKey));showSelection()}.apply{
                if(compact)command("all",true)
                contentDescription="Select all posts"
            })
            addView(action("actions"){batchActions()}.apply{if(compact)command("actions",true)})
            addView(action("clear selection"){endSelection()}.apply{command("close",true);contentDescription="Clear selection"})
        }
        main.addView(batchBar,full,wrap)
        feed=RecyclerView(this).apply{
            layoutManager=feedLayout.manager(this@Reader,resources.configuration.screenWidthDp)
            adapter=Cards()
            itemAnimator=null
            if(look.fluent){clipToPadding=false;setPadding(0,0,0,dockHeight()+dp(16))}
            setItemViewCacheSize(if(resources.configuration.screenWidthDp>=600)6 else 3)
        }
        watchWidth(feed)
        emptyTitle=label("",34).apply{chrome()}
        emptyHint=label("",16,muted).apply{setPadding(0,dp(10),dp(12),0)}
        emptyPanel=line(true).apply{
            setPadding(dp(8),dp(24),dp(8),dp(20))
            gravity=Gravity.TOP
            addView(emptyTitle,full,wrap);addView(emptyHint,full,wrap)
            emptyAction=action("retry"){}
            addView(emptyAction,LinearLayout.LayoutParams(wrap,wrap).apply{topMargin=dp(12)})
            visibility=View.GONE
        }
        val content=FrameLayout(this)
        shelf=ChannelShelf(this){key->channel=key;reload(false,true)}
        shelf.visibility=View.GONE
        content.addView(shelf,full,shelf.extent)
        content.addView(feed,full,full)
        content.addView(emptyPanel,full,full)
        val pane=if(look.fluent && Build.VERSION.SDK_INT>=31 && !prefs().getBoolean("contrast",false))
            FrostPane(this) else FrameLayout(this)
        pane.addView(content,full,full)
        main.addView(pane,LinearLayout.LayoutParams(full,0,1f))
        if(look.fluent){
            if(!prefs().getBoolean("contrast",false)){
                val scrim=GradientDrawable().apply{
                    cornerRadius=dp(8).toFloat()
                    setColor(if(pane is FrostPane)0x7014161d else 0xbb14161d.toInt())
                }
                pivots.background=LayerDrawable(arrayOf(scrim,pivots.background)).apply{alpha=232}
            }
            pane.addView(pivots,FrameLayout.LayoutParams(full,dockHeight(),Gravity.BOTTOM).apply{bottomMargin=dp(8)})
        }
        root.addView(main,full,full);setContentView(root)
        turn(bar);turn(pivot,50)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL,"New posts",NotificationManager.IMPORTANCE_DEFAULT))
        if(Build.VERSION.SDK_INT>=33 && !prefs().getBoolean("asked",false)){
            prefs().edit().putBoolean("asked",true).apply()
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),1)
        }
        Subscriptions.schedule(this)
        prefs().registerOnSharedPreferenceChangeListener(alertListener)
        reload(false,true)
        if(state==null)Updates.onLaunch(this)
        if(state==null)NewsWidget.previews(this)
        if(state==null && prefs().getBoolean("launchSync",true) && Schedule.blocked(this)==null)reload(true,manual=false)
        state?.getString("profile")?.let{openProfile(it)}
        if(state?.getBoolean("settings")==true){
            openSettings()
            settings?.scroll?.let{scroll->scroll.post{scroll.scrollTo(0,state.getInt("settingsY"))}}
        }
        if(state?.getBoolean("storage")==true)openStorage()
        if(state?.getBoolean("feedsPanel")==true)sourcesDialog()
    }
    private fun dockHeight()=dp(68+((resources.configuration.fontScale-1f).coerceIn(0f,1.5f)*18).toInt())
    private fun cycling()=chosen.isEmpty() && foreground && !saving && look.cycle && root.childCount==1 &&
        peek==null && !isDestroyed && feed.scrollState==RecyclerView.SCROLL_STATE_IDLE
    private fun syncTiles(){
        if(!::feed.isInitialized)return
        val active=cycling()
        for(i in 0 until feed.childCount)(feed.getChildAt(i) as? Tile)?.running(active)
    }
    private var viewerLayer:View?=null
    private fun updateLayers(){
        updateBackCallback()
        syncTiles()
        // All screens share one edge-to-edge canvas. Insets pad content only.
        // Keep the origin visible behind the media viewer for its shared transition.
        val top=root.childCount-1
        for(i in 0..top){
            val child=root.getChildAt(i)
            child.importantForAccessibility=if(i==top)View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if(i>0 && child!==viewerLayer)
                child.background=null
            child.visibility=if(i==top || (root.getChildAt(top)===viewerLayer && i==top-1))View.VISIBLE else View.INVISIBLE
        }
        (root.background as? Ribbon)?.running=foreground && !saving && overlay==null
        if(::feed.isInitialized)previews.request(feed)
    }
    private fun openSettings(){
        if(settings!=null || detail!=null || overlay!=null)return
        val panel=SettingsPanel(this,::closeSettings,::sourcesDialog,{
            startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,packageName))
        }){next->
            if(next.fluent!=look.fluent){
                recreate();return@SettingsPanel
            }
            if(next.metroArt!=look.metroArt || next.citySpeed!=look.citySpeed || next.cityMotion!=look.cityMotion || (next.waves!=look.waves || next.accent!=look.accent || next.motion!=look.motion ||
                next.backdrop!=look.backdrop || next.speed!=look.speed || next.strength!=look.strength || next.opacity!=look.opacity)){
                val previous=root.background
                val wallpaper=Ribbon(next)
                if(!saving && foreground && !next.reduced)wallpaper.transitionFrom(previous)
                root.background=wallpaper
                updateLayers()
            }
            val resize=next.columns!=look.columns || next.density!=look.density
            val restyle=next.size!=look.size || next.accent!=look.accent || next.metroArt!=look.metroArt ||
                next.liveTiles!=look.liveTiles || next.tileDirection!=look.tileDirection || next.tileEffect!=look.tileEffect || next.seconds!=look.seconds || next.motion!=look.motion
            val previousAccent=look.accent
            look=next
            permanentAccent.forEach{
                it.setTextColor(accent)
                it.foreground?.setTint(accent)
                androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(it,android.content.res.ColorStateList.valueOf(accent))
            }
            settingsButton.setColorFilter(accent)
            settingsButton.barFace(look)
            if(next.accent!=previousAccent){
                tabs.forEach{it.destination(look)}
                if(mode=="channels")shelf.bind(lastPage)
            }
            searchChip.acrylic(look,inset=true)
            val layout=Layout.read(this)
            if(layout!=feedLayout || resize){
                val pos=anchor();feedLayout=layout
                picker.text=layout.title+" ▾";picker.contentDescription="Feed layout, "+layout.title
                installLayout(pos)
            }else if(restyle){
                feed.adapter?.notifyDataSetChanged()
            }
        }
        panel.storage=::openStorage
        panel.activitySummary={
            io.execute{
                val data=runCatching{Store.activity(applicationContext)}
                runOnUiThread{if(!isDestroyed && settings===panel)data.onSuccess{ReadingSummary.show(this,it)}
                    .onFailure{Toast.makeText(this,"Reading activity unavailable",Toast.LENGTH_SHORT).show()}}
            }
        }
        panel.filterChanged={reload(false);NewsWidget.refresh(this)}
        androidx.core.view.ViewCompat.setAccessibilityPaneTitle(panel,"Settings")
        settings=panel
        root.getChildAt(0).importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        root.addView(panel,full,full)
        direction=1;turn(panel)
    }
    private fun leave(panel:View,after:()->Unit={}){
        fun finish(){
            panel.setLayerType(View.LAYER_TYPE_NONE,null)
            if(panel.parent===root)root.removeView(panel)
            if(!isDestroyed && !isFinishing)after()
        }
        panel.animate().cancel()
        if(look.reduced || !panel.isShown){finish();return}
        val turns=!look.fluent && look.motion==Motion.TURNSTILE
        val under=root.getChildAt(root.indexOfChild(panel)-1)
        panel.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if(under!=null){
            under.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            under.animate().cancel()
            if(under.visibility==View.INVISIBLE)under.alpha=0f
            under.visibility=View.VISIBLE
            under.animate().alpha(1f).setStartDelay(0).setDuration(215)
                .setInterpolator(android.view.animation.PathInterpolator(.28f,0f,.28f,1f)).start()
        }
        val exit=panel.animate().setStartDelay(0).rotationY(if(turns)36f else 0f)
            .translationX(if(!look.fluent && look.motion==Motion.SLIDE)dp(46).toFloat() else 0f)
            .translationY(if(look.fluent)dp(12).toFloat() else 0f)
            .alpha(0f).setDuration(220)
            .setInterpolator(android.view.animation.PathInterpolator(.35f,0f,.53f,1f))
            .withEndAction{finish()}
        if(turns && panel.isHardwareAccelerated)panel.setLayerType(View.LAYER_TYPE_HARDWARE,null)
        exit.start()
    }
    private fun openStorage(){
        if(storage!=null)return
        val panel=StoragePanel(this,io,::closeStorage)
        settings?.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        storage=panel;root.addView(panel,full,full);direction=1;turn(panel)
    }
    private fun closeStorage(){
        val panel=storage?:return
        storage=null;settings?.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        leave(panel)
    }
    private fun closeSettings(){
        val panel=settings?:return
        settings=null
        NewsWidget.refresh(this)
        root.getChildAt(0).importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        leave(panel)
    }
    private fun anchor():Int=when(val lm=feed.layoutManager){
        is StaggeredGridLayoutManager->lm.findFirstVisibleItemPositions(null).filter{it>=0}.minOrNull()?:0
        is LinearLayoutManager->lm.findFirstVisibleItemPosition().coerceAtLeast(0)
        else->0
    }
    private fun anchorOffset(pos:Int):Int{
        val lm=feed.layoutManager?:return 0
        val view=lm.findViewByPosition(pos)?:return 0
        return (lm.getDecoratedTop(view)-feed.paddingTop).coerceIn(-feed.height,0)
    }
    private fun scrollTo(pos:Int,offset:Int=0){
        when(val lm=feed.layoutManager){
            is StaggeredGridLayoutManager->lm.scrollToPositionWithOffset(pos,offset)
            is LinearLayoutManager->lm.scrollToPositionWithOffset(pos,offset)
        }
    }
    private fun enterCards(){
        feed.viewTreeObserver.addOnPreDrawListener(object:ViewTreeObserver.OnPreDrawListener{
            override fun onPreDraw():Boolean{
                feed.viewTreeObserver.removeOnPreDrawListener(this)
                for(i in 0 until feed.childCount)turn(feed.getChildAt(i),minOf(i,7)*32L)
                return true
            }
        })
    }
    private fun watchWidth(view:RecyclerView){
        view.addOnScrollListener(object:RecyclerView.OnScrollListener(){
            override fun onScrolled(rv:RecyclerView,dx:Int,dy:Int){if(rv===feed && look.preview)previews.request(rv)}
            override fun onScrollStateChanged(rv:RecyclerView,state:Int){
                if(rv===feed){syncTiles();if(look.preview)previews.request(rv)}
            }
        })
        view.addOnLayoutChangeListener { _,left,_,right,_,oldLeft,_,oldRight,_->
            if(right-left!=oldRight-oldLeft){
                feed.post {
                    if(!isDestroyed && view===feed && feed.width>0){
                        val desired=feedLayout.readableSpans(windowDp,look,resources.configuration.fontScale)
                        val actual=when(val lm=feed.layoutManager){
                            is StaggeredGridLayoutManager->lm.spanCount
                            is GridLayoutManager->lm.spanCount
                            else->1
                        }
                        if(actual!=desired)installLayout(anchor())
                    }
                }
            }
        }
    }
    private fun compactTools()=windowDp<520*resources.configuration.fontScale.coerceAtLeast(1f)
    private fun toolbarIcons(){
        mediaButton.text=(if(postType==PostType.BOTH && compactTools())"Mixed" else postType.title)+" ▾"
        if(compactTools()){
            for((button,icon) in listOf(rulesButton to "filters",picker to feedLayout.title)){
                button.textSize=0f
                button.includeFontPadding=false
                button.setPadding(0,dp(13),0,0)
                button.symbol(icon,accent,22,true)
                button.compoundDrawablePadding=0
                button.tooltipText=button.contentDescription
            }
        }else{
            rulesButton.symbol("filters",accent,16)
            picker.symbol(feedLayout.title,accent,16)
        }
    }
    private fun installLayout(pos:Int,available:Int=windowDp){
        previews.stop()
        feed.stopScroll()
        feed.adapter=null
        feed.recycledViewPool.clear()
        toolbarIcons()
        feed.layoutManager=feedLayout.manager(this,available)
        feed.adapter=Cards()
        scrollTo(pos)
        enterCards()
    }
    override fun onSaveInstanceState(out:Bundle){
        super.onSaveInstanceState(out)
        out.putBoolean("feedsPanel",feedsPanel!=null)
        out.putString("folder",folder);out.putString("source",source);out.putString("profile",profile?.key)
        out.putBoolean("settings",settings!=null)
        out.putBoolean("storage",storage!=null)
        out.putInt("settingsY",settings?.scroll?.scrollY?:0)
        out.putBoolean("immersive",immersive)
        out.putLong("playbackMs",player?.currentPosition?:0L)
        out.putBoolean("playing",player?.playWhenReady==true || wasPlaying)
        pendingFile?.let{out.putString("pendingFile",it.toString())}
        out.putString("query",query);out.putBoolean("keepUnread",keepUnread)
        out.putString("postType",postType.key)
        out.putString("mode",mode);out.putString("channel",channel)
        val position=anchor()
        out.putInt("anchor",position)
        out.putString("anchorKey",rows.getOrNull(position)?.readerKey()?:initialKey)
        out.putInt("anchorOffset",if(rows.isEmpty())initialOffset else anchorOffset(position))
        out.putString("detail",detailId)
        out.putString("viewer",viewingId);out.putInt("index",currentIndex)
    }
    @Volatile private var peek:FrameLayout?=null
    private var destination=""
    private var settling=false
    private fun discardPeek(){
        peek?.let{it.animate().cancel();(it.parent as? ViewGroup)?.removeView(it)}
        peek=null;syncTiles();destination="";settling=false
        shelf.animate().cancel();shelf.translationX=0f
        feed.animate().cancel();emptyPanel.animate().cancel()
        feed.translationX=0f;emptyPanel.translationX=0f
        tabs.forEach{it.alpha=1f}
        if(look.preview)previews.request(feed)
    }
    private fun showPeek(next:String,dx:Float){
        val host=emptyPanel.parent as FrameLayout
        if(next!=destination){
            discardPeek()
            destination=next;previews.stop()
            val page=FrameLayout(this).apply{
                contentDescription="Preview · "+uiTitle(next)
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            peek=page;syncTiles();host.addView(page,full,full)
            val title=label(next,26,accent).apply{chrome();setPadding(dp(16),0,0,0)}
            page.addView(title,full,dp(56))
            val ch=channel;val q=query;val path=folder;val single=source;val type=postType
            io.execute{
                if(peek!==page || isDestroyed)return@execute
                val result=runCatching{Publications.page(applicationContext,next,ch,q,path,single,type)}.getOrNull()
                val items=result?.items
                runOnUiThread{
                    if(peek!==page || isDestroyed || isFinishing)return@runOnUiThread
                    if(items.isNullOrEmpty()){
                        title.text=next+"  ·  "+if(items==null)"unavailable" else "no posts"
                    }else{
                        page.removeAllViews()
                        val previewList=RecyclerView(this).apply{
                            layoutManager=feedLayout.manager(this@Reader,windowDp)
                            setItemViewCacheSize(if(resources.configuration.screenWidthDp>=600)6 else 3)
                            itemAnimator=null
                            if(look.fluent){clipToPadding=false;setPadding(0,0,0,dockHeight()+dp(16))}
                            adapter=Cards(items)
                        }
                        page.tag=result
                        page.addView(previewList,FrameLayout.LayoutParams(full,full).apply{
                            if(next=="channels")topMargin=shelf.extent
                        })
                        if(next=="channels"){
                            val previewShelf=ChannelShelf(this){}
                            previewShelf.bind(result)
                            page.addView(previewShelf,full,shelf.extent)
                        }
                    }
                }
            }
        }
        val width=host.width.coerceAtLeast(1).toFloat()
        val shift=dx.coerceIn(-width,width)
        shelf.translationX=shift;feed.translationX=shift;emptyPanel.translationX=shift
        peek?.translationX=shift+if(dx<0)width else -width
        tabs.forEach{it.alpha=when(it.text.toString()){mode->1f-.45f*abs(shift)/width;next->1f;else->.64f}}
    }
    private fun finishPeek(commit:Boolean){
        val page=peek?:return
        val next=destination
        val width=feed.width.toFloat()
        val sign=if(modes.indexOf(next)>modes.indexOf(mode))1 else -1
        settling=true;canPivot=false
        val duration=if(look.reduced)0L else 175L
        val end=if(commit)-sign*width else 0f
        for(view in listOf(feed,emptyPanel,shelf))view.animate().translationX(end).setDuration(duration).setInterpolator(DecelerateInterpolator()).start()
        page.animate().translationX(if(commit)0f else sign*width).setDuration(duration)
            .setInterpolator(DecelerateInterpolator()).withEndAction{
                if(peek!==page || isDestroyed)return@withEndAction
                if(commit){
                    val list=page.getChildAt(0) as? RecyclerView
                    val copy=(list?.adapter as? Cards)?.snapshot
                    mode=next
                    if(list!=null && copy!=null){
                        // Keep the already-bound cards, drawables and scroll layout attached.
                        val host=emptyPanel.parent as FrameLayout
                        val old=if(feed.parent===host)feed else feed.parent as View
                        lastPage=page.tag as Page
                        page.tag=null
                        if(page.childCount>1)page.removeViewAt(1)
                        feed=list
                        rows=copy
                        (list.adapter as Cards).snapshot=null
                        watchWidth(list)
                        peek=null
                        page.contentDescription=null
                        page.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        host.removeView(old)
                        emptyPanel.bringToFront()
                        emptyPanel.visibility=View.GONE
                        reload(false,promoted=true)
                    }else{
                        scrollTo(0)
                        reload(false)
                    }
                    if(!look.fluent)pivots.smoothScrollTo(tabs[modes.indexOf(next)].left,0)
                }
                discardPeek()
            }.start()
    }
    override fun dispatchTouchEvent(e:MotionEvent):Boolean{
        if(e.actionMasked==MotionEvent.ACTION_DOWN){
            velocity?.recycle();velocity=VelocityTracker.obtain()
            if(settling)discardPeek()
            startX=e.x;startY=e.y
            val location=IntArray(2)
            feed.getLocationInWindow(location)
            canPivot=chosen.isEmpty() && profile==null && feedsPanel==null && settings==null && startY>=location[1] && startY<location[1]+feed.height &&
                overlay==null && detail==null && e.x>dp(24) && e.x<root.width-dp(24)
        }
        velocity?.addMovement(e)
        if(canPivot){
            val dx=e.x-startX
            val dy=abs(e.y-startY)
            when(e.actionMasked){
                MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_CANCEL->{
                    canPivot=false
                    if(peek!=null){finishPeek(false);return true}
                }
                MotionEvent.ACTION_MOVE->{
                    val slop=ViewConfiguration.get(this).scaledTouchSlop
                    if(peek==null && dy>slop && dy>abs(dx))canPivot=false
                    if(peek!=null || (canPivot && abs(dx)>slop && abs(dx)>dy*1.6f)){
                        val next=modes.getOrNull(modes.indexOf(mode)+if(dx<0)1 else -1)
                        if(next!=null){
                            if(peek==null){
                                val cancel=MotionEvent.obtain(e);cancel.action=MotionEvent.ACTION_CANCEL
                                super.dispatchTouchEvent(cancel);cancel.recycle()
                            }
                            showPeek(next,dx)
                            return true
                        }else if(peek!=null){discardPeek();canPivot=false;return true}
                    }
                }
                MotionEvent.ACTION_UP->if(peek!=null){
                    val forward=modes.indexOf(destination)>modes.indexOf(mode)
                    velocity?.computeCurrentVelocity(1000)
                    val speed=(velocity?.xVelocity?:0f)*(if(forward)-1 else 1)
                    val flick=abs(dx)>dp(24) && speed>dp(720)
                    finishPeek((dx<0)==forward && speed> -dp(600) && (flick || abs(dx)>minOf(dp(80),feed.width/4)))
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(e)
    }
    private val alertListener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
        if(isDestroyed || isFinishing)return@OnSharedPreferenceChangeListener
        if(key=="alertChange")reload(false)
        if(key=="health:$ARCHIVE" && foreground){
            feedsPanel?.refresh()
            refreshDirectory()
            reload(false)
        }
    }
    override fun onNewIntent(i:Intent){
        super.onNewIntent(i);setIntent(i);closeProfile();endSelection();discardPeek();closeStorage();closeFeeds();closeSettings();closeMedia();closeDetail();target=i.getStringExtra("post").orEmpty()
        postType=PostType.ALL
        widgetOrigin=i.getStringExtra("origin").orEmpty();mode="latest";channel="";folder=null;source=null;query="";reload(false,true)
    }
    override fun onRestart(){super.onRestart();feedsPanel?.refresh();refreshDirectory();reload(false)}
    private fun reload(network:Boolean,animate:Boolean=false,only:String?=null,promoted:Boolean=false,manual:Boolean=network){
        if(network){
            if(busy){
                if(only==null)pendingSync.clear()
                if(null !in pendingSync)pendingSync.add(only)
                feedsPanel?.syncing(true,null in pendingSync)
                status.text="sync queued"
                Toast.makeText(this,"Sync queued",Toast.LENGTH_SHORT).show()
                return
            }
            busy=true;feedsPanel?.syncing(true,null in pendingSync);status.text="syncing…"
            networkIo.execute{
                val start=android.os.SystemClock.elapsedRealtime()
                val result=try{
                    Store.update(applicationContext,force=manual,only=only){isDestroyed}
                }catch(e:Exception){
                    android.util.Log.w("Zwielicht RSS","Sync interrupted by "+e.javaClass.simpleName)
                    SyncResult(0,0,0,emptyList(),interrupted=true)
                }
                if(manual)result.record(applicationContext,android.os.SystemClock.elapsedRealtime()-start)
                runOnUiThread{
                    if(!isDestroyed && !isFinishing){
                        busy=false;feedsPanel?.syncing(false);feedsPanel?.refresh();refreshDirectory()
                        if(manual && foreground && pendingSync.isEmpty()){
                            Toast.makeText(this,result.message(),Toast.LENGTH_SHORT).show()
                        }
                        lastError=if(result.interrupted)result.message() else Subscriptions.all(this).mapNotNull{
                            val err=Subscriptions.health(this,it.url).optString("error")
                            if(err.isBlank())null else it.label+" · "+err
                        }.joinToString("\n")
                        reload(false)
                        if(pendingSync.isNotEmpty()){
                            val next=pendingSync.first()
                            pendingSync.remove(next)
                            reload(true,only=next)
                        }
                    }
                }
            }
            return
        }
        val token=++requestId
        rulesButton.text=Rules.label(this)
        toolbarIcons()
        val type=postType
        mediaButton.contentDescription="Post type, ${type.title}"
        mediaButton.symbol(type.title,accent,16)
        val m=mode;val ch=channel;val q=query;val path=folder;val single=source
        searchChip.visibility=if(q.isBlank())View.GONE else View.VISIBLE
        searchChip.text="×    "+q
        searchChip.contentDescription="Clear search: "+q
        direction=if(modes.indexOf(m)<modes.indexOf(shownMode))-1 else 1
        val switching=shownMode!=m
        shownMode=m
        tabs.forEach{tab->
            tab.isSelected=tab.text==m
            if(tab.isSelected && look.fluent && resources.configuration.fontScale>1.25f)tab.post{
                if(tab.isSelected)pivots.scrollTo((tab.left-(pivots.width-tab.width)/2).coerceAtLeast(0),0)
            }
            tab.destination(look)
            if(switching && look.fluent){
                tab.animate().cancel()
                tab.translationY=0f
                if(!look.reduced && tab.isSelected){
                    tab.translationY=dp(4).toFloat()
                    tab.animate().translationY(0f).setDuration(180).setInterpolator(DecelerateInterpolator(1.5f)).start()
                }
            }
            if(switching && !look.reduced && !look.fluent){
                tab.animate().cancel()
                tab.translationX=direction*dp(18).toFloat()
                tab.animate().translationX(0f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
            }
        }
        if(animate && !look.fluent)pivots.post{
            val offset=tabs[modes.indexOf(m)].left
            if(look.reduced)pivots.scrollTo(offset,0) else pivots.smoothScrollTo(offset,0)
        }
        if(animate && chosen.isNotEmpty())endSelection()
        val groupStyle=Subscriptions.groups(this).optJSONObject(path.orEmpty())
        filter.symbol(if(single!=null)"pin" else groupStyle?.optString("icon")?:"folders",groupStyle?.optInt("color",accent)?:accent,16)
        val groupLabel=when{
            single!=null->Subscription.read(this,single).label
            path==ARCHIVE_GROUP->"Archive"
            path==null && sources()==listOf(ARCHIVE)->Subscription.read(this,ARCHIVE).folder.let{
                if(it==ARCHIVE_GROUP)"Archive" else it.ifBlank{"Ungrouped"}
            }
            path!=null->path.ifBlank{"Ungrouped"}
            else->"All feeds"
        }
        filter.text=groupLabel+" ▾"
        filter.contentDescription="Feed group, $groupLabel"
        if(promoted)bindChannels(lastPage) else if(m!="channels")bindChannels(null)
        if(promoted){
            if(!busy && lastError.isEmpty())status.text=if(rows.size==1)"1 post" else "${rows.size} posts"
            return
        }
        io.execute {
            if(token!=requestId || isDestroyed)return@execute
            val data=runCatching {Publications.page(applicationContext,m,ch,q,path,single,type)}
            val items=data.getOrNull()?.items.orEmpty()
            runOnUiThread {
                if(isDestroyed||isFinishing)return@runOnUiThread
                if(token!=requestId)return@runOnUiThread
                if(data.isFailure){status.text="cache unavailable";return@runOnUiThread}
                lastPage=data.getOrThrow()
                lastPage.directory?.let(::bindDirectory)
                bindChannels(lastPage)
                val wasEmpty=rows.isEmpty()
                val previous=anchor()
                val keep=if(!animate && previous>0)rows.getOrNull(previous)?.readerKey() else null
                val offset=if(keep==null)0 else anchorOffset(previous)
                rows=items
                if(chosen.isNotEmpty()){chosen.retainAll(items.map(::postKey).toSet());showSelection()}
                feed.adapter!!.notifyDataSetChanged()
                emptyPanel.visibility=if(rows.isEmpty() && !busy)View.VISIBLE else View.GONE
                if(rows.isEmpty()){
                    val (title,hint)=when{
                        lastError.isNotEmpty()->"sync failed" to "Tap details above to check the connection or feed."
                        q.isNotEmpty()->"no matches" to "Try fewer words or tap × above to clear your search."
                        type!=PostType.ALL->"no matching posts" to "Choose All posts to include other media types."
                        m=="channels" && ch.isNotEmpty()->"no posts here" to "Select All or clear the filters to expand this view."
                        (path!=null || single!=null)->"no posts here" to "Change the group or sync this feed."
                        Rules.label(this)!="filters ▾"->"no matching posts" to "Review your collection or mute rules in filters."
                        m=="saved"->"save for later" to "Long press a card and choose save post, or tap the bookmark inside a post."
                        m=="unread"->"all caught up" to "New posts will appear here. Long press a card in latest to mark it unread."
                        sources().isNotEmpty()->"no posts yet" to "Tap sync to check your subscriptions."
                        else->"add a feed" to "Open feeds above to subscribe to an RSS or Atom feed."
                    }
                    emptyTitle.text=title;emptyHint.text=hint
                    fun offer(label:String,role:String=label,act:()->Unit){
                        emptyAction.text=label
                        emptyAction.command(role)
                        emptyAction.setOnClickListener{act()}
                    }
                    when{
                        lastError.isNotEmpty()->offer("retry"){reload(true)}
                        q.isNotEmpty()->offer("clear search"){query="";reload(false,true)}
                        type!=PostType.ALL->offer("all posts"){postType=PostType.ALL;reload(false,true)}
                        m=="channels" && ch.isNotEmpty()->offer("all channels","all posts"){channel="";reload(false,true)}
                        path!=null || single!=null->offer("change group","folders"){scopeDialog()}
                        Rules.label(this)!="filters ▾"->offer("review filters","filters"){rulesButton.performClick()}
                        m=="saved" || m=="unread"->offer("go to latest","list"){mode="latest";reload(false,true)}
                        sources().isEmpty()->offer("manage feeds","feeds"){sourcesDialog()}
                        else->offer("sync now","sync"){reload(true)}
                    }
                }
                status.text=when{
                    pendingSync.isNotEmpty()->"sync queued"
                    busy->"syncing…"
                    lastError.isNotEmpty()->"sync issue · details"
                    rows.isEmpty() && q.isNotEmpty()->"no matches"
                    rows.isEmpty() && m=="saved"->"none saved"
                    rows.isEmpty() && m=="unread"->"all read"
                    rows.isEmpty()->"no posts"
                    rows.size==1->"1 post"
                    else->"${rows.size} posts"
                }
                if(lastError.isNotEmpty())status.symbol("issues",accent) else status.setCompoundDrawables(null,null,null,null)
                status.setOnClickListener{if(lastError.isNotEmpty())ActionDialog(this).setMessage(lastError).show()}
                if((animate || wasEmpty) && rows.isNotEmpty()){
                    val restored=if(initialKey.isEmpty())-1 else rows.indexOfFirst{it.readerKey()==initialKey}
                    scrollTo(if(restored>=0)restored else initialPosition.coerceIn(rows.indices),if(restored>=0)initialOffset else 0)
                    initialPosition=0;initialKey="";initialOffset=0
                    enterCards()
                }else if(keep!=null && rows.getOrNull(previous)?.readerKey()!=keep){
                    val index=rows.indexOfFirst{it.readerKey()==keep}
                    if(index>=0)scrollTo(index,offset)
                }
                if(rows.isNotEmpty()){
                    if(restoreDetail.isNotBlank())rows.find{it.readerKey()==restoreDetail}?.let{readPost(it)}
                    if(restoreViewer.isNotBlank())rows.find{it.readerKey()==restoreViewer}?.let{
                        val files=it.getJSONArray("media").objects()
                        if(files.isNotEmpty())viewMedia(files,restoreIndex.coerceIn(files.indices),it.optString("link"),restoreViewer)
                    }
                    restoreDetail="";restoreViewer=""
                }
                if(target.isNotEmpty()){
                    val at=rows.indexOfFirst{it.optString("id")==target && (widgetOrigin.isEmpty() || widgetOrigin==it.optString("origin"))}
                    if(at>=0){
                        scrollTo(at);target=""
                        if(widgetOrigin.isNotEmpty()){widgetOrigin="";readPost(rows[at])}
                    }
                }
            }
        }
    }
    private fun searchDialog(){
        val entry=EditText(this).apply{
            hint="Words, @author, channel or link"
            setSingleLine();setText(query);setSelection(query.length)
            imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            filters=arrayOf(android.text.InputFilter.LengthFilter(240))
        }
        val box=line(true).apply{setPadding(dp(18),0,dp(18),0);addView(entry,full,wrap)}
        val dialog=ActionDialog(this).setTitle("search · "+mode).setView(box)
            .setPositiveButton("search"){_,_->query=entry.text.toString().trim();reload(false,true)}
            .setNegativeButton("cancel",null)
            .setNeutralButton("clear"){_,_->query="";reload(false,true)}.create()
        entry.setOnEditorActionListener{_,id,_->
            if(id==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();true
            }else false
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show();entry.requestFocus()
    }
    private fun changeFlag(p:JSONObject,field:String,value:Boolean,refresh:Boolean=true,failed:()->Unit={}){
        if(p.optBoolean(field)==value)return
        p.put(field,value)
        val snapshot=JSONObject(p.toString())
        io.execute{
            val result=runCatching{Store.change(applicationContext,snapshot,field,value)}
            runOnUiThread{
                if(!isDestroyed && !isFinishing){
                    if(result.isFailure){
                        if(p.optBoolean(field)==value){
                            p.put(field,!value)
                            if(detailPost===p)failed()
                        }
                        Toast.makeText(this,"Could not update reading state",Toast.LENGTH_SHORT).show()
                    }
                    if(refresh && detail==null && overlay==null)reload(false)
                }
            }
        }
    }
    private fun share(p:JSONObject){
        val body=p.optString("link").ifBlank{p.optString("text")}
        val send=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,body)
        startActivity(Intent.createChooser(send,"Share post"))
    }
    private fun options(p:JSONObject){
        if(chosen.isNotEmpty()){selectPost(p);return}
        val saved=p.optBoolean("saved");val read=p.optBoolean("read")
        val choices=arrayOf(if(saved)"remove bookmark" else "save post",
            if(read)"mark unread" else "mark read","share","read post","account profile","select posts")
        ActionDialog(this).setItems(choices){_,i->
            when(i){
                0->changeFlag(p,"saved",!saved)
                1->changeFlag(p,"read",!read)
                2->share(p)
                3->readPost(p)
                4->openProfile(p.accountId())
                5->selectPost(p)
            }
        }.show()
    }
    private fun postKey(p:JSONObject)=p.readerKey()
    private fun mark(view:View,p:JSONObject){
        val selected=chosen.isNotEmpty() && postKey(p) in chosen
        view.isSelected=selected
        view.isActivated=selected
        view.foreground=if(!selected)null else android.graphics.drawable.GradientDrawable().apply{
            setColor((accent and 0xffffff) or 0x32000000)
            setStroke(dp(3),accent)
            if(look.fluent)cornerRadius=dp(8).toFloat()
        }.let{android.graphics.drawable.InsetDrawable(it,if(view is Tile) view.paddingLeft else 0)}
    }
    private fun showSelection(){
        updateBackCallback()
        batchBar.visibility=if(chosen.isEmpty())View.GONE else View.VISIBLE
        batchCount.text="${chosen.size} selected"
        for(i in 0 until feed.childCount){
            val v=feed.getChildAt(i)
            rows.getOrNull(feed.getChildAdapterPosition(v))?.let{mark(v,it)}
        }
        syncTiles()
    }
    private fun endSelection(){chosen.clear();showSelection()}
    private fun selectPost(p:JSONObject){
        val key=postKey(p)
        if(!chosen.add(key))chosen.remove(key)
        showSelection()
    }
    private fun batchActions(){
        val posts=rows.filter{postKey(it) in chosen}
        if(posts.isEmpty())return
        fun applyBatch(i:Int){
            val field=if(i<2)"read" else "saved"
            val value=i%2==0
            val edits=posts.filter{it.optBoolean(field)!=value}
            endSelection()
            if(edits.isEmpty())return
            io.execute{
                val result=runCatching{Store.changeMany(applicationContext,edits,field,value)}
                runOnUiThread{if(!isDestroyed && !isFinishing){
                    Toast.makeText(this,if(result.isSuccess)"Updated ${edits.size} posts" else "Could not update selection",Toast.LENGTH_SHORT).show()
                    reload(false)
                }}
            }
        }
        ActionDialog(this).setTitle("${posts.size} selected").setItems(arrayOf("mark read","mark unread","save post","remove bookmark")){_,i->
            if(i==3)ActionDialog(this).setMessage("Remove bookmarks from the selected posts?")
                .setNegativeButton("cancel",null).setPositiveButton("remove"){_,_->applyBatch(i)}.show()
            else applyBatch(i)
        }.show()
    }
    private fun closeProfile(){profile?.let{leave(it)};profile=null}
    private fun openProfile(key:String){
        if(profile!=null)return
        if(chosen.isNotEmpty())endSelection()
        val page=ProfilePanel(this,key,::closeProfile){p->
            closeProfile()
            if(detail!=null)closeDetail()
            readPost(p)
        }
        profile=page
        root.addView(page,full,full);turn(page)
        io.execute{
            val result=runCatching{Store.timeline(applicationContext,"latest","",allAccounts=true)
                .getJSONArray("rows").objects().filter{it.accountId()==key}}
            runOnUiThread{if(!isDestroyed && page===profile)page.show(result.getOrNull().orEmpty())}
        }
    }
    private fun bindChannels(page:Page?){
        val visible=mode=="channels" && page!=null
        shelf.visibility=if(visible)View.VISIBLE else View.GONE
        if(visible){
            channel=page!!.active
            shelf.bind(page)
        }
        for(child in listOf(feed,emptyPanel)){
            val params=child.layoutParams as FrameLayout.LayoutParams
            val offset=if(visible)shelf.extent else 0
            if(params.topMargin!=offset){params.topMargin=offset;child.layoutParams=params}
        }
    }
    private var archiveEntries:List<Publication>?=null
    private var scopeAdapter:ScopeAdapter?=null
    private fun bindDirectory(entries:List<Publication>){
        if(archiveEntries==entries)return
        archiveEntries=entries
        feedsPanel?.bindDirectory(entries)
        scopeAdapter?.let{populateScopes(it)}
    }
    // A scoped timeline can omit the archive file entirely.
    private fun refreshDirectory(){
        if(!hasSource(ARCHIVE) || (feedsPanel==null && scopeAdapter==null))return
        io.execute{
            val entries=runCatching{Store.directory(applicationContext)}.getOrNull()?:return@execute
            runOnUiThread{
                if(!isDestroyed && !isFinishing && hasSource(ARCHIVE))bindDirectory(entries)
            }
        }
    }
    private fun scopeDialog(){
        val adapter=ScopeAdapter()
        scopeAdapter=adapter
        populateScopes(adapter)
        val dialog=ActionDialog(this).setTitle("groups & channels")
            .setAdapter(adapter){_,i->adapter.choose(i)}.show()
        dialog.listView.apply{
            divider=android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            dividerHeight=dp(4)
            setPadding(dp(12),0,dp(12),dp(12))
            clipToPadding=false
        }
        dialog.setOnDismissListener{if(scopeAdapter===adapter)scopeAdapter=null}
        refreshDirectory()
    }
    private fun populateScopes(adapter:ScopeAdapter){
        val subscriptions=Subscriptions.all(this)
        val stars=favorites()
        val choices=mutableListOf<ScopeEntry>()
        fun scope(path:String?,url:String?=null){
            folder=path;source=url;channel=""
            if(path==ARCHIVE_GROUP || url==ARCHIVE)mode="channels"
            reload(false,true)
        }
        val selected=if(mode=="channels")channel else ""
        if(subscriptions.size>1 || ((folder!=null || source!=null) && subscriptions.none{it.url==ARCHIVE}))
            choices+=ScopeEntry("All feeds","all posts",accent,active=folder==null && source==null && selected.isBlank()){scope(null)}
        for(key in stars.keys().asSequence().sortedBy{stars.optString(it)})
            choices+=ScopeEntry(stars.optString(key),"favorite",accent){openProfile(key)}
        for(sub in subscriptions.filter{it.pinned})
            choices+=ScopeEntry(sub.label,"pin",accent){scope(null,sub.url)}
        val styles=Subscriptions.groups(this)
        val groups=subscriptions.groupBy{it.folder}
        val paths=Subscriptions.folders(this).sortedBy{it!=ARCHIVE_GROUP}.toMutableList()
        if(groups.containsKey(""))paths.add("")
        for(path in paths){
            val name=path.ifBlank{"Ungrouped"}
            val style=styles.optJSONObject(path)
            val ink=style?.optInt("color",accent)?:accent
            val members=groups[path].orEmpty()
            val current=source==null && selected.isBlank() && (folder==path ||
                (folder==null && subscriptions.size==1 && members.size==1))
            choices+=ScopeEntry(name,style?.optString("icon")?:"folders",ink,heading=true,active=current){scope(path)}
            for(sub in members){
                if(sub.url==ARCHIVE){
                    for(pub in archiveEntries?:Publications.archive)
                        choices+=ScopeEntry(pub.name,"feeds",ink,parent=name,publication=pub,active=selected==pub.key){archiveChannel(pub.key)}
                }else{
                    val label=sub.title.ifBlank{Subscriptions.health(this,sub.url).optString("title").ifBlank{sub.label}}
                    choices+=ScopeEntry(label,if(sub.pinned)"pin" else "feeds",ink,parent=name,
                        active=source==sub.url || selected==Offline.key(sub.url)){scope(path,sub.url)}
                }
            }
        }
        choices+=ScopeEntry("Manage feeds  ›","feeds",accent){sourcesDialog()}
        adapter.update(choices)
    }
    private fun archiveChannel(key:String){
        mode="channels";folder=Subscription.read(this,ARCHIVE).folder;source=null;channel=key
        reload(false,true)
    }
    private fun closeFeeds(){
        val panel=feedsPanel?:return
        feedsPanel=null
        (settings?:root.getChildAt(0)).importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        leave(panel)
    }
    private fun refreshSubscriptions(removed:String?){
        NewsWidget.refresh(this)
        Subscriptions.schedule(this)
        if(removed==ARCHIVE)archiveEntries=null
        if(removed!=null)networkIo.execute{Store.remove(applicationContext,removed)}
        channel="";folder=null;source=null
        lastError=Subscriptions.all(this).mapNotNull{
            val err=Subscriptions.health(this,it.url).optString("error")
            if(err.isBlank())null else it.label+" · "+err
        }.joinToString("\n")
        reload(false,true)
    }
    private fun sourcesDialog(){
        if(feedsPanel!=null)return
        val panel=FeedPanel(this,::closeFeeds,{selectDocument(false)},{selectDocument(true)},
            {url->reload(true,only=url)},::refreshSubscriptions){path->
                closeFeeds();closeSettings()
                folder=path;channel="";source=null
                if(path==ARCHIVE_GROUP)mode="channels"
                reload(false,true)
            }
        (settings?:root.getChildAt(0)).importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        panel.openChannel={key->closeFeeds();closeSettings();archiveChannel(key)}
        feedsPanel=panel;panel.syncing(busy,null in pendingSync)
        archiveEntries?.let(panel::bindDirectory)
        refreshDirectory()
        root.addView(panel,full,full);direction=1;turn(panel)
    }
    private fun selectDocument(export:Boolean){
        fun launch(){
            val intent=Intent(if(export)Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(if(export)"text/xml" else "*/*")
            if(export)intent.putExtra(Intent.EXTRA_TITLE,"Zwielicht-RSS.opml")
            try{startActivityForResult(intent,if(export)62 else 61)}
            catch(_:ActivityNotFoundException){Toast.makeText(this,"No document picker installed",Toast.LENGTH_LONG).show()}
        }
        if(export)ActionDialog(this).setTitle("Export subscriptions?")
            .setMessage("OPML contains complete feed addresses including private query tokens, folder names and alert preferences. Keep this file private.")
            .setNegativeButton("cancel",null).setPositiveButton("export"){_,_->launch()}.show()
        else launch()
    }
    @Deprecated("System document picker")
    override fun onActivityResult(code:Int,result:Int,data:Intent?){
        super.onActivityResult(code,result,data)
        if(result!=RESULT_OK)return
        if(code==71 || code==72){data?.data?.takeIf{it.scheme=="content"}?.let{Portable.result(this,it,code==71)};return}
        if(code !in 61..62)return
        val uri=data?.data?:return
        if(uri.scheme!="content")return
        io.execute{
            val outcome=runCatching{
                if(code==62){
                    val bytes=Subscriptions.export(applicationContext).toByteArray()
                    val stream=contentResolver.openOutputStream(uri,"wt")?:error("Cannot write document")
                    stream.use{it.write(bytes)}
                    null
                }else{
                    val stream=contentResolver.openInputStream(uri)?:error("Cannot open document")
                    val xml=stream.use{input->
                        val buffer=ByteArray(16384)
                        val out=java.io.ByteArrayOutputStream()
                        while(true){
                            val n=input.read(buffer)
                            if(n<0)break
                            check(out.size()+n<=2097152){"OPML exceeds 2 MiB"}
                            out.write(buffer,0,n)
                        }
                        out.toString("UTF-8")
                    }
                    Subscriptions.preview(applicationContext,xml)
                }
            }
            runOnUiThread{
                if(isDestroyed||isFinishing)return@runOnUiThread
                outcome.onSuccess{doc->
                    if(doc==null)Toast.makeText(this,"Subscriptions exported",Toast.LENGTH_SHORT).show()
                    else reviewImport(doc)
                }.onFailure{Toast.makeText(this,it.message?:"OPML operation failed",Toast.LENGTH_LONG).show()}
            }
        }
    }
    private fun reviewImport(doc:JSONObject){
        val entries=doc.getJSONArray("entries").objects().map{Subscription.from(it)}
        val stats="${entries.size} new · ${doc.optInt("duplicates")} duplicates · ${doc.optInt("invalid")} invalid"
        if(entries.isEmpty()){
            ActionDialog(this).setTitle("No new subscriptions").setMessage(stats).setPositiveButton("done",null).show()
            return
        }
        val checked=BooleanArray(entries.size){true}
        val names=entries.map{(if(it.folder.isBlank())"" else it.folder+" / ")+it.label+"\n"+it.address}.toTypedArray()
        val title=label("Import OPML\n"+stats,17).apply{setPadding(dp(20),dp(16),dp(20),dp(12))}
        ActionDialog(this).setCustomTitle(title)
            .setMultiChoiceItems(names,checked){_,i,value->checked[i]=value}
            .setNegativeButton("cancel",null)
            .setPositiveButton("add & sync"){_,_->
                val selected=entries.filterIndexed{i,_->checked[i]}
                if(selected.isNotEmpty()){
                    Subscriptions.save(this,selected,true)
                    feedsPanel?.refresh();refreshSubscriptions(null);reload(true)
                    Toast.makeText(this,"Added ${selected.size} feeds",Toast.LENGTH_SHORT).show()
                }
            }.show()
    }
    private fun browse(url:String){
        if(url.startsWith("https://"))runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}
    }
    private inner class Card(val box:LinearLayout):RecyclerView.ViewHolder(box){
        val author=label("",17,accent)
        val account=label("",14,0xffc3cdd9.toInt())
        val avatar=Portrait(this@Reader)
        val age=label("",12,muted)
        val headline=label("",look.size.sp+2).apply{
            typeface=Typeface.DEFAULT_BOLD
            setPadding(0,dp(12),0,dp(3))
            ellipsize=TextUtils.TruncateAt.END
            androidx.core.view.ViewCompat.setAccessibilityHeading(this,true)
        }
        val copy=label("",look.size.sp)
        val gallery=line()
        val stats=label("",13,muted)
        val links=line(true)
        init{
            run{
                box.glass();box.setPadding(dp(14),dp(14),dp(14),dp(12))
                (box.layoutParams as? RecyclerView.LayoutParams)?.bottomMargin=dp(9)
            }
            if(resources.configuration.screenWidthDp>=840)(box.layoutParams as? RecyclerView.LayoutParams)?.setMargins(dp(4),0,dp(4),dp(9))
            val head=line()
            head.addView(avatar,dp(36),dp(36))
            val names=line(true).apply{setPadding(dp(10),0,0,0);addView(author);addView(account);addView(age)}
            head.addView(names,LinearLayout.LayoutParams(0,wrap,1f))
            box.addView(head,full,wrap)
            box.addView(headline,full,wrap)
            copy.setPadding(0,dp(10),0,dp(12));copy.setLineSpacing(dp(2).toFloat(),1f)
            box.addView(copy,full,wrap);box.addView(gallery,full,dp(214))
            stats.setPadding(0,dp(10),0,dp(6));box.addView(stats,full,wrap)
            box.addView(links,full,wrap)
            box.addView(View(this@Reader).apply{setBackgroundColor(0xff25292c.toInt())},full,1)
        }
        fun bind(p:JSONObject){
            author.typeface=Typeface.create("sans-serif-medium",0)
            copy.textSize=look.size.sp.toFloat()
            author.setTextColor(if(p.optBoolean("read"))muted else accent)
            author.text=markers(p)+p.accountName()
            account.text=p.accountHandle()
            account.visibility=if(account.text.isBlank())View.GONE else View.VISIBLE
            avatar.bind(p)
            avatar.setOnClickListener{if(chosen.isEmpty())openProfile(p.accountId()) else selectPost(p)}
            box.setOnClickListener{readPost(p)}
            age.text=p.published(true)
            headline.text=p.optString("title")
            headline.visibility=if(headline.text.isBlank())View.GONE else View.VISIBLE
            headline.maxLines=3
            copy.text=p.optString("text");copy.maxLines=6;copy.ellipsize=TextUtils.TruncateAt.END
            copy.setOnClickListener{readPost(p)}
            author.setOnClickListener{readPost(p)}
            for(v in listOf(box,copy,author))v.setOnLongClickListener{options(p);true}
            gallery.removeAllViews()
            val frames=mutableListOf<FrameLayout>();box.tag=frames
            val media=p.getJSONArray("media").objects()
            gallery.visibility=if(media.isEmpty())View.GONE else View.VISIBLE
            media.take(3).forEachIndexed{i,m->
                val tile=FrameLayout(this@Reader).apply{setBackgroundColor(0xff162329.toInt())}
                val image=ImageView(this@Reader).apply{scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription="Attachment ${i+1} of ${media.size}"}
                tile.addView(image,full,full)
                if(m.cover().isNotEmpty())Glide.with(image).load(Offline.model(this@Reader,m.cover())).fitCenter().dontAnimate().coverInto(image,m)
                else VideoCovers.inspect(image,m,null)
                val badge=when{
                    i==2&&media.size>3->"+${media.size-2}"
                    m.optString("type")=="video"->"▶"
                    m.optString("type")=="video-thumbnail"->"preview"
                    else->""
                }
                if(badge.isNotEmpty())tile.addView(label(badge,19).apply{gravity=Gravity.CENTER;setBackgroundColor(0x58000000)},full,full)
                tile.setTag(R.id.preview_media,m)
                tile.tag=p.readerKey()
                tile.setOnClickListener{if(chosen.isNotEmpty())selectPost(p) else viewMedia(media,i,p.optString("link"),p.readerKey(),tile)}
                frames.add(tile)
                gallery.addView(tile,LinearLayout.LayoutParams(0,full,if(i==0&&media.size==3)1.6f else 1f).apply{marginEnd=dp(3)})
            }
            val counts=p.getJSONObject("metrics")
            stats.text=listOf("replies","retweets","quotes","likes","views").filter{counts.has(it)}
                .joinToString("    "){"%,d".format(counts.getLong(it))+" "+it}
            stats.visibility=if(stats.text.isEmpty())View.GONE else View.VISIBLE
            links.removeAllViews()
            val original=p.optString("link")
            fun linkButton(label:String,url:String){
                links.addView(action(label){browse(url)}.apply{
                    gravity=Gravity.START or Gravity.CENTER_VERTICAL
                    setPadding(dp(14),0,dp(12),0)
                    tooltipText=url
                },full,wrap)
            }
            if(original.isNotBlank())linkButton("open original",original)
            p.getJSONArray("links").objects().forEach{l->linkButton(l.optString("label"),l.getString("url"))}
        }
    }
    private inner class TileHolder(val tile:Tile):RecyclerView.ViewHolder(tile)
    private inner class Cards(var snapshot:List<JSONObject>?=null):RecyclerView.Adapter<RecyclerView.ViewHolder>(){
        override fun getItemCount()=(snapshot?:rows).size
        override fun getItemViewType(position:Int)=feedLayout.ordinal
        override fun onCreateViewHolder(parent:ViewGroup,type:Int):RecyclerView.ViewHolder {
            val style=Layout.entries[type]
            return if(style==Layout.LIST)Card(line(true).apply{layoutParams=RecyclerView.LayoutParams(full,wrap)})
            else TileHolder(Tile(this@Reader,style==Layout.SQUARE))
        }
        override fun onBindViewHolder(holder:RecyclerView.ViewHolder,position:Int){
            val p=(snapshot?:rows)[position]
            mark(holder.itemView,p)
            if(look.preview && snapshot==null){
                previews.rebinding(holder.itemView)
                previews.request(feed)
            }
            when(holder){
                is Card->holder.bind(p)
                is TileHolder->{
                    holder.tile.onOptions{options(p)}
                    holder.tile.onAccount{if(chosen.isEmpty())openProfile(p.accountId()) else selectPost(p)}
                    holder.tile.bind(p,{readPost(p)}){index->
                        if(chosen.isNotEmpty())selectPost(p) else viewMedia(p.getJSONArray("media").objects(),index,p.optString("link"),p.readerKey(),holder.tile.thumbnail)
                    }
                    if(holder.tile.isAttachedToWindow)holder.tile.running(snapshot==null && holder.itemView.parent===feed && cycling())
                }
            }
        }
        override fun onViewAttachedToWindow(holder:RecyclerView.ViewHolder){
            (snapshot?:rows).getOrNull(holder.bindingAdapterPosition)?.let{mark(holder.itemView,it)}
            if(holder is TileHolder)holder.tile.running(snapshot==null && holder.itemView.parent===feed && cycling())
        }
        override fun onViewDetachedFromWindow(holder:RecyclerView.ViewHolder){
            if(holder is TileHolder)holder.tile.running(false)
        }
        override fun onViewRecycled(holder:RecyclerView.ViewHolder){
            if(holder is TileHolder)holder.tile.recycle()
            if(holder is Card){
                holder.avatar.clear()
                for(i in 0 until holder.gallery.childCount){
                    val target=(holder.gallery.getChildAt(i) as? ViewGroup)?.getChildAt(0) as? ImageView
                    if(target!=null)Glide.with(applicationContext).clear(target)
                }
            }
            holder.itemView.apply{animate().cancel();alpha=1f;rotationY=0f;translationX=0f;translationY=0f;scaleX=1f;scaleY=1f}
        }
    }
    private fun readPost(post:JSONObject){
        if(chosen.isNotEmpty()){selectPost(post);return}
        if(detail!=null)return
        val panel=line(true).apply{
            surface()
            val inset=dp(maxOf(16,(resources.configuration.screenWidthDp-760)/2));setPadding(inset,0,inset,0)
            isClickable=true
        }
        panel.addView(action("back to "+feedLayout.title){closeDetail()}.apply{
            gravity=Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dp(14),0,dp(10),0)
        },full,wrap)
        detailPost=post
        if(restoreDetail.isEmpty())keepUnread=false
        val controls=CommandRow(this)
        val bookmark=action(if(post.optBoolean("saved"))"saved" else "save"){}
        bookmark.setOnClickListener{
            val value=!post.optBoolean("saved")
            fun showSaved(saved:Boolean){
                bookmark.text=if(saved)"saved" else "save"
                controls.requestLayout()
            }
            changeFlag(post,"saved",value){showSaved(!value)}
            showSaved(value)
        }
        val unread=action(if(keepUnread)"keep read" else "mark unread"){}
        unread.setOnClickListener{
            keepUnread=!keepUnread
            unread.text=if(keepUnread)"keep read" else "mark unread"
            controls.requestLayout()
            changeFlag(post,"read",!keepUnread){
                keepUnread=!post.optBoolean("read")
                unread.text=if(keepUnread)"keep read" else "mark unread"
                controls.requestLayout()
            }
            Toast.makeText(this,if(keepUnread)"Marked unread" else "Marked read",Toast.LENGTH_SHORT).show()
        }
        controls.addView(bookmark);controls.addView(unread);controls.addView(action("share"){share(post)})
        panel.addView(controls,full,wrap)
        val card=Card(line(true))
        card.bind(post)
        card.headline.maxLines=Int.MAX_VALUE
        card.headline.textSize=look.size.sp+if(look.fluent)6f else 10f
        card.headline.typeface=Typeface.create(if(look.fluent)"sans-serif-medium" else "sans-serif-light",0)
        card.copy.setTextColor(if(look.fluent)0xfff3f3f3.toInt() else Color.WHITE)
        card.copy.maxLines=Int.MAX_VALUE
        card.copy.textSize=look.size.sp+2f
        card.copy.setLineSpacing(dp(2).toFloat(),1.13f)
        for(v in listOf(card.box,card.author,card.copy))v.setOnLongClickListener(null)
        card.author.setOnClickListener{openProfile(post.accountId())}
        card.copy.setOnClickListener(null)
        card.copy.setTextIsSelectable(true)
        val scroll=ScrollView(this)
        scroll.addView(card.box,full,wrap)
        panel.addView(scroll,LinearLayout.LayoutParams(full,0,1f))
        androidx.core.view.ViewCompat.setAccessibilityPaneTitle(panel,post.accountName())
        detail=panel;detailId=post.readerKey()
        root.addView(panel,full,full);turn(panel)
    }
    private fun closeDetail(){
        val panel=detail?:return
        detail=null;detailId=""
        detailPost?.let{changeFlag(it,"read",!keepUnread,false)}
        detailPost=null;keepUnread=false
        // Rebinding the grid mid-turn steals the frame in which it becomes visible.
        leave(panel){if(detail==null && overlay==null)reload(false)}
    }
    private fun requestDownload(media:JSONObject,index:Int){
        val spec=try{Core.call("download","media" to media,"index" to index,"quality" to listOf("source","medium","large","orig")[look.quality])}
        catch(e:Exception){
            Toast.makeText(this,e.message?:"Unable to download",Toast.LENGTH_LONG).show()
            return
        }
        if(Build.VERSION.SDK_INT<29 && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            pendingFile=spec
            requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),40)
        }else enqueueFile(spec)
    }
    private fun enqueueFile(spec:JSONObject){
        val message=runCatching{
            check(Downloads.start(this,spec)>0)
            "Queued in Downloads/Zwielicht"
        }.getOrElse{"Could not start download. Check storage and Download Manager."}
        Toast.makeText(this,message,Toast.LENGTH_LONG).show()
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code!=40)return
        val spec=pendingFile?:return
        pendingFile=null
        if(results.firstOrNull()==android.content.pm.PackageManager.PERMISSION_GRANTED)enqueueFile(spec)
        else Toast.makeText(this,"Download cancelled. Storage permission is required on this Android version.",Toast.LENGTH_LONG).show()
    }

    internal fun showOffline(){MediaLibrary.gallery(this){files,index->viewMedia(files,index,"","offline-gallery")}}
    private fun viewMedia(initialFiles:List<JSONObject>,start:Int,initialLink:String,id:String,origin:View?=null){
        var files=initialFiles
        var link=initialLink
        val sequence=if(id=="offline-gallery")emptyList() else rows.filter{(it.optJSONArray("media")?.length()?:0)>0}
        var cursor=sequence.indexOfFirst{it.readerKey()==id}
        if(overlay!=null || start !in files.indices)return
        viewerPost=if(detail==null)rows.firstOrNull{it.readerKey()==id} else null
        viewingId=id
        val restored=restoreImmersive
        restoreImmersive=null
        var position=start
        val page=line(true).apply{setBackgroundColor(Color.BLACK);isClickable=true}
        val stage=MediaStage(this)
        activeStage=stage
        val count=label("",16)
        var strip:Filmstrip?=null
        val prev=action("previous"){}
        val next=action("next"){}
        val download=action("download"){requestDownload(files[position],position)}
        val zoom=action("zoom"){stage.photo?.toggle()}
        val hd=action("HD"){
            val photo=stage.photo?:return@action
            val m=files[position]
            val src=m.cover()
            val best=runCatching{Core.call("download","media" to m,"quality" to "orig").getString("url")}.getOrDefault(src)
            val loader=Glide.with(stage)
            val limit=if((getSystemService(ActivityManager::class.java)).isLowRamDevice)2560 else 4096
            val fallback=loader.load(Offline.model(this@Reader,src)).override(limit).fitCenter().dontAnimate()
            loader.load(Offline.model(this@Reader,best)).override(limit).fitCenter().dontAnimate()
                .thumbnail(loader.load(Offline.model(this@Reader,src)).override(1440).fitCenter())
                .error(fallback).coverInto(photo)
            Toast.makeText(this,"Requesting full resolution",Toast.LENGTH_SHORT).show()
        }
        val videoTap=View(this).apply{
            contentDescription="Show controls"
            setOnClickListener{controls?.invoke(false)}
        }
        fun updatePlayerChrome(){
            val pv=stage.getChildAt(0) as? PlayerView ?: return
            pv.useController=!immersive
            if(immersive){
                pv.hideController()
                if(videoTap.parent==null)stage.addView(videoTap,full,full)
            }else{
                stage.removeView(videoTap)
                pv.showController()
            }
        }
        fun show(index:Int,initial:Boolean=false){
            if(index !in files.indices || overlay!==page)return
            val direction=if(index>position)1 else -1
            position=index;currentIndex=index
            strip?.highlight(index)
            stage.hasPrevious=index>0;stage.hasNext=index<files.lastIndex
            prev.isEnabled=stage.hasPrevious;prev.alpha=if(prev.isEnabled)1f else .35f
            next.isEnabled=stage.hasNext;next.alpha=if(next.isEnabled)1f else .35f
            stage.animate().cancel()
            stage.photo?.let{Glide.with(stage).clear(it)}
            stage.photo=null
            (stage.getChildAt(0) as? PlayerView)?.player=null
            checkpoint();player?.release();player=null;wasPlaying=false;stage.removeAllViews()
            val m=files[index]
            val kind=m.optString("type")
            stage.video=kind=="video"
            fun failed(){
                if(overlay!==page || position!=index)return
                val retry=action("Retry"){
                    if(position==index && overlay===page)show(index)
                }
                retry.contentDescription="Media unavailable. Retry loading attachment ${index+1}"
                retry.accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
                stage.addView(retry,FrameLayout.LayoutParams(wrap,wrap,Gravity.CENTER))
            }
            val local=m.optString("url").startsWith("file:")
            download.visibility=if(local)View.GONE else View.VISIBLE
            hd.visibility=if(!local && kind=="image")View.VISIBLE else View.GONE
            zoom.visibility=if(stage.video)View.GONE else View.VISIBLE
            download.text=if(kind=="video-thumbnail")"save preview" else "download"
            val who=sequence.getOrNull(cursor)?.accountHandle().orEmpty()
            count.text="${index+1} / ${files.size}  $who"
            count.contentDescription="Attachment "+(index+1)+" of "+files.size+"  "+who
            count.maxLines=1;count.ellipsize=TextUtils.TruncateAt.END
            if(stage.video){
                val pv=layoutInflater.inflate(R.layout.gallery_video,stage,false) as PlayerView
                pv.styleControls(look)
                pv.beginLoading()
                stage.addView(pv,full,full)
                val ex=BrowsingCache.player(this,Offline.model(this,m.getString("url")))
                player=ex;pv.player=ex
                val progress=pv.findViewById<View>(androidx.media3.ui.R.id.exo_progress)
                (progress as? androidx.media3.ui.DefaultTimeBar)?.apply{
                    setPlayedColor(accent);setScrubberColor(accent)
                }
                ex.addListener(object:Player.Listener{
                    override fun onRenderedFirstFrame(){
                        if(player!==ex)return
                        val reveal=(pv.foreground as? LoadingSheen)?.started==true
                        pv.endLoading(false)
                        if(reveal)pv.videoSurfaceView?.revealMedia(look)
                    }
                    override fun onPlayerError(error:PlaybackException){
                        pv.endLoading(false)
                        if(player===ex)failed()
                    }
                })
                videoUrl=m.getString("url")
                ex.setMediaItem(MediaItem.fromUri(Offline.model(this@Reader,videoUrl)))
                val offset=if(initial && resumeMs>0)resumeMs else Playback.read(this,videoUrl)
                if(offset>0)ex.seekTo(offset)
                val startPlaying=if(initial && restored!=null)resumePlaying else look.autoplay
                ex.playWhenReady=foreground && startPlaying
                wasPlaying=!foreground && startPlaying
                if(!ex.playWhenReady && immersive)controls?.invoke(false)
                updatePlayerChrome()
                ex.prepare()
            }else{
                val image=ZoomPhoto(this)
                stage.photo=image
                image.setOnClickListener{
                    if(overlay===page && stage.photo===image)controls?.invoke(!immersive)
                }
                image.contentDescription="Image ${index+1} of ${files.size}. Pinch or double tap to zoom."
                stage.addView(image,full,full)
                val loader=Glide.with(stage)
                val preview=loader.load(Offline.model(this@Reader,m.cover())).override(dp(240)).fitCenter()
                val shared=if(initial && origin?.tag==id)((origin as? ViewGroup)?.getChildAt(0) as? ImageView)?.drawable else null
                val edge=maxOf(resources.displayMetrics.widthPixels,resources.displayMetrics.heightPixels).coerceIn(1280,2048)
                val large=loader.load(Offline.model(this@Reader,m.cover())).override(edge).fitCenter().dontAnimate()
                if(shared!=null)large.placeholder(shared.constantState?.newDrawable()?.mutate()) else large.thumbnail(preview)
                large
                    .error(getDrawable(android.R.drawable.ic_menu_report_image)).coverInto(image,onFailure={
                        image.post{if(stage.photo===image)failed()}
                    })
            }
            resumeMs=0;resumePlaying=true
            if(!initial){
                stage.translationX=direction*dp(60).toFloat();stage.alpha=0f
                stage.settle()
            }
        }
        stage.page={step->show(position+step)}
        stage.fade={opacity->page.alpha=opacity}
        stage.dismiss={closeMedia()}
        val tools=line().apply{setPadding(dp(6),dp(4),dp(6),dp(4))}
        count.setPadding(dp(12),0,dp(4),0)
        tools.addView(action("close"){closeMedia()})
        tools.addView(count,LinearLayout.LayoutParams(0,wrap,1f))
        prev.setOnClickListener{show(position-1)}
        next.setOnClickListener{show(position+1)}
        tools.addView(prev);tools.addView(next)
        page.addView(tools,full,wrap);page.addView(stage,LinearLayout.LayoutParams(full,0,1f))
        fun filmstrip(){
            strip?.let{page.removeView(it)};strip=null
            prev.visibility=if(files.size>1)View.VISIBLE else View.GONE
            next.visibility=prev.visibility
            if(files.size>1){
                val film=Filmstrip(this,files){if(it!=position)show(it)}
                strip=film
                page.addView(film,2,LinearLayout.LayoutParams(full,dp(64)))
                if(immersive)film.visibility=View.GONE
            }
        }
        filmstrip()
        if(cursor>=0 && sequence.size>1)stage.vertical={step->
            val target=sequence.getOrNull(cursor+step)
            if(target==null){
                if(step<0)closeMedia() else stage.settle()
            }else{
                viewerPost?.let{changeFlag(it,"read",true,false)}
                cursor+=step
                viewingId=target.readerKey()
                viewerPost=if(viewingId==detailId)null else target
                files=target.getJSONArray("media").objects();link=target.optString("link")
                filmstrip();show(0)
                stage.animate().cancel()
                stage.translationX=0f;stage.translationY=step*stage.height*.35f
                stage.settle()
            }
        }
        val bottom=CommandRow(this)
        bottom.addView(action("full screen"){controls?.invoke(true)})
        bottom.addView(download);bottom.addView(hd);bottom.addView(zoom)
        if(id!="offline-gallery")bottom.addView(action("original ↗"){if(link.isNotEmpty())browse(link) else Toast.makeText(this,"No post link",Toast.LENGTH_SHORT).show()})
        page.addView(bottom,full,wrap)
        androidx.core.view.ViewCompat.setAccessibilityPaneTitle(page,"Media viewer")
        viewerLayer=page;overlay=page;root.addView(page,full,full)
        controls={hide->
            if(overlay===page && immersive!=hide){
                immersive=hide
                for(i in 0 until page.childCount){
                    val item=page.getChildAt(i)
                    if(item!==stage)item.visibility=if(hide)View.GONE else View.VISIBLE
                }
                val bars=WindowCompat.getInsetsController(window,root)
                if(hide){
                    bars.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    bars.hide(WindowInsetsCompat.Type.systemBars())
                }else{
                    bars.show(WindowInsetsCompat.Type.systemBars())
                    strip?.post{strip?.highlight(position)}
                }
                updatePlayerChrome()
            }
        }
        show(start,true)
        if(restored?:look.immersive){
            if(!stage.video || player?.playWhenReady==true)controls?.invoke(true)
        }
        // Use a center and uniform scale, never stretch a thumbnail to the viewport.
        fun target():FloatArray?{
            if(viewingId!=id || origin==null || !origin.isAttachedToWindow || origin.tag!=id || !origin.isShown ||
                position!=start || stage.width==0 || stage.height==0)return null
            val rect=Rect()
            if(!origin.getGlobalVisibleRect(rect) || rect.isEmpty)return null
            val loc=IntArray(2)
            stage.getLocationInWindow(loc)
            val dx=rect.exactCenterX()-loc[0]-stage.width/2f+stage.translationX
            val dy=rect.exactCenterY()-loc[1]-stage.height/2f+stage.translationY
            val source=((origin as? ViewGroup)?.getChildAt(0) as? ImageView)?.drawable
            val scale=if(source!=null && source.intrinsicWidth>0 && source.intrinsicHeight>0){
                val iw=source.intrinsicWidth.toFloat();val ih=source.intrinsicHeight.toFloat()
                (minOf(origin.width/iw,origin.height/ih)/minOf(stage.width/iw,stage.height/ih)).coerceIn(.04f,1f)
            }else minOf(rect.width().toFloat()/stage.width,rect.height().toFloat()/stage.height).coerceIn(.08f,1f)
            return floatArrayOf(dx,dy,scale)
        }
        if(look.reduced){
            exitViewer={
                stage.photo?.let{Glide.with(applicationContext).clear(it)}
                root.removeView(page)
            }
            return
        }
        page.alpha=0f
        stage.viewTreeObserver.addOnPreDrawListener(object:ViewTreeObserver.OnPreDrawListener{
            override fun onPreDraw():Boolean{
                stage.viewTreeObserver.removeOnPreDrawListener(this)
                if(overlay!==page)return true
                val from=target()
                stage.translationX=from?.get(0)?:0f
                stage.translationY=from?.get(1)?:dp(24).toFloat()
                stage.scaleX=from?.get(2)?:.94f;stage.scaleY=stage.scaleX
                stage.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                    .setDuration(295).setInterpolator(DecelerateInterpolator(1.8f)).start()
                page.animate().alpha(1f).setDuration(165).start()
                return true
            }
        })
        exitViewer={
            stage.animate().cancel();page.animate().cancel()
            val dest=target()
            val y=dest?.get(1)?:if(stage.translationY<0)-stage.height*.45f else stage.height*.45f
            val shrink=dest?.get(2)?:.86f
            stage.animate().translationX(dest?.get(0)?:0f).translationY(y)
                .scaleX(shrink).scaleY(shrink).setDuration(205).start()
            page.animate().alpha(0f).setDuration(205).withEndAction{
                stage.photo?.let{if(!isDestroyed)Glide.with(applicationContext).clear(it)}
                root.removeView(page)
            }.start()
        }
    }
    private fun closeMedia(){
        if(immersive)controls?.invoke(false)
        controls=null
        (activeStage?.getChildAt(0) as? PlayerView)?.player=null
        checkpoint();player?.release();player=null;wasPlaying=false
        exitViewer?.invoke();exitViewer=null
        activeStage=null;overlay=null;viewingId=""
        viewerPost?.let{changeFlag(it,"read",true)}
        viewerPost=null
    }
    // Leave back-to-home and task navigation to Android at the feed root.
    private var unregisterBack:(()->Unit)?=null
    private fun updateBackCallback(){
        if(Build.VERSION.SDK_INT<33)return
        val intercept=foreground && (root.childCount>1 || chosen.isNotEmpty())
        if(!intercept){
            unregisterBack?.invoke()
            unregisterBack=null
        }else if(unregisterBack==null){
            val dispatcher=onBackInvokedDispatcher
            val callback=android.window.OnBackInvokedCallback{handleBack()}
            dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,callback)
            unregisterBack={dispatcher.unregisterOnBackInvokedCallback(callback)}
        }
    }
    @Deprecated("Legacy Android back dispatch")
    override fun onBackPressed(){
        @Suppress("DEPRECATION")
        if(!handleBack())super.onBackPressed()
    }
    internal fun handleBack():Boolean{
        val photo=activeStage?.photo
        when{
            photo?.enlarged==true->photo.reset()
            immersive->controls?.invoke(false)
            overlay!=null->closeMedia()
            profile!=null->closeProfile()
            storage!=null->closeStorage()
            feedsPanel!=null->closeFeeds()
            settings!=null->closeSettings()
            detail!=null->closeDetail()
            chosen.isNotEmpty()->endSelection()
            else->return false
        }
        return true
    }
    override fun onResume(){
        super.onResume();foreground=true;saving=Schedule.saver(this)
        if(wasPlaying && player?.playbackState!=Player.STATE_ENDED)player?.play()
        wasPlaying=false
        val filter=IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        if(Build.VERSION.SDK_INT>=33)registerReceiver(power,filter,Context.RECEIVER_NOT_EXPORTED) else registerReceiver(power,filter)
        updateLayers()
    }
    override fun onPause(){
        foreground=false;unregisterReceiver(power);updateLayers();checkpoint()
        wasPlaying=player?.playWhenReady==true && player?.playbackState!=Player.STATE_ENDED
        player?.pause()
        Backup.capture(this)
        super.onPause()
    }
    override fun onTrimMemory(level:Int){
        super.onTrimMemory(level)
        // Android 14 stopped delivering the running-memory trim levels.
        @Suppress("DEPRECATION")
        val critical=Build.VERSION.SDK_INT<34 && level==ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        if(level>=ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN || critical){
            VideoCovers.trim()
            if(::feed.isInitialized)feed.recycledViewPool.clear()
        }
    }
    override fun onDestroy(){requestId++;peek=null;previews.stop();prefs().unregisterOnSharedPreferenceChangeListener(alertListener);velocity?.recycle();velocity=null;player?.release();networkIo.shutdown();io.shutdown();super.onDestroy()}
}
