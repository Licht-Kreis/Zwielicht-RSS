package org.lichtkreis.rss

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.*
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.bumptech.glide.Glide
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.*

class MetroWidget:NewsWidget()
class FluentWidget:NewsWidget()

internal data class WidgetGrid(val columns:Int,val rows:Int,val lines:Int,val wide:Boolean,val compact:Boolean=false){
    val capacity get()=min(24,columns*rows)
    companion object{
        fun fit(width:Int,height:Int,scale:Float):WidgetGrid{
            val font=scale.coerceIn(1f,2f)
            val cols=((width-14)/(136*font)).toInt().coerceIn(1,4)
            val available=(height-20-26*font).coerceAtLeast(1f)
            val rows=(available/(23+55*font)).toInt().coerceIn(1,min(10,24/cols))
            val lines=((available/rows-23-15*font)/(15*font)).toInt().coerceIn(1,5)
            return WidgetGrid(cols,rows,lines,(width-14)/cols>=150*font,width<244*font)
        }
    }
}

open class NewsWidget:AppWidgetProvider(){
    override fun onUpdate(c:Context,manager:AppWidgetManager,ids:IntArray)=refreshAsync(c)
    override fun onAppWidgetOptionsChanged(c:Context,manager:AppWidgetManager,id:Int,options:Bundle)=refreshAsync(c)
    private fun refreshAsync(c:Context){
        enqueue(c,goAsync())
    }
    companion object{
        private val worker=Executors.newSingleThreadExecutor()
        // Fold and resize events can arrive faster than the cache lookup. Merge
        // pending refreshes, keeping a completion for every async broadcast.
        private var pending:MutableList<BroadcastReceiver.PendingResult>?=null
        fun refresh(c:Context)=enqueue(c,null)
        private fun enqueue(c:Context,job:BroadcastReceiver.PendingResult?){
            val app=c.applicationContext
            synchronized(worker){
                val tasks=pending
                if(tasks!=null){
                    if(job!=null)tasks.add(job)
                    return
                }
                val batch=mutableListOf<BroadcastReceiver.PendingResult>()
                if(job!=null)batch.add(job)
                pending=batch
                worker.execute{
                    synchronized(worker){pending=null}
                    try{update(app)}finally{batch.forEach{it.finish()}}
                }
            }
        }
        // Use public example headlines, never the user's subscribed sources, in the picker.
        fun previews(c:Context){
            if(Build.VERSION.SDK_INT<35)return
            val app=c.applicationContext
            worker.execute{
                val manager=AppWidgetManager.getInstance(app)?:return@execute
                for((fluent,type) in listOf(false to MetroWidget::class.java,true to FluentWidget::class.java)){
                    val key="widgetPreview19"+fluent
                    if(app.prefs().getBoolean(key,false))continue
                    runCatching{
                        if(manager.setWidgetPreview(ComponentName(app,type),AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
                            RemoteViews(app.packageName,if(fluent)R.layout.preview_fluent else R.layout.preview_metro)))
                            app.prefs().edit().putBoolean(key,true).apply()
                    }
                }
            }
        }
        @Suppress("DEPRECATION")
        internal fun layouts(b:Bundle,scale:Float):Map<SizeF,WidgetGrid>{
            val sizes=if(Build.VERSION.SDK_INT>=31)b.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES) else null
            val reported=sizes.orEmpty().filter{it.width>0 && it.height>0}.distinct().take(4)
            if(reported.isNotEmpty())return reported.associateWith{WidgetGrid.fit(it.width.toInt(),it.height.toInt(),scale)}
            fun dim(key:String,fallback:Int)=b.getInt(key).takeIf{it>0}?:fallback
            val w=dim(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,300)
            val h=dim(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,180)
            val portrait=SizeF(w.toFloat(),dim(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,h).toFloat())
            val landscape=SizeF(dim(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,w).toFloat(),h.toFloat())
            return listOf(portrait,landscape).associateWith{WidgetGrid.fit(it.width.toInt(),it.height.toInt(),scale)}
        }
        private fun update(c:Context){
            runCatching{
                val manager=AppWidgetManager.getInstance(c)?:return
                val widgets=listOf(false to MetroWidget::class.java,true to FluentWidget::class.java).flatMap{(style,provider)->
                    manager.getAppWidgetIds(ComponentName(c,provider)).map{id->
                        Triple(id,style,layouts(manager.getAppWidgetOptions(id),c.resources.configuration.fontScale))
                    }
                }
                val limit=widgets.maxOfOrNull{it.third.values.maxOf{grid->grid.capacity}}?:return
                val result=Store.timeline(c,"latest","",widget=true,widgetLimit=limit)
                val posts=result.getJSONArray("rows").objects()
                val unread=result.getInt("unread")
                val imageLimit=widgets.maxOf{widget->widget.third.values.maxOf{if(it.lines>=3)it.capacity else 0}}
                val thumbs=if(imageLimit==0)emptyMap() else cached(c,posts.take(imageLimit))
                for((id,style,grids) in widgets)runCatching{
                    val views=grids.mapValues{render(c,style,posts,unread,it.value,thumbs)}
                    val layout=when{
                        views.size==1->views.values.first()
                        Build.VERSION.SDK_INT>=31->RemoteViews(views)
                        else->RemoteViews(views.values.last(),views.values.first())
                    }
                    manager.updateAppWidget(id,layout)
                }.onFailure{android.util.Log.w("Zwielicht","Widget layout unavailable")}
            }.onFailure{android.util.Log.w("Zwielicht","Widget refresh unavailable")}
        }
        // Widgets do no network I/O. Copy small software thumbnails before releasing Glide's targets.
        private fun cached(c:Context,posts:List<JSONObject>):Map<String,Bitmap>{
            val output=mutableMapOf<String,Bitmap>()
            val end=SystemClock.elapsedRealtime()+750
            val loader=Glide.with(c)
            for(url in posts.map{it.optString("thumb")}.distinct().filter{it.isNotBlank()}){
                if(SystemClock.elapsedRealtime()>=end)break
                val request=loader.asBitmap().load(Offline.model(c,url)).onlyRetrieveFromCache(true)
                    .disallowHardwareConfig().centerCrop().submit(64,64)
                try{output[url]=request.get(90,TimeUnit.MILLISECONDS).copy(Bitmap.Config.ARGB_8888,false)}
                catch(_:Exception){ /* a missing image leaves room for more text */ }
                finally{loader.clear(request)}
            }
            return output
        }
        internal fun render(c:Context,fluent:Boolean,posts:List<JSONObject>,unread:Int=posts.count{!it.optBoolean("read")},
                            grid:WidgetGrid=WidgetGrid.fit(340,220,1f),thumbs:Map<String,Bitmap> = emptyMap()):RemoteViews{
            val views=RemoteViews(c.packageName,R.layout.news_widget)
            val accent=Metro.load(c).accent
            views.setInt(R.id.widget_body,"setBackgroundResource",if(fluent)R.drawable.widget_glass else R.drawable.widget_tile)
            views.setTextColor(R.id.widget_header,accent)
            views.setContentDescription(R.id.widget_header,"Zwielicht RSS, $unread unread")
            views.setTextViewText(R.id.widget_header,if(grid.compact)"$unread unread" else if(fluent)"Zwielicht RSS   ·   $unread unread" else "ZWIELICHT RSS   /   $unread unread")
            fun launch(post:JSONObject?):PendingIntent{
                val id=post?.optString("id").orEmpty()
                val origin=post?.optString("origin").orEmpty()
                val intent=Intent(c,Reader::class.java).setData(Uri.parse("zwielicht://widget/"+Uri.encode(origin+"|"+id)))
                    .putExtra("post",id).putExtra("origin",origin).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                return PendingIntent.getActivity(c,0,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            views.setOnClickPendingIntent(R.id.widget_body,launch(null))
            views.removeAllViews(R.id.widget_rows)
            val items=posts.take(grid.capacity).ifEmpty{listOf(JSONObject())}
            for(group in items.chunked(grid.columns)){
                val line=RemoteViews(c.packageName,R.layout.widget_row)
                line.removeAllViews(R.id.widget_line)
                for(post in group){
                    val card=RemoteViews(c.packageName,R.layout.widget_card)
                    val name=if(posts.isEmpty())"Your feeds" else post.accountName()
                    val read=post.optBoolean("read")
                    val words=post.optString("text").replace('\n',' ').trim().ifBlank{
                        if(posts.isEmpty())"Open the reader to check your feeds" else post.optString("kind").ifBlank{"Open post"}}
                    card.setInt(R.id.widget_card,"setBackgroundResource",if(fluent)R.drawable.card_fluent else R.drawable.card_metro)
                    card.setTextViewText(R.id.widget_source,name)
                    card.setTextColor(R.id.widget_source,if(read)0xffbac4d1.toInt() else accent)
                    val time=if(grid.wide && post.optLong("time")>0)post.published().substringAfter("  ").take(5) else ""
                    card.setTextViewText(R.id.widget_time,time)
                    card.setTextViewText(R.id.widget_first,words)
                    card.setTextColor(R.id.widget_first,if(read)0xffbfcbda.toInt() else Color.WHITE)
                    val thumb=thumbs[post.optString("thumb")]?.takeIf{grid.lines>=3}
                    card.setViewVisibility(R.id.widget_thumb,if(thumb==null)View.GONE else View.VISIBLE)
                    if(thumb!=null)card.setImageViewBitmap(R.id.widget_thumb,thumb)
                    card.setInt(R.id.widget_first,"setMaxLines",grid.lines)
                    card.setContentDescription(R.id.widget_card,listOf(if(read)"Read" else "Unread",name,time,words).joinToString(" "))
                    card.setOnClickPendingIntent(R.id.widget_card,launch(post))
                    line.addView(R.id.widget_line,card)
                }
                views.addView(R.id.widget_rows,line)
            }
            return views
        }
    }
}
