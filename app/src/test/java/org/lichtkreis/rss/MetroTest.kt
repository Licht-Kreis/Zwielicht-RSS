package org.lichtkreis.rss

import android.app.Activity
import android.graphics.Color
import android.view.*
import android.widget.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w390dp-h844dp-mdpi")
class MetroTest {
    private lateinit var activity:Activity
    private fun View.walk():Sequence<View> = sequence {
        yield(this@walk)
        if(this@walk is ViewGroup)for(i in 0 until childCount)yieldAll(getChildAt(i).walk())
    }
    @Before fun setup(){
        activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.prefs().edit().clear().commit()
    }
    @Test fun defaultsPreserveReadingPreferences(){
        Layout.SQUARE.save(activity)
        activity.prefs().edit().putBoolean("fx",true).commit()
        val look=Metro.load(activity)
        assertEquals(Motion.TURNSTILE,look.motion)
        assertFalse(look.immersive)
        assertTrue(look.autoplay)
        look.copy(motion=Motion.SLIDE).save(activity)
        assertTrue(activity.prefs().getBoolean("fx",false))
        assertEquals(Layout.SQUARE,Layout.read(activity))
        assertEquals(Motion.SLIDE,Metro.load(activity).motion)
    }
    @Test fun mediaAndBackdropControls(){
        Metro(fluent=true).save(activity)
        val panel=SettingsPanel(activity,{},{},{},{})
        fun tap(s:String)=panel.walk().filterIsInstance<TextView>().first{it.text.toString()==s}.performClick()
        assertFalse(Metro.load(activity).preview)
        tap("Muted feed previews");tap("Original");tap("Compact");tap("Aurora");tap("Animate background")
        val config=Metro.load(activity)
        assertTrue(config.preview && config.waves)
        assertEquals(1,config.backdrop)
        assertEquals(3,config.quality)
        assertEquals(0,config.density)
        tap("Ink")
        assertEquals(View.GONE,panel.walk().first{it.contentDescription=="Speed"}.visibility)
        assertEquals(3,Metro.load(activity).backdrop)
    }
    @Test fun accentValidation(){
        assertEquals(0xffffcc54.toInt(),Metro.parseHex(" #FfCc54 "))
        assertEquals(Color.WHITE,Metro.parseHex("ffffff"))
        for(input in listOf("#000000","#17191c","123","red","##abcdef","0x00ffab","fghijk"))
            assertNull(Metro.parseHex(input))
        for((_,color) in Metro.palette){
            assertEquals(color,Metro.parseHex("%06X".format(color and 0xffffff)))
        }
    }
    @Test fun settingsPreviewAndPersistence(){
        var applied=Metro()
        var closed=false
        val panel=SettingsPanel(activity,{closed=true},{},{}){applied=it}
        activity.setContentView(panel)
        fun tap(s:String)=panel.walk().filterIsInstance<TextView>().first{it.text.toString()==s}.performClick()
        panel.walk().first{it.contentDescription=="gold accent"}.performClick()
        tap("large")
        tap("reduced")
        tap("list")
        tap("Open in full screen")
        tap("Play videos on open")
        assertEquals(0xffffcc54.toInt(),applied.accent)
        assertEquals(ReadingSize.LARGE,applied.size)
        assertEquals(Motion.REDUCED,applied.motion)
        assertTrue(applied.immersive)
        assertFalse(applied.autoplay)
        assertEquals(Layout.LIST,Layout.read(activity))
        assertEquals(applied,Metro.load(activity))
        tap("done")
        assertTrue(closed)
    }
    @Test fun themeAndMotion(){
        assertFalse(Metro.load(activity).fluent)
        Metro(fluent=true,waves=true).save(activity)
        assertTrue(Metro.load(activity).waves)
        val view=SettingsPanel(activity,{},{},{},{})
        assertTrue(view.background is Ribbon)
        view.walk().filterIsInstance<TextView>().first{it.text=="Reduce motion"}.performClick()
        assertTrue(Metro.load(activity).reduced)
        view.walk().filterIsInstance<TextView>().first{it.text=="Metro"}.performClick()
        assertFalse(Metro.load(activity).fluent)
    }
    @Test fun saveAndRecallCollection(){
        fun dialog()=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        fun select(i:Int){
            Rules.open(activity){}
            dialog().listView.performItemClick(null,i,i.toLong())
        }
        select(1)
        val editor=dialog()
        val fields=editor.window!!.decorView.walk().filterIsInstance<EditText>().toList()
        fields[0].setText("Studio");fields[1].setText("art");fields[2].setText("@draw")
        editor.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        assertEquals("Studio",Rules.active(activity).getString("name"))
        select(0)
        assertFalse(Rules.active(activity).has("terms"))
        select(5)
        assertEquals("@draw",Rules.active(activity).getString("authors"))
        select(4)
        assertTrue(Rules.current(activity).getBoolean("oldest"))
        select(2)
        dialog().getButton(android.app.AlertDialog.BUTTON_NEUTRAL).performClick()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("[]",activity.prefs().getString("collections",""))
    }
}
