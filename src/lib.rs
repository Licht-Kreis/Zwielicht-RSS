use jni::{
    objects::{JClass, JString},
    sys::jstring,
    JNIEnv,
};
use roxmltree::Node;
use scraper::{Html, Selector};
use serde_json::{json, Value as V};
use std::collections::HashSet;
use url::Url;

fn s(v: &V) -> &str {
    v.as_str().unwrap_or("").trim()
}
fn array(v: &V) -> &[V] {
    v.as_array().map(Vec::as_slice).unwrap_or_default()
}
fn safe(base: &Url, path: &str) -> String {
    if path.trim().is_empty() {
        return String::new();
    }
    base.join(path.trim())
        .ok()
        .filter(|u| {
            u.scheme() == "https"
                && u.has_host()
                && u.username().is_empty()
                && u.password().is_none()
        })
        .map(String::from)
        .unwrap_or_default()
}
fn media(out: &mut Vec<V>, base: &Url, raw: &str, kind: &str, poster: &str) {
    let mut u = safe(base, raw);
    if let Ok(parsed) = Url::parse(&u) {
        if parsed.path() == "/" {
            return;
        }
        if let Some(tail) = parsed.path().strip_prefix("/pic/") {
            let decoded = url::form_urlencoded::parse(format!("p={tail}").as_bytes())
                .next()
                .map(|(_, v)| v.into_owned())
                .unwrap_or_default();
            let path = decoded.trim_start_matches("https://");
            if path.starts_with("pbs.twimg.com/") || path.starts_with("video.twimg.com/") {
                u = safe(base, &format!("https://{path}"))
            } else if [
                "media/",
                "amplify_video_thumb/",
                "ext_tw_video_thumb/",
                "tweet_video_thumb/",
            ]
            .iter()
            .any(|k| path.starts_with(k))
            {
                u = safe(base, &format!("https://pbs.twimg.com/{path}"))
            }
        }
    }
    if u.is_empty() || out.len() >= 32 || out.iter().any(|m| m["url"] == u) {
        return;
    }
    let path = u.split(['?', '#']).next().unwrap_or("").to_lowercase();
    let ty = if [
        "amplify_video_thumb/",
        "ext_tw_video_thumb/",
        "tweet_video_thumb/",
    ]
    .iter()
    .any(|x| path.contains(x))
        || kind == "video-thumbnail"
    {
        "video-thumbnail"
    } else if kind.starts_with("video")
        || kind.contains("mpegurl")
        || [".mp4", ".webm", ".m3u8"].iter().any(|x| path.ends_with(x))
    {
        "video"
    } else if kind.starts_with("image")
        || [".jpg", ".jpeg", ".png", ".gif", ".webp", ".avif"]
            .iter()
            .any(|x| path.ends_with(x))
    {
        "image"
    } else {
        return;
    };
    out.push(json!({"type":ty,"url":u,"poster":safe(base,poster)}))
}
fn field(n: Node, name: &str) -> String {
    n.children()
        .find(|x| x.is_element() && x.tag_name().name() == name)
        .and_then(|x| x.text())
        .unwrap_or("")
        .trim()
        .into()
}
fn first(a: String, b: String) -> String {
    if a.is_empty() {
        b
    } else {
        a
    }
}
fn xml(raw: &str, base: &Url) -> Result<Vec<V>, String> {
    let doc = roxmltree::Document::parse_with_options(
        raw,
        roxmltree::ParsingOptions {
            nodes_limit: 120000,
            ..Default::default()
        },
    )
    .map_err(|_| "Invalid XML")?;
    let root = doc.root_element();
    if !matches!(root.tag_name().name(), "feed" | "rss" | "RDF") {
        return Err("Expected RSS or Atom".into());
    }
    let channel = root
        .children()
        .find(|x| x.has_tag_name("channel"))
        .unwrap_or(root);
    let name = first(
        field(channel, "title"),
        base.host_str().unwrap_or("").into(),
    );
    let logo=channel.children().find(|n|n.has_tag_name("image"))
        .map(|n|field(n,"url")).unwrap_or_default();
    let portrait=safe(base,&first(logo,first(field(channel,"icon"),field(channel,"logo"))));
    let selector = Selector::parse("img, video, video source, a[href]").unwrap();
    let mut out = vec![];
    for n in root
        .descendants()
        .filter(|x| x.has_tag_name("item") || x.has_tag_name("entry"))
        .take(500)
    {
        let mut link = field(n, "link");
        let mut files = vec![];
        for tag in n.descendants().filter(|x| x.is_element()) {
            let attr = |k| tag.attribute(k).unwrap_or("");
            match tag.tag_name().name() {
                "link" if attr("rel") == "enclosure" => {
                    media(&mut files, base, attr("href"), attr("type"), "")
                }
                "link" if link.is_empty() && matches!(attr("rel"), "" | "alternate") => {
                    link = attr("href").to_owned()
                }
                "content" | "enclosure" | "thumbnail" if !attr("url").is_empty() => {
                    let k = if tag.has_tag_name("thumbnail") {
                        "image"
                    } else if attr("type").is_empty() {
                        attr("medium")
                    } else {
                        attr("type")
                    };
                    media(&mut files, base, attr("url"), k, "")
                }
                _ => {}
            }
        }
        let link = safe(base, &link);
        let article = Url::parse(&link).unwrap_or_else(|_| base.clone());
        let body = ["encoded", "content", "description", "summary"]
            .iter()
            .map(|k| field(n, k))
            .find(|v| !v.is_empty())
            .unwrap_or_default();
        let html = Html::parse_fragment(
            &body
                .replace("<br>", "\n")
                .replace("<br/>", "\n")
                .replace("</p>", "\n</p>"),
        );
        let mut links = vec![];
        for el in html.select(&selector).take(128) {
            let attr = |k| el.value().attr(k).unwrap_or("");
            match el.value().name(){
 "a"=>links.push(json!({"url":safe(&article,attr("href")),"label":el.text().collect::<String>()})),
 "img"=>media(&mut files,&article,attr("src"),"image",""),
 _=>{let poster=el.ancestors().filter_map(scraper::ElementRef::wrap).find_map(|x|x.attr("poster")).unwrap_or(attr("poster"));media(&mut files,&article,attr("src"),"video",poster)}
 }
        }
        let text = html.root_element().text().collect::<String>();
        let author = first(
            field(n, "creator"),
            first(
                field(n, "author").trim().into(),
                n.children()
                    .find(|x| x.has_tag_name("author"))
                    .map(|x| field(x, "name"))
                    .unwrap_or_default(),
            ),
        );
        let date = first(
            field(n, "pubDate"),
            first(field(n, "published"), field(n, "updated")),
        );
        let id = first(field(n, "guid"), field(n, "id"));
        out.push(json!({"id":id,"channel":name,"avatar":portrait,"author":author,"title":field(n,"title"),"link":link,"text":text,"date":date,"media":files,"links":links}));
    }
    Ok(out)
}
fn status(link: &str) -> Option<(String, String)> {
    let u = Url::parse(link).ok()?;
    let mut path = u.path_segments()?;
    let name = path.next()?;
    if name.is_empty()
        || name.len() > 30
        || !name.bytes().all(|x| x.is_ascii_alphanumeric() || x == b'_')
        || path.next()? != "status"
    {
        return None;
    }
    let id = path.next()?;
    if id.is_empty() || id.len() > 22 || !id.bytes().all(|x| x.is_ascii_digit()) {
        return None;
    }
    Some((name.into(), id.into()))
}
fn stamp(date: &str) -> i64 {
    chrono::DateTime::parse_from_rfc2822(date)
        .or_else(|_| chrono::DateTime::parse_from_rfc3339(date))
        .map(|dt| dt.timestamp_millis())
        .unwrap_or(0)
}
const COUNTS: [&str; 5] = ["replies", "retweets", "quotes", "likes", "views"];
fn counts(v: &V) -> V {
    let mut result = json!({});
    for k in COUNTS {
        if let Some(n) = v[k].as_u64() {
            result[k] = json!(n)
        }
    }
    result
}
fn parse(raw: &str, base: &Url) -> Result<Vec<V>, String> {
    let raw = raw.trim_start_matches('\u{feff}').trim();
    let source = if raw.starts_with('{') {
        let mut doc: V = serde_json::from_str(raw).map_err(|_| "Invalid JSON")?;
        doc["posts"]
            .as_array_mut()
            .map(std::mem::take)
            .ok_or("Missing posts")?
    } else {
        xml(raw, base)?
    };
    let mut posts = vec![];
    let mut seen = HashSet::new();
    for p in source.iter().take(500).filter(|p| p.is_object()) {
        let link = safe(base, s(&p["link"]));
        let mut text = first(s(&p["text"]).into(), s(&p["title"]).into());
        let mut files = vec![];
        let mut links = vec![];
        for (i, b) in std::iter::once(p)
            .chain(array(&p["quotes"]).iter().take(4))
            .enumerate()
        {
            if i > 0 {
                text.push_str("\n\n❝ ");
                text.push_str(s(&b["text"]))
            }
            for m in array(&b["media"]) {
                media(
                    &mut files,
                    base,
                    s(&m["url"]),
                    s(&m["type"]),
                    s(&m["poster"]),
                )
            }
            for l in array(&b["links"]).iter().take(12) {
                let u = safe(base, s(&l["url"]));
                let label = s(&l["label"]);
                if !u.is_empty() && u != link && !matches!(label, "" | "Video") {
                    links.push(json!({"url":u,"label":label}))
                }
            }
        }
        let mut id = first(s(&p["id"]).into(), link.clone());
        if id.is_empty() {
            id = format!(
                "{}:{}",
                s(&p["date"]),
                text.chars().take(128).collect::<String>()
            )
        }
        if !seen.insert(id.clone()) {
            continue;
        }
        let mut fx = String::new();
        if let Some((user, tid)) = status(&link) {
            fx = format!("https://api.fxtwitter.com/{user}/status/{tid}")
        }
        posts.push(json!({"id":id,"text":text.chars().take(16000).collect::<String>(),"date":s(&p["date"]),"time":stamp(s(&p["date"])),"channel":s(&p["channel"]),"author":first(identity::handle(p),s(&p["author"]).into()),"displayName":identity::supplied(p),"handle":identity::handle(p),"link":link,"avatar":safe(base,s(&p["avatar"])),"metrics":counts(&p["metrics"]),"media":files,"links":links,"fx":fx}));
    }
    posts.sort_by_key(|p| std::cmp::Reverse(p["time"].as_i64()));
    Ok(posts)
}
// Only merge an enrichment response for the requested status.
fn enrich(post: &mut V, reply: &V) {
    let t = &reply["tweet"];
    let Some((_, id)) = status(s(&post["link"])) else {
        return;
    };
    if s(&t["id"]) != id && t["id"].as_u64().map(|x| x.to_string()) != Some(id) {
        return;
    }
    let base = Url::parse("https://pbs.twimg.com/").unwrap();
    let mut extra = vec![];
    for m in array(&t["media"]["videos"]) {
        let url = s(&m["url"]);
        if url.starts_with("https://video.twimg.com/") {
            media(&mut extra, &base, url, "video", s(&m["thumbnail_url"]))
        }
    }
    for m in array(&t["media"]["photos"]) {
        let url = s(&m["url"]);
        if url.starts_with("https://pbs.twimg.com/") {
            media(&mut extra, &base, url, "image", "")
        }
    }
    let files = post["media"].as_array_mut().unwrap();
    let videos = extra.iter().filter(|m| m["type"] == "video").count();
    if videos
        >= files
            .iter()
            .filter(|m| m["type"] == "video-thumbnail")
            .count()
    {
        files.retain(|m| m["type"] != "video-thumbnail")
    }
    for m in extra {
        if !files.iter().any(|o| o["url"] == m["url"]) {
            files.push(m)
        }
    }
    post["metrics"] = counts(t);
    let who=identity::handle(t);
    if !who.is_empty() && who.eq_ignore_ascii_case(&identity::handle(post)) && !identity::supplied(t).is_empty(){
        post["displayName"]=json!(identity::supplied(t));
    }
    let avatar = s(&t["author"]["avatar_url"]);
    if avatar.starts_with("https://pbs.twimg.com/") {
        post["avatar"] = json!(avatar)
    }
}
fn refresh(input: &V) -> Result<V, String> {
    let base = Url::parse(s(&input["url"])).map_err(|_| "Bad URL")?;
    if base.scheme() != "https" {
        return Err("HTTPS required".into());
    }
    let mut posts = parse(s(&input["body"]), &base)?;
    let old = &input["old"];
    let mut seen: Vec<String> = array(&old["seen"]).iter().map(|v| s(v).into()).collect();
    let known: HashSet<_> = seen.iter().cloned().collect();
    let mut fresh = vec![];
    let mut requests = vec![];
    for (i, p) in posts.iter_mut().enumerate() {
        let id = s(&p["id"]).to_owned();
        if !known.contains(&id) {
            if old.is_object() {
                fresh.push(i)
            }
            seen.push(id.clone());
        }
        if input["fx"] == true && !s(&p["fx"]).is_empty() && p["metrics"] == json!({}) {
            if let Some(prev) = array(&old["posts"])
                .iter()
                .find(|a| a["id"] == id && a["fx"] == p["fx"] && a["metrics"] != json!({}))
            {
                if s(&p["displayName"]).is_empty() && !s(&prev["displayName"]).is_empty(){p["displayName"]=prev["displayName"].clone();}
                for key in ["metrics", "avatar", "media"] {
                    p[key] = prev[key].clone()
                }
            } else {
                requests.push(i)
            }
        }
    }
    if seen.len() > 4000 {
        seen.drain(..seen.len() - 4000);
    }
    Ok(json!({"posts":posts,"seen":seen,"fresh":fresh,"requests":requests}))
}
mod identity;
mod discovery;
mod reading;
#[cfg(test)]
use reading::timeline;
mod cache;
mod portable;
mod download;
mod offline;
mod filters;
mod opml;
mod preview;
fn fetch(env: &mut JNIEnv, url: &str, tag: &str, short: bool) -> Result<V, String> {
    use jni::objects::JValue;
    let fail = |e: jni::errors::Error| e.to_string();
    let u = env.new_string(url).map_err(fail)?;
    let etag = env.new_string(tag).map_err(fail)?;
    let response = env
        .call_static_method(
            "org/lichtkreis/rss/Core",
            "download",
            "(Ljava/lang/String;Ljava/lang/String;Z)Ljava/lang/String;",
            &[
                JValue::Object(&u),
                JValue::Object(&etag),
                JValue::Bool(short as u8),
            ],
        )
        .map_err(fail)?
        .l()
        .map_err(fail)?;
    let raw: String = env
        .get_string(&JString::from(response))
        .map_err(fail)?
        .into();
    serde_json::from_str(&raw).map_err(|e| e.to_string())
}
#[no_mangle]
pub extern "system" fn Java_org_lichtkreis_rss_Core_run(
    mut env: JNIEnv,
    _: JClass,
    arg: JString,
) -> jstring {
    let input: String = match env.get_string(&arg) {
        Ok(v) => v.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    let result = serde_json::from_str(&input)
        .map_err(|e| e.to_string())
        .and_then(|input| {
            cache::dispatch(input, |url, tag, short| fetch(&mut env, url, tag, short))
        })
        .unwrap_or_else(|e| json!({"error":e}));
    env.new_string(result.to_string())
        .map(|v| v.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[cfg(test)]
mod tests {
    use super::*;
    const URL: &str = "https://example.org/feed";
    const RSS: &str = r#"<rss><channel><title>News</title><item><link>https://mirror.org/user/status/123</link><description><![CDATA[hello<img src="/pic/media%2Fa.jpg"><img src="/pic/ext_tw_video_thumb%2F1%2Fb.jpg"><img src="javascript:bad">]]></description></item></channel></rss>"#;
    #[test]
    fn gallery_and_identity() {
        let mut rows = parse(RSS, &Url::parse(URL).unwrap()).unwrap();
        let p = &mut rows[0];
        assert_eq!(p["media"][0]["url"], "https://pbs.twimg.com/media/a.jpg");
        assert_eq!(array(&p["media"]).len(), 2);
        enrich(p, &json!({"tweet":{"id":321,"likes":10}}));
        assert!(p["metrics"]["likes"].is_null());
        enrich(
            p,
            &json!({"tweet":{"id":"123","views":0,"media":{"videos":[{"url":"https://video.twimg.com/a.mp4"}]}}}),
        );
        assert_eq!(p["media"][1]["type"], "video");
        assert_eq!(p["metrics"]["views"], 0);
    }
    #[test]
    fn atom() {
        let rows=parse(r#"<feed xmlns="http://www.w3.org/2005/Atom"><entry><title>News</title><link href="/post"/><link rel="enclosure" href="/clip.m3u8"/></entry></feed>"#,&Url::parse(URL).unwrap()).unwrap();
        assert_eq!(rows[0]["media"][0]["type"], "video");
        assert_eq!(rows[0]["link"], "https://example.org/post");
    }
    #[test]
    fn baseline_and_dedup() {
        let mut req = json!({"url":URL,"body":RSS});
        let a = refresh(&req).unwrap();
        assert_eq!(a["fresh"], json!([]));
        req["old"] = a;
        req["body"] = json!(RSS.replace("123", "124"));
        let b = refresh(&req).unwrap();
        assert_eq!(b["fresh"], json!([0]));
        req["old"] = b;
        assert_eq!(refresh(&req).unwrap()["fresh"], json!([]));
    }
    #[test]
    fn invalid() {
        assert!(parse("<html/>", &Url::parse(URL).unwrap()).is_err())
    }
    #[test]
    fn snapshot() {
        let data = json!({"posts":[{"id":"a","date":"Wed, 16 Dec 2026 09:00:04 GMT","metrics":{"likes":89},"quotes":[{"text":"quote","media":[{"type":"image","url":"https://example.org/a.jpg"}]}]}]});
        let rows = parse(&data.to_string(), &Url::parse(URL).unwrap()).unwrap();
        assert_eq!(rows[0]["metrics"]["likes"], 89);
        assert!(rows[0]["time"].as_i64().unwrap() > 0);
        assert_eq!(
            array(&timeline(&json!({"mode":"media","feeds":[rows,rows]}))["rows"]).len(),
            1
        );
    }
    #[test]
    #[ignore]
    fn live_fixture() {
        let raw = std::fs::read_to_string(std::env::var("ARCHIVE_FILE").unwrap()).unwrap();
        let doc: V = serde_json::from_str(&raw).unwrap();
        let rows = parse(&raw, &Url::parse(URL).unwrap()).unwrap();
        assert_eq!(rows.len(), array(&doc["posts"]).len());
        assert!(rows.iter().all(portable::valid_post));
        for p in &rows {
            let org = array(&doc["posts"])
                .iter()
                .find(|o| o["id"] == p["id"])
                .unwrap();
            assert_eq!(counts(&org["metrics"]), p["metrics"]);
            assert!(array(&p["media"]).len() >= array(&org["media"]).len())
        }
        let mut resolved=rows.clone();
        identity::resolve(&mut resolved);
        println!("Resolved {} display names",resolved.iter().filter(|p|!s(&p["displayName"]).is_empty()).count());
        println!(
            "{} posts, {} videos, {} multi-attachment",
            rows.len(),
            rows.iter()
                .flat_map(|p| array(&p["media"]))
                .filter(|m| m["type"] == "video")
                .count(),
            rows.iter().filter(|p| array(&p["media"]).len() > 1).count()
        );
    }
}
