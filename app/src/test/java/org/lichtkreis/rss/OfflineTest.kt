package org.lichtkreis.rss

import android.app.Activity
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import java.io.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class OfflineTest {
    private val c=Robolectric.buildActivity(Activity::class.java).setup().get()
    private val dir=Offline.folder(c).apply{mkdirs()}
    @Test fun eviction(){
        for(name in listOf("a","b","orphan","c"))File(dir,name).writeBytes(ByteArray(if(name=="b")8 else 3))
        assertEquals(6L,Offline.trim(dir,listOf("a","a","b","c"),6))
        assertEquals(setOf("a","c"),dir.list()!!.toSet())
        assertEquals(0L,Offline.trim(dir,emptyList(),0))
        assertEquals(0,dir.list()!!.size)
    }
    @Test fun lookupAndStats(){
        val url="https://example.com/file.mp4?x=1"
        assertEquals(url,Offline.model(c,url))
        val f=File(dir,Offline.key(url))
        f.writeBytes(ByteArray(123))
        assertTrue(Offline.model(c,url).startsWith("file://"))
        assertEquals(url+"2",Offline.model(c,url+"2"))
        File(c.filesDir,"reading.json").writeText("{}")
        File(c.filesDir,"a".repeat(64)).writeBytes(ByteArray(15))
        assertEquals(Usage(123,1,15,2),Usage.read(c))
        Offline.trim(dir,emptyList(),0)
        assertEquals(Usage(0,0,15,2),Usage.read(c))
        assertEquals(url,Offline.model(c,url))
    }
    @Test fun rejectTruncatedOversizeAndCancelled(){
        val file=File(c.cacheDir,"incomplete")
        fun attempt(bytes:Int,expected:Long,stop:Boolean=false)=runCatching{
            Offline.copy(ByteArrayInputStream(ByteArray(bytes)),file,20,expected){stop}
        }
        assertTrue(attempt(10,15).isFailure)
        assertTrue(attempt(21,-1).isFailure)
        assertTrue(attempt(0,-1).isFailure)
        assertTrue(attempt(5,5,true).isFailure)
        assertEquals(20L,attempt(20,-1).getOrThrow())
        assertEquals(20L,file.length())
    }
}
