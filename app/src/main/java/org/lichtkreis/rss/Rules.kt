package org.lichtkreis.rss

import android.app.*
import android.content.Context
import android.text.InputFilter
import android.widget.*
import org.json.*

internal object Rules {
    fun active(c:Context)=JSONObject(c.prefs().getString("filter","{}")!!)
    fun global(c:Context)=JSONObject(c.prefs().getString("mutes","{}")!!)
    fun current(c:Context)=active(c).apply{
        val g=global(c)
        for(k in listOf("muted","blocked"))put(k,g.optString(k))
        put("oldest",c.prefs().getBoolean("oldest",false))
    }
    fun label(c:Context):String{
        val r=current(c)
        return r.optString("name").ifBlank{
            if(listOf("authors","terms","blocked","muted").any{r.optString(it).isNotBlank()} ||
                r.optBoolean("unread") || r.optString("kind","all")!="all")"filters •" else "filters"
        }+if(r.optBoolean("oldest"))" ↑" else " ▾"
    }
    fun open(c:Activity,refresh:()->Unit){
        val prefs=c.prefs()
        val saved=JSONArray(prefs.getString("collections","[]")).objects().toMutableList()
        val current=active(c)
        fun apply(r:JSONObject){
            prefs.edit().putString("filter",r.toString()).putString("collections",JSONArray(saved).toString()).apply()
            refresh()
        }
        fun editor(rule:JSONObject,mutes:Boolean=false){
            val pad=(20*c.resources.displayMetrics.density).toInt()
            val body=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;setPadding(pad,0,pad,pad)}
            fun field(label:String,key:String):EditText{
                val fieldId=android.view.View.generateViewId()
                body.addView(TextView(c).apply{labelFor=fieldId;text=c.uiTitle(label);setTextColor(Metro.load(c).accent);setPadding(0,pad/2,0,0)})
                return EditText(c).apply{
                    id=fieldId;isSingleLine=true;filters=arrayOf(InputFilter.LengthFilter(if(key=="name")40 else 500))
                    setText(rule.optString(key));body.addView(this,-1,-2)
                }
            }
            val dialog=ActionDialog(c).setView(ScrollView(c).apply{addView(body)})
                .setNegativeButton("cancel",null)
            if(mutes){
                val words=field("Words or phrases, comma separated","muted")
                val authors=field("Authors, comma separated","blocked")
                body.addView(TextView(c).apply{text="Applies to all sections and new alerts. Clear both fields to unmute."})
                dialog.setTitle("mute rules").setPositiveButton("apply"){_,_->
                    val g=JSONObject().put("muted",words.text.toString()).put("blocked",authors.text.toString())
                    prefs.edit().putString("mutes",g.toString()).apply();refresh()
                }.show();return
            }
            val name=field("Collection name · optional","name")
            val terms=field("Post must contain all these words","terms")
            val authors=field("Any author · separate handles with commas","authors")
            val types=listOf("all","photos","videos","text")
            val kind=Spinner(c).apply{
                adapter=ArrayAdapter(c,android.R.layout.simple_spinner_dropdown_item,types.map{c.uiTitle(it)})
                setSelection(types.indexOf(rule.optString("kind")).coerceAtLeast(0))
            }
            kind.id=android.view.View.generateViewId()
            body.addView(TextView(c).apply{text=c.uiTitle("post type");labelFor=kind.id;setTextColor(Metro.load(c).accent);setPadding(0,pad/2,0,0)})
            body.addView(kind,-1,pad*3)
            val unread=CheckBox(c).apply{text="Unread only";isChecked=rule.optBoolean("unread")}
            body.addView(unread)
            body.addView(TextView(c).apply{text="Named collections are saved and update as posts arrive. Leave the name empty for a temporary filter."})
            val original=rule.optString("name")
            if(original.isNotBlank())dialog.setNeutralButton("delete"){_,_->
                saved.removeAll{it.optString("name")==original};apply(JSONObject())
            }
            val d=dialog.setTitle("smart collection").setPositiveButton("apply",null).show()
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val title=name.text.toString().trim()
                if(saved.any{it.optString("name")!=original && it.optString("name").equals(title,true)}){
                    name.error="Name already used";return@setOnClickListener
                }
                val result=JSONObject().put("name",title).put("terms",terms.text.toString())
                    .put("authors",authors.text.toString()).put("kind",types[kind.selectedItemPosition]).put("unread",unread.isChecked)
                if(title.isNotBlank()){
                    saved.removeAll{it.optString("name")==original};saved.add(result)
                }
                apply(result);d.dismiss()
            }
        }
        val old=prefs.getBoolean("oldest",false)
        val menu=listOf("clear collection","new collection","edit active filter","mute words & authors",
            if(old)"switch to newest first" else "switch to oldest first")+saved.map{"◇   "+it.getString("name")}
        ActionDialog(c).setTitle("filters & collections").setItems(menu.toTypedArray()){_,i->
            when(i){
                0->apply(JSONObject())
                1->editor(JSONObject())
                2->editor(current)
                3->editor(global(c),true)
                4->{prefs.edit().putBoolean("oldest",!old).apply();refresh()}
                else->apply(saved[i-5])
            }
        }.show()
    }
}
