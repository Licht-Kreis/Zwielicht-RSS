package org.lichtkreis.rss

import android.app.Activity
import android.content.res.Configuration
import android.view.View
import android.view.View.MeasureSpec.*
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[34],qualifiers="w360dp-h840dp-mdpi")
class CandidateTest {
    @Test fun commandsFitWhenResizedAndWhenAttachmentChanges(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        for(fluent in listOf(true,false))for(scale in listOf(1f,2f)){
            val c=a.createConfigurationContext(Configuration(a.resources.configuration).apply{fontScale=scale})
            Metro(fluent=fluent).save(c)
            val row=CommandRow(c)
            val buttons=listOf("full screen","download","HD","zoom","original ↗").map{role->
                TextView(c).apply{text=role;command();row.addView(this)}
            }
            fun fit(w:Int){
                row.measure(makeMeasureSpec(w,EXACTLY),makeMeasureSpec(0,UNSPECIFIED))
                row.layout(0,0,w,row.measuredHeight)
                for(button in buttons.filter{it.visibility==View.VISIBLE}){
                    assertTrue(button.left>=0 && button.right<=w && button.width>=48 && button.height>=48)
                    assertFalse(button.contentDescription.isNullOrBlank())
                    if(button.textSize==0f)assertNotNull(button.foreground)
                    else assertEquals(button.text.toString(),0,button.layout.getEllipsisCount(0))
                }
            }
            fit(280);fit(720);fit(320)
            buttons[1].text="save preview"
            buttons[2].visibility=View.GONE
            fit(320)
            assertEquals("save preview",buttons[1].contentDescription.toString().lowercase())
            buttons[2].visibility=View.VISIBLE
            fit(740)
        }
    }
    @Test fun jumpToSettingsSectionInBothThemes(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        for(fluent in listOf(true,false)){
            Metro(fluent=fluent,motion=Motion.REDUCED).save(a)
            val panel=SettingsPanel(a,{},{},{},{})
            panel.measure(makeMeasureSpec(360,EXACTLY),makeMeasureSpec(720,EXACTLY))
            panel.layout(0,0,360,720)
            val bar=panel.getChildAt(0) as LinearLayout
            val jump=bar.getChildAt(1) as TextView
            assertEquals("sections",jump.text.toString())
            assertTrue(jump.performClick())
            val menu=ShadowAlertDialog.getLatestAlertDialog().listView
            val i=(0 until menu.count).first{menu.adapter.getItem(it)=="media"}
            menu.performItemClick(null,i,i.toLong())
            assertTrue(panel.scroll.scrollY>720)
        }
    }
}
