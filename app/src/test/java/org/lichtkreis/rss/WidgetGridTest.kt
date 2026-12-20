package org.lichtkreis.rss

import android.appwidget.AppWidgetManager.*
import android.graphics.*
import android.os.*
import android.util.SizeF
import android.view.*
import android.view.View.MeasureSpec.*
import android.widget.*
import java.io.File
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w390dp-h844dp-xhdpi")
class WidgetGridTest {
    private val app=RuntimeEnvironment.getApplication()
    private val news=listOf(
        "Ananta" to "Meet the crew on the streets of Nova City",
        "Miresi" to "A first look at the winter exhibition",
        "Neverness to Everness" to "City stories · Behind the scenes",
        "Rewinding Cadence" to "Listen to the latest soundtrack",
        "Ananta" to "New character gallery",
        "Miresi" to "Sketches from the studio"
    )
    private val posts=List(24){i->
        val (name,words)=news[i%6]
        JSONObject().put("id",i.toString()).put("origin","news").put("displayName",name)
            .put("text",words).put("time",1797452430000L-i*3600000L)
    }
    @Test fun resize(){
        val options=Bundle().apply{
            putInt(OPTION_APPWIDGET_MIN_WIDTH,320);putInt(OPTION_APPWIDGET_MAX_HEIGHT,450)
            putInt(OPTION_APPWIDGET_MAX_WIDTH,680);putInt(OPTION_APPWIDGET_MIN_HEIGHT,177)
        }
        val grids=NewsWidget.layouts(options,1f).values
        assertEquals(10,grids.first().capacity)
        assertEquals(4,grids.last().capacity)
        options.putParcelableArrayList(OPTION_APPWIDGET_SIZES,arrayListOf(SizeF(179f,118f),SizeF(620f,820f)))
        assertEquals(listOf(1,24),NewsWidget.layouts(options,1f).values.map{it.capacity})
        assertTrue(WidgetGrid.fit(360,440,2f).capacity<WidgetGrid.fit(360,440,1f).capacity)
    }
    @Test fun previews(){
        for(fluent in listOf(false,true)){
            val style=if(fluent)"fluent" else "metro"
            Metro(fluent=fluent,accent=if(fluent)0xff72e2ef.toInt() else 0xffffcc54.toInt()).save(app)
            for((w,h) in listOf(360 to 226,336 to 468,155 to 120,690 to 620)){
                val grid=WidgetGrid.fit(w,h,1f)
                val rv=NewsWidget.render(app,fluent,posts,24,grid)
                val root=rv.apply(app,FrameLayout(app))
                rv.reapply(app,root)
                root.measure(makeMeasureSpec(w*2,EXACTLY),makeMeasureSpec(h*2,EXACTLY))
                root.layout(0,0,w*2,h*2)
                val header=root.findViewById<TextView>(R.id.widget_header)
                assertTrue(header.text.endsWith("24 unread"))
                assertEquals(0,header.layout.getEllipsisCount(0))
                val rows=root.findViewById<LinearLayout>(R.id.widget_rows)
                assertEquals(grid.rows,rows.childCount)
                for(i in 0 until rows.childCount){
                    val row=rows.getChildAt(i) as LinearLayout
                    assertEquals(grid.columns,row.childCount)
                    for(j in 0 until row.childCount){
                        val card=row.getChildAt(j)
                        assertTrue(card.width>0 && card.height>0)
                        assertTrue(card.isClickable)
                        assertEquals(posts[i*grid.columns+j].getString("text"),card.findViewById<TextView>(R.id.widget_first).text.toString())
                    }
                }
                val out=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
                root.draw(Canvas(out))
                val folder=File("build/reports/zwielicht").apply{mkdirs()}
                File(folder,"widget_${style}_$w.png").outputStream().use{out.compress(Bitmap.CompressFormat.PNG,100,it)}
            }
        }
    }
    @Test fun emptyWidget(){
        val v=NewsWidget.render(app,true,emptyList()).apply(app,FrameLayout(app))
        assertTrue(v.findViewById<TextView>(R.id.widget_first).text.contains("Open the reader"))
    }
}
