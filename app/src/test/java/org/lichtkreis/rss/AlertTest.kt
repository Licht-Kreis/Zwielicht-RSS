package org.lichtkreis.rss

import android.app.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class AlertTest {
    private val app=RuntimeEnvironment.getApplication()
    @Before fun setup(){app.prefs().edit().clear().commit()}
    @Test fun boundaries(){
        assertTrue(Alerts.within(1320,1320,420))
        assertTrue(Alerts.within(0,1320,420))
        assertFalse(Alerts.within(420,1320,420))
        assertTrue(Alerts.within(600,540,720))
        assertFalse(Alerts.within(500,540,720))
        assertFalse(Alerts.within(500,500,500))
    }
    @Test fun grouping(){
        assertEquals(Alerts.group(app,"A","@Account"),Alerts.group(app,"B","@account"))
        assertNotEquals(Alerts.group(app,"A","@x"),Alerts.group(app,"A","@y"))
        app.prefs().edit().putInt("alertGroup",1).commit()
        assertEquals(Alerts.group(app,"A","@x"),Alerts.group(app,"A","@y"))
        app.prefs().edit().putInt("alertGroup",2).commit()
        assertNull(Alerts.group(app,"A","@x"))
    }
    @Test fun textAndActions(){
        val nm=app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL,"Posts",NotificationManager.IMPORTANCE_DEFAULT))
        app.prefs().edit().putInt("alertStyle",1).commit()
        val p=JSONObject().put("id","123").put("author","@A").put("text","Message").put("snapshot",JSONObject().put("id","123"))
        Journal.clear(app)
        Alerts.post(app,p,ARCHIVE)
        assertEquals(1,Journal.entries(app).size)
        val item=nm.activeNotifications.first{it.id==1}.notification
        assertEquals(listOf("Save","Mark read"),item.actions.map{it.title.toString()})
        assertTrue(nm.activeNotifications.any{it.id==2})
        assertEquals("Message",item.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        assertNotEquals(item.actions[0].actionIntent,item.actions[1].actionIntent)
        assertTrue(Alerts.dir(app).listFiles()!!.isNotEmpty())
    }
}
