package org.lichtkreis.rss

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

// RSS GUIDs are unique only within the source feed.
internal fun JSONObject.readerKey()=optString("origin")+"|"+optString("id")
private val compact=DateTimeFormatter.ofPattern("dd MMM yyyy  HH:mm:ss",Locale.ENGLISH)
private val expanded=DateTimeFormatter.ofPattern("dd MMM yyyy  ·  HH:mm:ss  z",Locale.ENGLISH)
internal fun JSONObject.published(detail:Boolean=false,zone:ZoneId=ZoneId.systemDefault()):String{
    val value=optLong("time")
    if(value==0L)return optString("date").ifBlank{"Date unavailable"}
    return (if(detail)expanded else compact).format(Instant.ofEpochMilli(value).atZone(zone))
}
internal fun JSONObject.accountName()=optString("displayName").ifBlank{
    optString("author").takeUnless{it.startsWith("@")}.orEmpty().ifBlank{
        optString("channel").ifBlank{optJSONObject("card")?.optString("source").orEmpty().ifBlank{"Post"}}
    }
}
internal fun JSONObject.accountHandle()=optString("handle").ifBlank{optString("author").takeIf{it.startsWith("@")}.orEmpty()}
