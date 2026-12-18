package org.lichtkreis.rss

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.*
import androidx.media3.datasource.cache.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.bumptech.glide.*
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory
import java.io.File

// Initialized once per process by Glide's manifest discovery.
@Suppress("DEPRECATION")
class PictureCache:com.bumptech.glide.module.GlideModule {
    override fun applyOptions(context:Context,builder:GlideBuilder){
        builder.setDiskCache(InternalCacheDiskCacheFactory(context,BrowsingCache.limit(context,"imageCache")))
    }
    override fun registerComponents(context:Context,glide:Glide,registry:Registry){}
}

internal object BrowsingCache {
    fun limit(c:Context,key:String):Long {
        val fallback=if(key=="imageCache")128 else 256
        val size=c.prefs().getInt(key,fallback).takeIf{it in Offline.sizes}?:fallback
        return size*Offline.MB
    }
    private var video:SimpleCache?=null
    @Synchronized private fun disk(c:Context):SimpleCache=video?:SimpleCache(
        File(c.cacheDir,"video-streams"),LeastRecentlyUsedCacheEvictor(limit(c,"videoCache")),
        StandaloneDatabaseProvider(c)).also{video=it}
    fun player(c:Context,url:String):ExoPlayer{
        val builder=ExoPlayer.Builder(c)
        // Skip local media and playlists. Live playlists must stay fresh.
        if(url.startsWith("https://") && !url.substringBefore('?').endsWith(".m3u8",true)){
            val app=c.applicationContext
            val factory=DataSource.Factory{
                val upstream=DefaultDataSource.Factory(app)
                runCatching{
                    CacheDataSource.Factory().setCache(disk(app)).setUpstreamDataSourceFactory(upstream)
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR).createDataSource()
                }.getOrElse{upstream.createDataSource()}
            }
            builder.setMediaSourceFactory(DefaultMediaSourceFactory(factory))
        }
        return builder.build()
    }
}
