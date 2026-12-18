package org.lichtkreis.rss

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import org.json.JSONObject

internal object Downloads {
    fun request(spec:JSONObject,now:Long):DownloadManager.Request {
        val name="${spec.getString("stem")}-$now.${spec.getString("extension")}"
        return DownloadManager.Request(Uri.parse(spec.getString("url")))
            .setMimeType(spec.getString("mime"))
            .setTitle(name)
            .setDescription("Zwielicht RSS")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,"Zwielicht/$name")
    }
    fun start(context:Context,spec:JSONObject):Long{
        val job=request(spec,System.currentTimeMillis())
        if(context.prefs().getBoolean("publicWifi",false))job.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI)
        return context.getSystemService(DownloadManager::class.java).enqueue(job)
    }
}
