package org.lichtkreis.rss

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="mdpi")
class LayoutTest {
    private lateinit var context:Activity
    @Before fun init(){
        context=Robolectric.buildActivity(Activity::class.java).setup().get()
        context.prefs().edit().clear().commit()
    }
    private fun post(text:String,media:Boolean=false)=JSONObject()
        .put("card",JSONObject().put("source","News").put("caption",text).put("aspect",1.5))
        .put("media",if(media)JSONArray().put(JSONObject().put("type","video")) else JSONArray())
    private fun measure(view:View,w:Int=180){
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        view.layout(0,0,w,view.measuredHeight)
    }
    @Test fun densityAndColumnLimits(){
        assertEquals(4,Layout.MASONRY.spans(744,Metro(density=0)))
        assertEquals(3,Layout.MASONRY.spans(744,Metro()))
        assertEquals(2,Layout.MASONRY.spans(360,Metro(columns=6)))
        assertEquals(1,Layout.MASONRY.spans(744,Metro(columns=1)))
        assertEquals(6,Layout.MASONRY.spans(1100,Metro(columns=6)))
    }
    @Test fun modes(){
        assertEquals(Layout.MASONRY,Layout.read(context))
        assertEquals(2,(Layout.MASONRY.manager(context,330) as StaggeredGridLayoutManager).spanCount)
        assertEquals(4,(Layout.SQUARE.manager(context,820) as GridLayoutManager).spanCount)
        for(mode in Layout.entries){
            mode.save(context)
            assertEquals(mode,Layout.read(context))
        }
    }
    @Test fun squaresStaySquare(){
        val tile=Tile(context,true)
        for(w in listOf(140,180,258)){
            for(media in listOf(true,false)){
                tile.bind(post("Hello ".repeat(40),media),{},{})
                measure(tile,w)
                assertEquals(w,tile.measuredHeight)
            }
        }
    }
    @Test fun masonryAdapts(){
        val tile=Tile(context,false)
        tile.bind(post("Hello"),{},{})
        measure(tile)
        val h=tile.measuredHeight
        tile.bind(post("Long caption ".repeat(8),true),{},{})
        measure(tile)
        assertTrue(tile.measuredHeight>h+100)
    }
    @Test fun stripNavigation(){
        var tapped=-1
        val strip=Filmstrip(context,List(8){JSONObject().put("type","video")}){tapped=it}
        val row=strip.getChildAt(0) as ViewGroup
        assertEquals(8,row.childCount)
        strip.highlight(1)
        assertTrue(row.getChildAt(1).isSelected)
        row.getChildAt(7).performClick()
        assertEquals(7,tapped)
        strip.highlight(tapped)
        assertFalse(row.getChildAt(1).isSelected)
        assertTrue(row.getChildAt(7).isSelected)
    }

    @Test fun dateInDeviceZone(){
        val p=JSONObject().put("time",1797487212000L)
        assertEquals("17 Dec 2026  00:00:12",p.published(false,java.time.ZoneId.of("America/Mexico_City")))
        assertEquals("17 Dec 2026  06:00:12",p.published(false,java.time.ZoneId.of("UTC")))
        assertEquals("Date unavailable",JSONObject().published())
    }
    @Test fun responsiveColumns(){
        assertEquals(1,Layout.SQUARE.columns(288))
        assertEquals(2,Layout.MASONRY.columns(360))
        assertEquals(3,Layout.MASONRY.columns(650))
        assertEquals(2,(Layout.LIST.manager(context,940) as GridLayoutManager).spanCount)
        assertEquals(1,Layout.LIST.columns(740))
    }
}
