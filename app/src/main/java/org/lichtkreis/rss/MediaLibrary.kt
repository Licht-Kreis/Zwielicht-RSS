package org.lichtkreis.rss

import android.app.*
import android.content.*
import android.net.Uri
import android.os.*
import android.view.*
import android.widget.*
import com.bumptech.glide.Glide
import org.json.*
import java.io.File
import java.util.concurrent.Executors

internal object MediaLibrary{
    private val io=Executors.newSingleThreadExecutor()
    internal data class Job(val id:Long,val title:String,val url:String,val mime:String,val status:Int,val bytes:Long,val total:Long,val reason:Int){
        fun label():String=when(status){
            DownloadManager.STATUS_SUCCESSFUL->"Open"
            DownloadManager.STATUS_FAILED->"Retry · "+when(reason){
                DownloadManager.ERROR_INSUFFICIENT_SPACE->"Storage full"
                403,404,410->"Link unavailable"
                else->"Error $reason"
            }
            DownloadManager.STATUS_PAUSED->"Waiting · Tap to cancel"
            else->(if(total>0)"${bytes*100/total}%" else "Queued")+" · Tap to cancel"
        }
    }
    private fun jobs(dm:DownloadManager):List<Job>{
        val rows=mutableListOf<Job>()
        dm.query(DownloadManager.Query())?.use{cursor->
            fun value(name:String)=cursor.getLong(cursor.getColumnIndexOrThrow(name))
            fun text(name:String)=cursor.getString(cursor.getColumnIndexOrThrow(name)).orEmpty()
            while(cursor.moveToNext())rows+=Job(value(DownloadManager.COLUMN_ID),text(DownloadManager.COLUMN_TITLE),text(DownloadManager.COLUMN_URI),text(DownloadManager.COLUMN_MEDIA_TYPE),
                value(DownloadManager.COLUMN_STATUS).toInt(),value(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),value(DownloadManager.COLUMN_TOTAL_SIZE_BYTES),value(DownloadManager.COLUMN_REASON).toInt())
        }
        return rows.sortedByDescending{it.id}
    }
    fun downloads(a:Activity){
        val dm=a.getSystemService(DownloadManager::class.java)
        val list=ListView(a)
        val dialog=ActionDialog(a).setTitle("Downloads").setView(list)
            .setPositiveButton("Done",null).setNeutralButton("Files"){_,_->runCatching{a.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))}}.show()
        val handler=Handler(Looper.getMainLooper())
        var latest=emptyList<Job>()
        var generation=0
        fun tell(msg:String)=Toast.makeText(a,msg,Toast.LENGTH_LONG).show()
        val refresh=object:Runnable{
            override fun run(){
                if(!dialog.isShowing || a.isDestroyed)return
                val requested=++generation
                io.execute{
                    val items=runCatching{jobs(dm)}
                    handler.post{
                        if(!dialog.isShowing || a.isDestroyed || generation!=requested)return@post
                        val rows=items.getOrDefault(emptyList())
                        if(rows!=latest || list.adapter==null){
                            latest=rows
                            val labels=rows.map{it.title+"\n"+it.label()}.ifEmpty{listOf(if(items.isSuccess)"No downloads yet" else "Download Manager unavailable")}
                            val index=list.firstVisiblePosition
                            list.adapter=ArrayAdapter(a,android.R.layout.simple_list_item_1,labels)
                            list.setSelection(index)
                        }
                        if(rows.any{it.status in 1..4})handler.postDelayed(this,1500)
                    }
                }
            }
        }
        list.setOnItemClickListener{_,_,i,_->
            val job=latest.getOrNull(i)?:return@setOnItemClickListener
            when(job.status){
                DownloadManager.STATUS_SUCCESSFUL->runCatching{
                    val uri=dm.getUriForDownloadedFile(job.id)?:error("Missing")
                    a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,job.mime.ifBlank{"*/*"}).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }.onFailure{tell("File unavailable or no compatible viewer")}
                DownloadManager.STATUS_FAILED->runCatching{
                    val media=JSONObject().put("url",job.url).put("type",if(job.mime.startsWith("video"))"video" else "image")
                    Downloads.start(a,Core.call("download","media" to media,"index" to 0))
                    dm.remove(job.id)
                    refresh.run()
                }.onFailure{tell("Retry failed. Open the original post to refresh its link.")}
                else->ActionDialog(a).setTitle("Cancel download?").setMessage(job.title).setNegativeButton("Keep",null)
                    .setPositiveButton("Cancel download"){_,_->
                        io.execute{runCatching{if(jobs(dm).any{it.id==job.id && it.status in 1..4})dm.remove(job.id)}
                            handler.post(refresh)}
                    }.show()
            }
        }
        dialog.setOnDismissListener{handler.removeCallbacks(refresh)}
        refresh.run()
    }
    fun files(c:Context):List<JSONObject>{
        val state=File(c.filesDir,"reading.json")
        if(!state.isFile)return emptyList()
        val saved=JSONObject(state.readText()).getJSONObject("saved")
        val unique=linkedMapOf<String,JSONObject>()
        fun local(url:String):String?{
            if(!url.startsWith("https://"))return null
            val f=File(Offline.folder(c),Offline.key(url))
            return if(f.isFile && f.length()>0)Uri.fromFile(f).toString() else null
        }
        for(post in saved.keys().asSequence().map{saved.getJSONObject(it)}.sortedByDescending{it.optLong("time")}){
            for(m in post.optJSONArray("media")?.objects().orEmpty()){
                val file=local(m.optString("url"))
                val poster=local(m.optString("poster"))
                val source=file?:poster?:continue
                val video=file!=null && m.optString("type")=="video"
                unique[source]=JSONObject().put("url",source).put("type",if(video)"video" else "image")
                    .put("poster",poster.orEmpty()).put("author",post.accountName())
            }
        }
        return unique.values.toList()
    }
    fun gallery(a:Activity,open:(List<JSONObject>,Int)->Unit){
        io.execute{
            val result=runCatching{files(a)}
            a.runOnUiThread{
                if(a.isFinishing || a.isDestroyed)return@runOnUiThread
                val files=result.getOrDefault(emptyList())
                if(files.isEmpty()){
                    ActionDialog(a).setTitle("Offline gallery").setMessage(if(result.isFailure)"Library unavailable" else "Save posts and prepare their media in Offline & storage.").setPositiveButton("OK",null).show()
                    return@runOnUiThread
                }
                val d=a.resources.displayMetrics.density
                val grid=GridView(a).apply{numColumns=if(a.availableDp>=600)4 else 3}
                grid.adapter=object:BaseAdapter(){
                    override fun getCount()=files.size
                    override fun getItem(i:Int)=files[i]
                    override fun getItemId(i:Int)=i.toLong()
                    override fun getView(i:Int,old:View?,parent:ViewGroup):View{
                        val cell=old as? FrameLayout?:FrameLayout(a).apply{
                            layoutParams=AbsListView.LayoutParams(-1,(118*d).toInt())
                            addView(ImageView(a).apply{scaleType=ImageView.ScaleType.CENTER_CROP},-1,-1)
                            addView(TextView(a).apply{setTextColor(-1);setBackgroundColor(0x99000000.toInt())},FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.END))
                        }
                        val item=files[i];val video=item.optString("type")=="video"
                        val src=item.cover().ifBlank{item.getString("url")}
                        Glide.with(grid).load(src).override((140*d).toInt()).centerCrop().coverInto(cell.getChildAt(0) as ImageView)
                        (cell.getChildAt(1) as TextView).text=if(video)"  ▶  " else ""
                        cell.contentDescription="${item.optString("author")}, ${item.optString("type")} ${i+1} of ${files.size}"
                        return cell
                    }
                }
                val dialog=ActionDialog(a).setTitle("Offline gallery · ${files.size}").setView(grid).setPositiveButton("Done",null).show()
                grid.setOnItemClickListener{_,_,i,_->dialog.dismiss();val start=i/24*24;open(files.subList(start,minOf(files.size,start+24)),i-start)}
            }
        }
    }
}
