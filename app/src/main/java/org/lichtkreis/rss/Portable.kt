package org.lichtkreis.rss

import android.app.Activity
import android.content.*
import android.net.Uri
import android.widget.Toast
import org.json.*
import java.io.*
import java.util.zip.*
import java.util.concurrent.Executors

internal object Portable{
    private val worker=Executors.newSingleThreadExecutor()
    private val hash=Regex("[0-9a-f]{64}")
    private val ints="citySpeed tileSeconds metroArt color backdrop speed strength opacity columns density quality interval portable plugged alertGroup alertStyle quietStart quietEnd budget imageCache videoCache".split(" ")
    private val strings="tileEffect tileDirection groups favorites collections mutes filter typeSize motion layout journal onlyAlerts noAlerts".split(" ")
    private fun config(c:Context):JSONObject{
        val settings=JSONObject()
        for((k,v) in c.prefs().all)if(Backup.includes(k)||k=="journal")settings.put(k,if(v is Set<*>)JSONArray(v.toList()) else v)
        settings.put("sources",JSONArray(c.sources()))
        return JSONObject().put("version",1).put("settings",settings).put("positions",JSONObject(c.getSharedPreferences("positions",0).all))
    }
    private fun validate(doc:JSONObject):Set<String>{
        require(doc.getInt("version")==1)
        val prefs=doc.getJSONObject("settings")
        val urls=prefs.getJSONArray("sources")
        require(urls.length()<=2000)
        val sources=(0 until urls.length()).map{urls.getString(it)}.toSet()
        require(sources.all{it.startsWith("https://") && it.length<=8192 && !Uri.parse(it).host.isNullOrEmpty()})
        for(key in prefs.keys()){
            require(Backup.includes(key)||key=="journal")
            val v=prefs.get(key)
            val base=key.substringBefore('.')
            when{
                key=="sources"->Unit
                key.startsWith("sub:")->{
                    val sub=Subscription.from(JSONObject(v as String))
                    require(key=="sub:"+sub.url && sub.url in sources && Subscriptions.valid(sub.folder))
                }
                base in ints->require(v is Int)
                base in strings->require(v is String)
                else->require(v is Boolean)
            }
            when(key){
                "tileDirection"->require(TileDirection.entries.any{it.name==v})
                "tileEffect"->require(TileEffect.entries.any{it.name==v})
                "tileSeconds"->require(v as Int in 4..30)
                "groups"->JSONObject(v as String).let{g->g.keys().forEach{g.getJSONObject(it)}}
                "favorites","filter","mutes"->JSONObject(v as String)
                "collections"->JSONArray(v as String).objects().forEach{it.getString("name")}
                "journal"->JSONArray(v as String).objects().forEach{it.getLong("at");it.getString("title");it.getString("text")}
                "budget","imageCache","videoCache"->require(v in Offline.sizes)
                "interval"->require(v is Int && v in Subscriptions.schedules)
                "portable","plugged"->require(v as Int in 0..3)
                "alertGroup","alertStyle"->require(v as Int in 0..2)
                "quietStart","quietEnd"->require(v as Int in 0..1439)
            }
        }
        val pos=doc.getJSONObject("positions")
        for(k in pos.keys())if(k=="recent")require(pos.get(k) is String) else require(hash.matches(k) && pos.getLong(k)>=0)
        return sources.map(Offline::key).toSet()
    }
    private fun applyConfig(c:Context,doc:JSONObject){
        val settings=doc.getJSONObject("settings")
        val e=c.prefs().edit()
        for(k in c.prefs().all.keys)if(Backup.includes(k)||k=="journal"||k.startsWith("health:")||k=="jobSpec")e.remove(k)
        for(k in settings.keys())when(val v=settings.get(k)){
            is JSONArray->e.putStringSet(k,(0 until v.length()).map{v.getString(it)}.toSet())
            is String->e.putString(k,v)
            is Boolean->e.putBoolean(k,v)
            is Int->e.putInt(k,v)
        }
        check(e.commit())
        val pos=doc.getJSONObject("positions")
        val editor=c.getSharedPreferences("positions",0).edit().clear()
        for(k in pos.keys())if(k=="recent")editor.putString(k,pos.getString(k)) else editor.putLong(k,pos.getLong(k))
        check(editor.commit())
    }
    fun export(c:Context,out:OutputStream){
        val doc=config(c)
        val keys=validate(doc)
        ZipOutputStream(out.buffered()).use{zip->
            fun add(path:String,body:()->Unit){zip.putNextEntry(ZipEntry(path));body();zip.closeEntry()}
            add("settings.json"){zip.write(doc.toString().toByteArray())}
            val reading=File(c.filesDir,"reading.json")
            add("reading.json"){
                if(reading.exists())reading.inputStream().use{it.copyTo(zip)}
                else zip.write("""{"read":[],"saved":{}}""".toByteArray())
            }
            for(key in keys){
                val f=File(c.filesDir,key)
                if(f.exists())add("feeds/$key"){f.inputStream().use{it.copyTo(zip)}}
            }
            zip.setLevel(0)
            for(f in Offline.folder(c).listFiles().orEmpty())if(hash.matches(f.name))
                add("offline/"+f.name){f.inputStream().use{it.copyTo(zip)}}
            add("complete"){zip.write("Zwielicht RSS".toByteArray())}
        }
    }
    data class Snapshot(val dir:File,val doc:JSONObject,val summary:String)
    fun stage(c:Context,input:InputStream):Snapshot{
        val dir=java.nio.file.Files.createTempDirectory(c.noBackupFilesDir.toPath(),"import-").toFile()
        try{
            val seen=mutableSetOf<String>()
            var remaining=minOf(4L*1024*Offline.MB,dir.usableSpace-64*Offline.MB)
            ZipInputStream(input.buffered()).use{zip->
                while(true){
                    val name=zip.nextEntry?.name?:break
                    require("complete" !in seen && seen.size<50000 && seen.add(name))
                    require(name in listOf("settings.json","reading.json","complete") ||
                        (name.substringBefore('/') in listOf("feeds","offline") && hash.matches(name.substringAfter('/'))))
                    val file=File(dir,name)
                    file.parentFile!!.mkdirs()
                    val cap=when(name){
                        "settings.json"->16*Offline.MB
                        "reading.json"->128*Offline.MB
                        "complete"->32L
                        else->if(name.startsWith("feeds/"))32*Offline.MB else remaining
                    }
                    remaining-=Offline.copy(zip,file,minOf(remaining,cap),-1){false}
                    zip.closeEntry()
                }
            }
            require(File(dir,"complete").readText()=="Zwielicht RSS")
            val doc=JSONObject(File(dir,"settings.json").readText())
            val keys=validate(doc)
            val totals=Core.call("verifyBackup","path" to File(dir,"reading.json").path)
            for(f in File(dir,"feeds").listFiles().orEmpty()){
                require(f.name in keys)
                Core.call("verifyBackup","path" to f.path,"feed" to true)
            }
            val media=File(dir,"offline").apply{mkdirs()}.listFiles().orEmpty()
            require(media.sumOf{it.length()}<=doc.getJSONObject("settings").optInt("budget",256)*Offline.MB)
            return Snapshot(dir,doc,"${keys.size} feeds · ${totals.getInt("saved")} saved posts · ${totals.getInt("read")} read IDs · ${media.size} offline files")
        }catch(e:Exception){dir.deleteRecursively();throw e}
    }
    private fun rollback(c:Context)=File(c.noBackupFilesDir,"restore-rollback")
    private fun dest(c:Context,name:String)=if(name=="offline")Offline.folder(c) else File(c.filesDir,name)
    fun startup(c:Context){
        recover(c)
        worker.execute{c.noBackupFilesDir.listFiles()?.filter{it.name.startsWith("import-")}?.forEach{it.deleteRecursively()}}
    }
    fun recover(c:Context){
        val dir=rollback(c)
        val marker=File(dir,"pending")
        if(marker.isFile){
            val journal=JSONObject(marker.readText())
            val previous=journal.getJSONObject("previous")
            for(name in previous.keys()){
                require(name=="offline" || name=="reading.json" || hash.matches(name))
                val old=File(dir,name)
                val target=dest(c,name)
                if(old.exists() || !previous.getBoolean(name))target.deleteRecursively()
                if(old.exists())check(old.renameTo(target))
            }
            applyConfig(c,journal.getJSONObject("config"))
            check(marker.delete())
            Offline.rescan(c)
        }
        if(dir.exists())dir.deleteRecursively()
    }
    fun install(c:Context,snapshot:Snapshot)=synchronized(Store){
        synchronized(Store.readingLock){synchronized(Offline){
            recover(c)
            val dir=rollback(c)
            check(dir.mkdir())
            val names=validate(snapshot.doc)+c.sources().map(Offline::key)+setOf("reading.json","offline")
            require(File(snapshot.dir,"reading.json").isFile && File(snapshot.dir,"offline").isDirectory)
            val previous=JSONObject()
            for(name in names)previous.put(name,dest(c,name).exists())
            val marker=File(dir,"pending")
            val temp=File(dir,"temp")
            temp.writeText(JSONObject().put("previous",previous).put("config",config(c)).toString())
            check(temp.renameTo(marker))
            try{
                for(name in names){
                    val target=dest(c,name)
                    if(target.exists())check(target.renameTo(File(dir,name)))
                    val source=File(snapshot.dir,if(hash.matches(name))"feeds/$name" else name)
                    if(source.exists())check(source.renameTo(target))
                }
                applyConfig(c,snapshot.doc)
                check(marker.delete())
                Offline.rescan(c)
            }finally{recover(c);snapshot.dir.deleteRecursively()}
        }}
    }
    fun menu(a:Activity){
        ActionDialog(a).setTitle("Portable backup").setMessage("Includes feed URLs and tokens, settings, posts, bookmarks, reading and notification history, video positions and offline files. Public Downloads stay separate. This ZIP is unencrypted. Keep it private and restore only your own files.")
            .setPositiveButton("Export"){_,_->pick(a,true)}.setNeutralButton("Restore"){_,_->pick(a,false)}.setNegativeButton("Cancel",null).show()
    }
    private fun pick(a:Activity,write:Boolean){
        val intent=Intent(if(write)Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(if(write)"application/zip" else "*/*")
        if(write)intent.putExtra(Intent.EXTRA_TITLE,"Zwielicht-RSS-backup.zip")
        runCatching{a.startActivityForResult(intent,if(write)71 else 72)}.onFailure{Toast.makeText(a,"No document picker available",1).show()}
    }
    fun result(a:Activity,uri:Uri,write:Boolean){
        val c=a.applicationContext
        fun toast(text:String)=a.runOnUiThread{Toast.makeText(c,text,1).show()}
        toast(if(write)"Writing backup…" else "Checking backup…")
        worker.execute{
            try{
                if(write){
                    c.contentResolver.openOutputStream(uri,"wt")!!.use{export(c,it)}
                    toast("Backup saved")
                }else{
                    val snap=c.contentResolver.openInputStream(uri)!!.use{stage(c,it)}
                    a.runOnUiThread{
                        if(a.isDestroyed || a.isFinishing){snap.dir.deleteRecursively();return@runOnUiThread}
                        var installing=false
                        ActionDialog(a).setTitle("Replace library?").setMessage(snap.summary+"\n\nThis replaces current settings, offline media, bookmarks and history. Export your current library first if you want to keep it.")
                            .setNegativeButton("Cancel",null).setPositiveButton("Replace"){_,_->
                                installing=true
                                worker.execute{
                                    try{
                                        Offline.stop(c)
                                        install(c,snap)
                                        Backup.capture(c);Subscriptions.schedule(c);NewsWidget.refresh(c)
                                        a.runOnUiThread{if(!a.isDestroyed)a.recreate()}
                                        toast("Library restored")
                                    }catch(_:Exception){toast("Restore failed. Check device storage.")}
                                }
                            }.show().setOnDismissListener{if(!installing)worker.execute{snap.dir.deleteRecursively()}}
                    }
                }
            }catch(_:Exception){toast(if(write)"Export failed. Check the destination and space." else "Cannot restore this file. Check its format and available space.")}
        }
    }
}
