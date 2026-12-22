package org.lichtkreis.rss

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.text.InputFilter
import android.text.TextUtils
import android.view.Gravity
import android.view.DragEvent
import android.content.ClipData
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.text.DateFormat
import java.util.Date

internal class FeedPanel(
    context:Context,done:()->Unit,importFile:()->Unit,exportFile:()->Unit,
    private val sync:(String?)->Unit,private val changed:(String?)->Unit,
    private val openFolder:(String?)->Unit
):LinearLayout(context){
    var openChannel:(String)->Unit={}
    private val color=Metro.load(context).accent
    private val dim=0xffb3b9c0.toInt()
    private val warning=0xffff977e.toInt()
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun row(vertical:Boolean=false)=LinearLayout(context).apply{
        orientation=if(vertical)VERTICAL else HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun label(value:String,size:Int,ink:Int=Color.WHITE)=TextView(context).apply{
        text=value;textSize=size.toFloat();setTextColor(ink);metroType()
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun button(name:String,block:()->Unit)=label(name,16,color).apply{
        command(name.ifBlank{"schedule"});setOnClickListener{block()}
    }
    private fun input(hintText:String,initial:String,limit:Int=180)=EditText(context).apply{
        hint=context.uiTitle(hintText);setSingleLine();filters=arrayOf(InputFilter.LengthFilter(limit));setText(initial)
    }
    private fun toast(s:String)=Toast.makeText(context,s,Toast.LENGTH_LONG).show()
    private val schedule=button(""){syncOptions()}
    private val summary=label("",14,dim).apply{chrome()}
    private val issueButton=button("issues"){issuesOnly=!issuesOnly;refresh()}
    private val syncButton=button("sync"){sync(null)}
    private var issuesOnly=false
    private val stamp=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT)
    private fun time(t:Long)=if(t==0L)"never" else stamp.format(Date(t))
    private data class Item(val name:String,val feed:Subscription?,val info:String="",val error:Boolean=false,val path:String?=null,val channel:Publication?=null)
    private var styles=Subscriptions.groups(context)
    private val rows=mutableListOf<Item>()
    private var channels=Publications.archive
    fun bindDirectory(entries:List<Publication>){
        if(channels!=entries){channels=entries;refresh()}
    }
    private val adapter=object:BaseAdapter(){
        override fun getCount()=rows.size
        override fun getItem(position:Int)=rows[position]
        override fun getItemId(position:Int)=position.toLong()
        override fun getView(position:Int,recycled:View?,parent:ViewGroup):View{
            val item=rows[position]
            val cell=recycled as? DirectoryRow?:DirectoryRow(context)
            val folder=item.feed==null && item.channel==null
            val pub=item.channel
            val path=item.path?:item.feed?.folder.orEmpty()
            val group=path.ifBlank{"Ungrouped"}
            val style=styles.optJSONObject(path)
            val ink=style?.optInt("color",color)?:color
            val icon=when{
                folder->style?.optString("icon")?:"folders"
                item.feed?.url==ARCHIVE->"archive settings"
                item.feed?.pinned==true->"pin"
                else->"feeds"
            }
            val next=rows.getOrNull(position+1)
            val caption=when{
                folder->"Open group $group"
                pub!=null->"Open channel "+pub.name+", "+pub.count+(if(pub.count==1)" post" else " posts")+", in $group"
                else->item.name+". "+item.info+". In $group. Hold to drag."
            }
            cell.bind(item.name,icon,ink,folder,!folder,next?.channel==null && next?.feed==null,
                pub,item.info,item.error,description=caption)
            return cell
        }
    }
    val list=ListView(context)
    init{
        orientation=VERTICAL;isClickable=true
        surface();val side=dp(maxOf(16,(resources.configuration.screenWidthDp-740)/2));setPadding(side,dp(6),side,0)
        val head=row()
        head.addView(label(if(Metro.load(context).fluent)"Zwielicht RSS" else "ZWIELICHT RSS",14,color).apply{wordmark(Metro.load(context).fluent);isSingleLine=true;ellipsize=TextUtils.TruncateAt.END},LayoutParams(0,-2,1f))
        head.addView(button("done",done))
        addView(head,-1,-2)
        val title=row()
        title.addView(label(context.uiTitle("feeds"),if(Metro.load(context).fluent)36 else 44),LayoutParams(0,-2,1f))
        title.addView(schedule);addView(title,-1,-2)
        val commands=CommandRow(context)
        commands.addView(button("add"){edit(null)})
        commands.addView(button("import",importFile));commands.addView(button("export",exportFile))
        commands.addView(syncButton)
        val diagnostics=button("diagnostics"){diagnostics()}
        if(resources.configuration.screenWidthDp<365*resources.configuration.fontScale)diagnostics.command("diagnostics",true)
        head.addView(diagnostics,head.childCount-1)
        addView(commands,-1,-2)
        val line=row()
        line.addView(summary,LayoutParams(0,-2,1f))
        line.addView(button("groups"){manageFolders()}.apply{
            if(resources.configuration.screenWidthDp<340*resources.configuration.fontScale)command("groups",true)
        })
        line.addView(issueButton)
        addView(line,-1,-2)
        list.adapter=adapter;list.divider=android.graphics.drawable.ColorDrawable(Color.TRANSPARENT);list.dividerHeight=dp(5)
        list.setOnItemClickListener{_,_,i,_->
            val item=rows[i]
            if(item.channel!=null)openChannel(item.channel.key) else if(item.feed!=null)edit(item.feed) else openFolder(item.path)
        }
        list.setOnItemLongClickListener{_,view,i,_->
            val row=rows[i]
            val sub=row.feed
            if(row.channel!=null)false else if(sub==null){groupEditor(row.path.orEmpty());true}
            else if(issuesOnly)false
            else view.startDragAndDrop(ClipData.newPlainText("Move feed",sub.label),View.DragShadowBuilder(view),sub,0)
        }
        list.setOnDragListener{_,event->
            val source=event.localState as? Subscription?:return@setOnDragListener false
            val pos=list.pointToPosition(event.x.toInt(),event.y.toInt())
            val child=list.getChildAt(pos-list.firstVisiblePosition)
            when(event.action){
                DragEvent.ACTION_DRAG_LOCATION->{
                    for(i in 0 until list.childCount)list.getChildAt(i).alpha=if(list.getChildAt(i)===child).52f else 1f
                    if(event.y<dp(42))list.smoothScrollBy(-dp(60),140)
                    if(event.y>list.height-dp(42))list.smoothScrollBy(dp(60),140)
                }
                DragEvent.ACTION_DROP->{
                    val target=rows.getOrNull(pos)?:return@setOnDragListener false
                    Subscriptions.drop(context,source.url,target.feed?.folder?:target.path.orEmpty(),
                        target.feed?.url,child!=null && event.y>child.top+child.height/2)
                    refresh();changed(null)
                }
                DragEvent.ACTION_DRAG_EXITED,DragEvent.ACTION_DRAG_ENDED->for(i in 0 until list.childCount)list.getChildAt(i).alpha=1f
            }
            true
        }
        addView(list,LayoutParams(-1,0,1f))
        refresh()
    }
    fun syncing(active:Boolean,queued:Boolean=false){
        syncButton.text=when{queued->"queued"; active->"sync again"; else->"sync"}
        syncButton.isEnabled=!queued
        syncButton.alpha=if(queued).66f else 1f
    }
    fun refresh(){
        schedule.text="sync · "+Subscriptions.schedules[Subscriptions.interval(context)]+" ▾"
        if(resources.configuration.screenWidthDp<310*resources.configuration.fontScale){
            schedule.command("schedule",true)
            schedule.contentDescription=context.uiTitle(schedule.text.toString())
            schedule.tooltipText=schedule.contentDescription
        }
        val feeds=Subscriptions.all(context)
        styles=Subscriptions.groups(context)
        var problems=0
        rows.clear()
        for(sub in feeds){
            val h=Subscriptions.health(context,sub.url)
            val error=h.optString("error")
            if(error.isNotEmpty())problems++ else if(issuesOnly)continue
            val title=sub.title.ifBlank{if(sub.url==ARCHIVE)"Archive settings" else h.optString("title").ifBlank{sub.label}}
            val alert=if(sub.alerts)"alerts on" else "muted"
            val status=when{
                error.isNotBlank()->"Failed · "+error
                !h.has("ok")->"Not checked yet"
                else->"${h.optInt("count")} posts · "+time(h.getLong("ok"))
            }
            val frequency=when(sub.period){-2->"adaptive";-1->"default";else->Subscriptions.schedules[sub.period]}
            rows.add(Item(title,sub,"$status\n$alert   ·   $frequency   ·   ${UriHost(sub.url)}",error.isNotEmpty()))
        }
        val sections=rows.groupBy{it.feed!!.folder}
        rows.clear()
        val paths=sections.keys.toMutableSet()
        if(!issuesOnly)paths.addAll(styles.keys().asSequence())
        for(path in paths.sortedWith(compareBy({it!=ARCHIVE_GROUP},{it.lowercase()}))){
            rows.add(Item(path.ifBlank{"Ungrouped"}+"  ›",null,path=path))
            for(row in sections[path].orEmpty()){
                if(!issuesOnly && row.feed?.url==ARCHIVE){
                    for(pub in channels)rows.add(Item(pub.name,null,path=path,channel=pub))
                }
                rows.add(row)
            }
        }
        issueButton.text=if(issuesOnly)"show all" else "issues · $problems"
        val compact=resources.configuration.screenWidthDp<340*resources.configuration.fontScale
        issueButton.command(if(issuesOnly)"list" else "issues",compact)
        issueButton.contentDescription=if(issuesOnly)"Show all feeds" else "Show feeds with issues, $problems"
        if(compact)issueButton.tooltipText=issueButton.contentDescription
        summary.text=when{
            feeds.isEmpty()->"Add or import feeds"
            issuesOnly && problems==0->"No issues"
            feeds.size==1 && feeds.first().url==ARCHIVE->"1 subscription\n"+channels.size+if(channels.size==1)" channel" else " channels"
            feeds.size==1->"1 subscription"
            else->"${feeds.size} subscriptions"
        }
        adapter.notifyDataSetChanged()
    }
    private fun UriHost(s:String)=android.net.Uri.parse(s).host.orEmpty()
    private fun folderBox(value:String):AutoCompleteTextView{
        val choices=Subscriptions.folders(context)
        return AutoCompleteTextView(context).apply{
            setSingleLine();hint="Folder or Parent / Child"
            setAdapter(ArrayAdapter(context,android.R.layout.simple_dropdown_item_1line,choices))
            setText(value,false)
            setOnClickListener{if(choices.isNotEmpty())showDropDown()}
        }
    }
    private fun form()=row(true).apply{setPadding(dp(18),0,dp(18),dp(12))}
    private fun edit(sub:Subscription?){
        val body=form()
        val url=input("https://…",sub?.url.orEmpty(),8192)
        val name=input("Display name (optional)",sub?.title.orEmpty())
        val folder=folderBox(sub?.folder.orEmpty())
        val alerts=CheckBox(context).apply{text="Notify me about new posts";isChecked=sub?.alerts?:true}
        if(sub==null){
            url.hint="HTTPS feed or website"
            body.addView(url,-1,-2)
            lateinit var action:TextView
            action=button("discover"){
                val raw=url.text.toString().trim()
                if(raw.isBlank()){url.error="Enter a website first";return@button}
                val site=runCatching{Core.call("feedUrl","url" to if("://" in raw)raw else "https://$raw").getString("url")}
                    .getOrElse{url.error=it.message;return@button}
                action.isEnabled=false;action.text="looking for feeds…"
                Thread{
                    val result=runCatching{Core.discover(site)}
                    android.os.Handler(android.os.Looper.getMainLooper()).post{
                        if(!action.isAttachedToWindow)return@post
                        action.isEnabled=true;action.text="discover"
                        val items=result.getOrElse{url.error=it.message;return@post}
                        if(items.isEmpty()){url.error="No advertised RSS or Atom links. Enter a feed URL directly.";return@post}
                        ActionDialog(context).setTitle("choose a feed").setItems(items.map{
                            it.optString("title").ifBlank{"RSS / Atom"}+"\n"+it.getString("url").substringBefore('?')
                        }.toTypedArray()){_,i->
                            val feed=items[i]
                            url.setText(feed.getString("url"))
                            if(name.text.isBlank() && feed.optString("title")!="Direct feed")name.setText(feed.optString("title"))
                        }.show()
                    }
                }.start()
            }
            body.addView(action)
            if(ARCHIVE !in context.sources())body.addView(button("use Licht Kreis archive"){url.setText(ARCHIVE)})
        }else{
            body.addView(label(sub.address,14,dim).apply{setTextIsSelectable(true)},-1,-2)
        }
        body.addView(name,-1,-2);body.addView(folder,-1,-2);body.addView(alerts,-1,-2)
        val pin=CheckBox(context).apply{text="Pin in group and channel menu";isChecked=sub?.pinned==true}
        body.addView(pin)
        val period=selection(body,"Background schedule",Schedule.feeds.values.toList(),Schedule.feeds.keys.indexOf(sub?.period?:-1))
        body.addView(label("Adaptive follows recent publishing gaps. Off skips scheduled checks. Manual sync remains available.",13,dim))
        val dialog=ActionDialog(context).setTitle(if(sub==null)"add feed" else "feed settings")
            .setView(ScrollView(context).apply{addView(body,-1,-2)})
            .setPositiveButton("save",null).setNegativeButton("cancel",null).create()
        if(sub!=null){
            val health=Subscriptions.health(context,sub.url)
            val err=health.optString("error")
            body.addView(label(context.uiTitle("feed health"),25,color).apply{setPadding(0,dp(12),0,dp(6))})
            val minutes=Schedule.minutes(context,sub,health)
            val details=listOf("Current interval · "+(if(minutes==0)"paused" else "$minutes min"),
                "Last check · "+time(health.optLong("attempt")),
                "Last success · "+time(health.optLong("ok")),
                "Cached posts · "+(if(health.has("count"))health.optInt("count").toString() else "unknown"))
            body.addView(label(details.joinToString("\n"),15,dim),-1,-2)
            if(err.isNotEmpty())body.addView(label(err,15,warning),-1,-2)
            body.addView(button("sync this feed"){dialog.dismiss();sync(sub.url)})
            body.addView(button("remove feed"){
                ActionDialog(context).setTitle("Remove ${sub.label}?")
                    .setMessage("This removes the feed cache. Saved posts stay in your library.")
                    .setNegativeButton("cancel",null).setPositiveButton("remove"){_,_->
                        Subscriptions.remove(context,sub.url);dialog.dismiss();refresh();changed(sub.url)
                    }.show()
            })
        }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val address=sub?.url?:runCatching{Core.call("feedUrl","url" to url.text.toString()).getString("url")}
                .getOrElse{url.error=it.message;return@setOnClickListener}
            if(sub==null && address in context.sources()){url.error="Already subscribed";return@setOnClickListener}
            val path=Subscriptions.normalize(folder.text.toString()).ifBlank{if(sub==null && address==ARCHIVE)ARCHIVE_GROUP else ""}
            if(!Subscriptions.valid(path)){folder.error="Folder path is too long";return@setOnClickListener}
            val item=Subscription(address,name.text.toString().trim(),path,alerts.isChecked,Schedule.feeds.keys.elementAt(period.selectedItemPosition),pin.isChecked,sub?.rank?:Int.MAX_VALUE)
            Subscriptions.save(context,listOf(item));dialog.dismiss();refresh();changed(null)
            if(sub==null)sync(address)
        }
    }
    private fun manageFolders(){
        val paths=Subscriptions.folders(context)
        ActionDialog(context).setTitle("groups").setItems((listOf("new group")+paths).toTypedArray()){_,i->
            groupEditor(paths.getOrNull(i-1).orEmpty())
        }.show()
    }
    private fun groupEditor(path:String){
        val body=form()
        val entry=input("Group or Parent / Child",path,1024)
        body.addView(entry,-1,-2)
        val style=styles.optJSONObject(path)
        val icons=Subscriptions.icons
        var icon=style?.optString("icon")?:"folders"
        var ink=style?.optInt("color",color)?:color
        fun grid(names:List<String>,palette:Boolean){
            val buttons=mutableListOf<TextView>()
            fun redraw(){
                buttons.forEachIndexed{i,b->
                    val paint=if(palette)Metro.palette[i].second else ink
                    val active=if(palette)paint==ink else names[i]==icon
                    b.acrylic(Metro.load(context),palette || active,tone=paint,swatch=palette)
                    b.symbol(if(palette)"done" else names[i],if(active)Color.BLACK else paint,20,true)
                    if(palette && !active)b.setCompoundDrawables(null,null,null,null)
                }
            }
            val cols=if(palette)4 else 5
            names.chunked(cols).forEach{group->
                val line=row()
                for(name in group){
                    val i=buttons.size
                    val b=label("",1).apply{
                        contentDescription=name;gravity=Gravity.CENTER;tooltipText=name
                        setOnClickListener{if(palette)ink=Metro.palette[i].second else icon=name;redraw()}
                    }
                    buttons.add(b);line.addView(b,LayoutParams(0,dp(46),1f).apply{setMargins(3,3,3,3)})
                }
                body.addView(line,-1,-2)
            }
            redraw()
        }
        body.addView(label("Icon",16,color));grid(icons,false)
        body.addView(label("Color",16,color));grid(Metro.palette.map{it.first},true)
        body.addView(label("Hold a feed to drag it onto a group or between feeds. Pinned feeds stay first.",14,dim))
        val builder=ActionDialog(context).setTitle(if(path.isEmpty())"new group" else "edit group")
            .setView(ScrollView(context).apply{addView(body)}).setNegativeButton("cancel",null).setPositiveButton("save",null)
        if(path.isNotEmpty())builder.setNeutralButton("remove"){_,_->
            ActionDialog(context).setMessage("Remove this group? Feeds and subgroups will move to the root.")
                .setNegativeButton("cancel",null).setPositiveButton("remove"){_,_->Subscriptions.move(context,path,"");refresh();changed(null)}.show()
        }
        val dialog=builder.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val next=Subscriptions.normalize(entry.text.toString())
            if(next.isBlank() || !Subscriptions.valid(next)){entry.error="Enter a valid group name";return@setOnClickListener}
            if(next!=path && next in Subscriptions.folders(context)){entry.error="Group already exists";return@setOnClickListener}
            if(path.isNotEmpty() && path!=next)try{Subscriptions.move(context,path,next)}
            catch(_:IllegalArgumentException){entry.error="Group path is too long";return@setOnClickListener}
            Subscriptions.decorate(context,next,icon,ink);dialog.dismiss();refresh();changed(null)
        }
    }
    private fun selection(body:LinearLayout,name:String,options:List<String>,initial:Int):Spinner{
        body.addView(label(context.uiTitle(name),15,color).apply{setPadding(0,dp(12),0,0)})
        return Spinner(context).apply{
            adapter=ArrayAdapter(context,android.R.layout.simple_spinner_dropdown_item,options.map{context.uiTitle(it)})
            setSelection(initial.coerceIn(options.indices));body.addView(this,-1,dp(48))
        }
    }
    private fun diagnostics(){
        val p=context.prefs()
        val body=form()
        val onPower=Schedule.charging(context)
        val active=if(onPower)"Charging" else "On battery"
        val reason=if(Subscriptions.interval(context)==0)"Schedule off" else Schedule.blocked(context)?:"Eligible"
        body.addView(label(reason,22,color))
        val network=context.getSystemService(android.net.ConnectivityManager::class.java)
        val connection=if(network.activeNetwork==null)"Offline" else if(network.isActiveNetworkMetered)"Metered" else "Unmetered"
        body.addView(label("$active  ·  $connection\nBattery Saver  ·  "+if(Schedule.saver(context))"On" else "Off",15,dim))
        body.addView(label("Last manual sync",17,color).apply{setPadding(0,dp(16),0,dp(4))})
        val clock=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.MEDIUM)
        fun exact(ms:Long)=if(ms==0L)"Never" else clock.format(Date(ms))
        val revision=p.getLong("manualArchiveTime",0)
        body.addView(label(exact(p.getLong("manualTime",0))+"\n"+p.getString("manualNote","No manual check recorded yet"),15))
        if(revision>0)body.addView(label("Archive published · "+exact(revision),14,dim))
        body.addView(label("Last background run",17,color).apply{setPadding(0,dp(16),0,dp(4))})
        body.addView(label(exact(p.getLong("jobTime",0))+"\n"+p.getString("jobNote","No run recorded yet"),15))
        body.addView(label("Earliest eligible times • Android may defer work",13,dim).apply{setPadding(0,dp(14),0,dp(4))})
        for(sub in Subscriptions.all(context)){
            val h=Subscriptions.health(context,sub.url)
            val period=Schedule.minutes(context,sub,h)
            val last=h.optLong("ok")
            val next=when{
                period==0->"Paused"
                Schedule.due(System.currentTimeMillis(),last,period)->"Due"
                else->time(last+60000L*period)
            }
            body.addView(label(sub.label,16,color).apply{setPadding(0,dp(13),0,0)})
            body.addView(label(if(period==0)next else "$next  ·  $period min",14))
            if(h.optString("error").isNotEmpty())body.addView(label(h.optString("error"),14,warning))
        }
        ActionDialog(context).setTitle("Sync diagnostics").setView(ScrollView(context).apply{addView(body)})
            .setPositiveButton("done",null).show()
    }
    private fun syncOptions(){
        val body=form()
        val p=context.prefs()
        val choices=Subscriptions.schedules
        val interval=Spinner(context)
        interval.adapter=ArrayAdapter(context,android.R.layout.simple_spinner_dropdown_item,choices.values.toList())
        interval.setSelection(choices.keys.indexOf(Subscriptions.interval(context)))
        body.addView(label("Background checks",17,color));body.addView(interval,-1,dp(52))
        val battery=selection(body,"On battery",Schedule.policies,Schedule.policy(context,false))
        val plugged=selection(body,"While charging",Schedule.policies,Schedule.policy(context,true))
        fun check(name:String,key:String,default:Boolean)=CheckBox(context).apply{
            text=name;isChecked=p.getBoolean(key,default);body.addView(this,-1,-2)
        }
        val wifi=check("Wi-Fi only","syncWifi",false)
        val metered=check("Allow metered connections","metered",true)
        val saver=check("Pause sync in Battery Saver","respectSaver",true)
        val open=CheckBox(context).apply{text="Sync on launch";isChecked=context.prefs().getBoolean("launchSync",true)}
        body.addView(open,-1,-2)
        body.addView(label("Off pauses all schedules. Power and network rules apply to automatic checks. Manual sync overrides them. Android may delay work.",14,dim),-1,-2)
        val fx=CheckBox(context).apply{
            text="Send status handles and IDs from added feeds to FxTwitter for extra media and counts"
            isChecked=context.prefs().getBoolean("fx",false)
        }
        body.addView(fx,-1,-2)
        ActionDialog(context).setTitle("synchronization").setView(ScrollView(context).apply{addView(body)})
            .setNegativeButton("cancel",null).setPositiveButton("save"){_,_->
                val was=context.prefs().getBoolean("fx",false)
                context.prefs().edit().putBoolean("launchSync",open.isChecked).putBoolean("fx",fx.isChecked)
                    .putInt("portable",battery.selectedItemPosition).putInt("plugged",plugged.selectedItemPosition)
                    .putBoolean("syncWifi",wifi.isChecked).putBoolean("metered",metered.isChecked)
                    .putBoolean("respectSaver",saver.isChecked).apply()
                Subscriptions.schedule(context,choices.keys.elementAt(interval.selectedItemPosition))
                refresh()
                if(was!=fx.isChecked)sync(null)
            }.show()
    }
}
