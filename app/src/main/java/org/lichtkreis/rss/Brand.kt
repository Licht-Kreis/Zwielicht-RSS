package org.lichtkreis.rss

import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.*
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

internal object Brand {
    private val names=listOf("Classic","Signal","Orbit")
    fun icons(a:Activity){
        val pm=a.packageManager
        val components=names.map{ComponentName(a,"org.lichtkreis.rss.$it")}
        val selected=components.indexOfFirst{pm.getComponentEnabledSetting(it)==PackageManager.COMPONENT_ENABLED_STATE_ENABLED}.coerceAtLeast(0)
        val icons=listOf(R.mipmap.launcher,R.mipmap.signal_icon,R.mipmap.orbit_icon)
        val box=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL}
        val dialog=ActionDialog(a).setTitle("App icon").setView(box).setNegativeButton("Cancel",null).create()
        for(i in names.indices){
            val row=TextView(a).apply{
                text=names[i]+if(i==selected)"  ✓" else ""
                command();isSelected=i==selected
                val px=(36*resources.displayMetrics.density).toInt()
                val icon=a.getDrawable(icons[i])!!.apply{setBounds(0,0,px,px)}
                setCompoundDrawablesRelative(icon,null,null,null)
                setOnClickListener{
                    if(i!=selected)runCatching{
                        val order=listOf(i)+components.indices.filter{it!=i}
                        val flags=PackageManager.DONT_KILL_APP
                        fun state(k:Int)=if(k==i)PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        if(Build.VERSION.SDK_INT>=33)pm.setComponentEnabledSettings(order.map{k->
                            PackageManager.ComponentEnabledSetting(components[k],state(k),flags)
                        }) else for(k in order)pm.setComponentEnabledSetting(components[k],state(k),flags)
                    }.onFailure{Toast.makeText(a,"Could not switch launcher icon",1).show()}
                    dialog.dismiss()
                }
            }
            box.addView(row,-1,-2)
        }
        dialog.show()
    }
}

internal object Updates{
    private val executor=Executors.newSingleThreadExecutor()
    private val repoPattern=Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}")
    private val versionPattern=Regex("v?([0-9]{1,8})[.]([0-9]{1,8})[.]([0-9]{1,8})")
    fun newer(tag:String,current:String):Boolean{
        fun parts(s:String)=versionPattern.matchEntire(s)?.groupValues?.drop(1)?.map(String::toInt)
        val remote=parts(tag)?:return false
        val local=parts(current.substringBefore("-rc."))?:return false
        for(i in remote.indices)if(remote[i]!=local[i])return remote[i]>local[i]
        return current.contains("-rc.")
    }
    private fun repo(a:Activity)=a.prefs().getString("updateRepo",a.getString(R.string.release_repo)).orEmpty()
    fun dialog(a:Activity){
        val field=EditText(a).apply{setSingleLine();hint="Owner/repository";setText(repo(a))}
        val auto=CheckBox(a).apply{text="Check on launch, at most once a day";isChecked=a.prefs().getBoolean("autoCheck",false)}
        val box=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;addView(field);addView(auto)}
        val d=ActionDialog(a).setTitle("GitHub updates").setMessage("Checks the latest public release on GitHub. Opens the release page for manual installation.")
            .setView(box).setPositiveButton("Check now",null).setNeutralButton("Save",null).setNegativeButton("Cancel",null).show()
        for(which in listOf(-1,-3))d.getButton(which).setOnClickListener{
            val value=field.text.toString().trim()
            if(!repoPattern.matches(value)){field.error="Use owner/repository";return@setOnClickListener}
            a.prefs().edit().putString("updateRepo",value).putBoolean("autoCheck",auto.isChecked).apply()
            d.dismiss()
            if(which == -1)checkNow(a,value,true)
        }
    }
    fun onLaunch(a:Activity){
        val elapsed=System.currentTimeMillis()-a.prefs().getLong("lastCheck",0)
        if(a.prefs().getBoolean("autoCheck",false) && elapsed !in 0L until 86400000L)checkNow(a,repo(a),false)
    }
    private fun checkNow(a:Activity,repo:String,manual:Boolean){
        if(!repoPattern.matches(repo))return
        a.prefs().edit().putLong("lastCheck",System.currentTimeMillis()).apply()
        executor.execute{
            val tag=runCatching{
                val http=URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpsURLConnection
                try{
                    http.instanceFollowRedirects=false;http.connectTimeout=8000;http.readTimeout=8000
                    http.setRequestProperty("User-Agent","Zwielicht-RSS")
                    check(http.responseCode==200)
                    val data=java.io.ByteArrayOutputStream()
                    http.inputStream.use{stream->
                        val buf=ByteArray(8192)
                        while(true){
                            val n=stream.read(buf)
                            if(n<0)break
                            require(data.size()+n<=1048576)
                            data.write(buf,0,n)
                        }
                    }
                    JSONObject(data.toString("UTF-8")).getString("tag_name").also{require(versionPattern.matches(it))}
                }finally{http.disconnect()}
            }.getOrNull()
            a.runOnUiThread{
                if(a.isFinishing || a.isDestroyed)return@runOnUiThread
                val version=a.packageManager.getPackageInfo(a.packageName,0).versionName.orEmpty()
                if(tag!=null && newer(tag,version)){
                    val preview=if(a.packageName.endsWith(".preview"))" Production installs separately. Export a portable backup first." else ""
                    ActionDialog(a).setTitle("Zwielicht RSS $tag").setMessage("A newer version is available from $repo.$preview")
                        .setNegativeButton("Later",null).setPositiveButton("Open GitHub"){_,_->
                            runCatching{a.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/$repo/releases/tag/$tag")))}
                                .onFailure{Toast.makeText(a,"Browser unavailable",1).show()}
                        }.show()
                }else if(manual)Toast.makeText(a,if(tag==null)"No release found. Check the repository and connection." else "Up to date · $version",1).show()
            }
        }
    }
}
