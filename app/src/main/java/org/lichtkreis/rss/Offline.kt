package org.lichtkreis.rss

import android.content.Context
import android.net.*
import androidx.work.*
import org.json.JSONObject
import java.io.*
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

internal object Offline {
    const val MB=1048576L
    val sizes=listOf(64,128,256,512,1024,2048)
    fun limit(c:Context)=c.prefs().getInt("budget",256)
    fun folder(c:Context)=File(c.noBackupFilesDir,"offline")
    private val hashes=android.util.LruCache<String,String>(384)
    private val available=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var indexed:File?=null
    @Synchronized fun index(c:Context){
        val dir=folder(c)
        if(indexed==dir)return
        available.clear()
        dir.list()?.let{available.addAll(it.asList())}
        indexed=dir
    }
    fun key(url:String):String{
        hashes.get(url)?.let{return it}
        val name=MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')}
        hashes.put(url,name)
        return name
    }
    @Synchronized fun rescan(c:Context){indexed=null;index(c)}
    fun model(c:Context,url:String):String{
        if(!url.startsWith("https://"))return url
        val dir=folder(c)
        if(indexed==dir && available.isEmpty())return url
        val name=key(url)
        val f=File(dir,name)
        return if(if(indexed==dir)name in available else f.isFile)Uri.fromFile(f).toString() else url
    }
    fun committed(f:File){if(f.parentFile==indexed)available.add(f.name)}
    fun plan(c:Context)=Core.call("offline","library" to File(c.filesDir,"reading.json").path,
        "videos" to c.prefs().getBoolean("videoFiles",false))
    fun status(c:Context,value:String){c.prefs().edit().putString("offlineStatus",value).apply()}
    private fun invalidate(c:Context):Long{
        val token=c.prefs().getLong("offlineToken",0)+1
        c.prefs().edit().putLong("offlineToken",token).apply()
        return token
    }
    @Synchronized fun queue(c:Context,fetch:Boolean){
        val manager=WorkManager.getInstance(c)
        val clean=OneTimeWorkRequest.Builder(OfflineWorker::class.java).build()
        manager.enqueueUniqueWork("offline-trim",ExistingWorkPolicy.REPLACE,clean)
        if(!fetch)return
        status(c,"Queued")
        val work=OneTimeWorkRequest.Builder(OfflineWorker::class.java)
            .setInputData(Data.Builder().putBoolean("fetch",true).putLong("token",invalidate(c)).build())
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresStorageNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR,2,TimeUnit.MINUTES).build()
        manager.enqueueUniqueWork("offline-media",ExistingWorkPolicy.REPLACE,work)
    }
    @Synchronized fun stop(c:Context){
        invalidate(c)
        WorkManager.getInstance(c).cancelUniqueWork("offline-media")
        WorkManager.getInstance(c).cancelUniqueWork("offline-trim")
        status(c,"Stopped")
    }
    // Serialize commits with cleanup. Network reads do not hold this lock.
    @Synchronized fun trim(dir:File,keys:List<String>,limit:Long):Long{
        val allowed=keys.toHashSet()
        dir.listFiles()?.forEach{if(it.name !in allowed){check(it.delete());if(dir==indexed)available.remove(it.name)}}
        var used=0L
        for(name in keys.distinct()){
            val file=File(dir,name)
            val size=file.length()
            if(size>limit-used){check(file.delete());if(dir==indexed)available.remove(name)} else used+=size
        }
        return used
    }
    fun copy(input:InputStream,file:File,max:Long,expected:Long,abort:()->Boolean):Long{
        require(expected<=max)
        var n=0L
        file.outputStream().buffered().use{output->
            val buf=ByteArray(32768)
            while(true){
                if(abort())throw InterruptedIOException()
                val count=input.read(buf)
                if(count<0)break
                n+=count
                require(n<=max)
                output.write(buf,0,count)
            }
        }
        require(n>0 && (expected<0 || n==expected))
        return n
    }
    fun wifi(c:Context):Network?{
        val cm=c.getSystemService(ConnectivityManager::class.java)
        return cm.activeNetwork?.takeIf{cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true}
    }
    fun read(c:Context,net:Network?,spec:JSONObject,tmp:File,max:Long,abort:()->Boolean){
        val url=URL(spec.getString("url"))
        val conn=(net?.openConnection(url)?:url.openConnection()) as HttpsURLConnection
        try{
            conn.connectTimeout=10000;conn.readTimeout=15000
            conn.setRequestProperty("Accept-Encoding","identity")
            check(conn.responseCode==200)
            val type=conn.contentType.orEmpty().substringBefore(';').lowercase()
            check(type.startsWith(spec.getString("mime").substringBefore('/')+"/") || type=="application/octet-stream")
            val available=(c.noBackupFilesDir.usableSpace-32*MB).coerceAtMost(max)
            conn.inputStream.use{copy(it,tmp,available,conn.contentLengthLong,abort)}
        }finally{conn.disconnect()}
    }
}

class OfflineWorker(c:Context,args:WorkerParameters):Worker(c,args){
    private fun cancelled()=isStopped || (inputData.getBoolean("fetch",false) &&
        inputData.getLong("token",-1)!=applicationContext.prefs().getLong("offlineToken",0))
    override fun doWork():Result=try{runJob()}catch(e:Exception){
        if(!cancelled())Offline.status(applicationContext,"Could not update storage")
        Result.failure()
    }
    private fun runJob():Result{
        val c=applicationContext
        val dir=Offline.folder(c)
        dir.mkdirs()
        val stale=System.currentTimeMillis()-TimeUnit.HOURS.toMillis(1)
        c.cacheDir.listFiles()?.filter{it.name.startsWith("offline-") && it.name.endsWith(".part") && it.lastModified()<stale}?.forEach{it.delete()}
        val plan=Offline.plan(c)
        val entries=plan.getJSONArray("files").objects().associateBy{Offline.key(it.getString("url"))}
        val keys=entries.keys.toList()
        val limit=Offline.limit(c)*Offline.MB
        if(cancelled())return Result.success()
        var disk=synchronized(Offline){
            if(cancelled())return Result.success()
            Offline.trim(dir,keys,limit)
        }
        if(!inputData.getBoolean("fetch",false))return Result.success()
        val wifiOnly=c.prefs().getBoolean("offlineWifi",true)
        var used=0L
        var ready=0
        var failed=0
        var skipped=plan.getInt("unsupported")
        for((name,spec) in entries){
            if(cancelled())return Result.success()
            val target=File(dir,name)
            if(!target.exists()){
                if(used>=limit){skipped++;continue}
                val net=if(wifiOnly)Offline.wifi(c) else null
                if(wifiOnly && net==null){Offline.status(c,"Waiting for Wi-Fi");return Result.retry()}
                Offline.status(c,"Preparing file ${ready+failed+skipped-plan.getInt("unsupported")+1}")
                val tmp=File.createTempFile("offline-", ".part",c.cacheDir)
                try{
                    Offline.read(c,net,spec,tmp,limit-used){cancelled()}
                    synchronized(Offline){
                        if(cancelled())return Result.success()
                        // Reserve space for this newer file by dropping lower priority files.
                        if(disk+tmp.length()>limit)disk=Offline.trim(dir,keys,limit-tmp.length())
                        disk+=tmp.length()
                        check(tmp.renameTo(target));Offline.committed(target)
                    }
                }catch(e:IllegalArgumentException){skipped++}
                catch(e:Exception){failed++}
                finally{tmp.delete()}
            }
            if(target.isFile){used+=target.length();ready++}
        }
        if(!cancelled()){
            Offline.status(c,"$ready ready · $skipped skipped · $failed failed")
            Offline.queue(c,false)
        }
        return Result.success()
    }
}
