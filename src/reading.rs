// Reading state is independent of replaceable feed snapshots.
use super::*;
use std::path::Path;
use std::sync::Mutex;
static WRITER: Mutex<()> = Mutex::new(());

pub(super) fn key(post: &V) -> String {
    status(s(&post["link"]))
        .map(|(_, id)| format!("status:{id}"))
        .unwrap_or_else(|| json!([s(&post["origin"]), s(&post["id"])]).to_string())
}

pub(super) fn update(mut req: V) -> Result<V, String> {
    let _guard = WRITER.lock().map_err(|_| "Reading state unavailable")?;
    let path = s(&req["library"]).to_owned();
    if path.is_empty() {
        return Err("Missing state path".into());
    }
    let path = Path::new(&path);
    let mut state = load(path)?;
    let posts = if req["posts"].is_array() {
        req["posts"]
            .take()
            .as_array_mut()
            .map(std::mem::take)
            .unwrap_or_default()
    } else {
        vec![req["post"].take()]
    };
    // A batch does one pass over the read history and one atomic file write.
    let mut changes = 0_u64;
    let mut touched = HashSet::<String>::new();
    let mut append = Vec::new();
    let existing: HashSet<String> = if req["field"] == "read" {
        array(&state["read"])
            .iter()
            .map(|v| s(v).to_owned())
            .collect()
    } else {
        HashSet::new()
    };
    for mut post in posts {
        let copies = post["copies"].take();
        if let Some(obj) = post.as_object_mut() {
            obj.remove("copies");
        }
        if s(&post["id"]).is_empty() {
            return Err("Missing article ID".into());
        }
        let id = key(&post);
        let mut ids = vec![id.clone()];
        ids.extend(
            array(&copies)
                .iter()
                .filter_map(V::as_str)
                .map(str::to_owned),
        );
        match s(&req["field"]) {
            "saved" => {
                let saved = state["saved"]
                    .as_object_mut()
                    .ok_or("Invalid saved articles")?;
                if req["value"] == true && !ids.iter().any(|k| saved.contains_key(k)) {
                    changes += 1;
                }
                if req["value"] == true {
                    let object = post.as_object_mut().ok_or("Invalid article")?;
                    for k in ["card", "saved", "read"] {
                        object.remove(k);
                    }
                    saved.insert(id.clone(), post);
                } else {
                    for k in ids {
                        saved.remove(&k);
                    }
                }
            }
            "read" => {
                let enabled = req["value"] == true;
                if enabled
                    && !ids
                        .iter()
                        .any(|id| existing.contains(id) || touched.contains(id))
                {
                    changes += 1;
                }
                for id in ids {
                    if touched.insert(id.clone()) && enabled {
                        append.push(V::String(id));
                    }
                }
            }
            _ => return Err("Unknown reading action".into()),
        }
    }
    if !touched.is_empty() {
        let read = state["read"].as_array_mut().ok_or("Invalid read history")?;
        read.retain(|k| !touched.contains(s(k)));
        read.extend(append);
        if read.len() > 10000 {
            read.drain(..read.len() - 10000);
        }
    }
    if changes > 0 {
        if let Some(day) = req["day"].as_str().filter(|v| v.len() == 10) {
            let field = s(&req["field"]);
            let n = state["activity"][day][field].as_u64().unwrap_or(0);
            state["activity"][day][field] = json!(n + changes);
            if let Some(days) = state["activity"].as_object_mut() {
                while days.len() > 90 {
                    let oldest = days.keys().min().unwrap().clone();
                    days.remove(&oldest);
                }
            }
        }
    }
    cache::save(path, &state)?;
    Ok(json!({"ok":true}))
}

pub(super) fn load(path: &Path) -> Result<V, String> {
    if !path.exists() {
        return Ok(json!({"saved":{},"read":[]}));
    }
    let data = std::fs::read(path).map_err(|e| e.to_string())?;
    let state: V = serde_json::from_slice(&data).map_err(|_| "Invalid reading state")?;
    if !state["read"].is_array() || !state["saved"].is_object() {
        return Err("Invalid reading state".into());
    }
    Ok(state)
}

fn matches(post: &V, words: &[&str]) -> bool {
    if words.is_empty() {
        return true;
    }
    let mut fields = String::new();
    if s(&post["displayName"]).is_empty() {
        fields.push_str(identity::known(&identity::handle(post)));
        fields.push(' ');
    }
    for key in ["channel", "author", "displayName", "handle", "title", "text", "link"] {
        fields.push_str(s(&post[key]));
        fields.push(' ');
    }
    for link in array(&post["links"]) {
        fields.push_str(s(&link["label"]));
        fields.push(' ');
        fields.push_str(s(&link["url"]));
        fields.push(' ');
    }
    let fields = fields.to_lowercase();
    words.iter().all(|word| fields.contains(word))
}

// Only strip well-known tracking fields. Preserve content query parameters,
// hash routes and distinct status IDs even when their captions are identical.
fn fingerprint(p: &V) -> Option<String> {
    if status(s(&p["link"])).is_some() {
        return None;
    }
    if let Ok(mut url) = Url::parse(s(&p["link"])) {
        if matches!(url.scheme(), "https" | "http") {
            let mut fields: Vec<_> = url
                .query_pairs()
                .filter(|(key, _)| {
                    let k = key.to_ascii_lowercase();
                    !k.starts_with("utm_")
                        && !matches!(
                            k.as_str(),
                            "fbclid" | "gclid" | "mc_cid" | "mc_eid" | "msclkid"
                        )
                })
                .map(|(k, v)| (k.into_owned(), v.into_owned()))
                .collect();
            fields.sort();
            url.set_query(None);
            if !fields.is_empty() {
                url.query_pairs_mut().extend_pairs(fields);
            }
            if url.path() != "/" || url.query().is_some() {
                return Some(format!("url:{url}"));
            }
        }
    }
    let author = first(identity::handle(p), s(&p["author"]).to_lowercase());
    let text = s(&p["text"])
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
        .to_lowercase();
    let time = p["time"].as_i64().unwrap_or_default();
    (time > 0 && !author.is_empty() && text.chars().count() >= 80)
        .then(|| format!("text:{}:{}:{}", author.to_lowercase(), time, text))
}
#[cfg(test)]
pub(super) fn timeline(input: &V) -> V {
    assemble(input.clone())
}

// The JNI request owns the parsed snapshots. Move each accepted row out of
// them so its strings, media and metrics are never duplicated for the card.
pub(super) fn assemble(mut input: V) -> V {
    let feeds = input["feeds"].take();
    let widget = input["widget"] == true;
    let mode = s(&input["mode"]);
    let rules = filters::Rules::new(&input["rules"]);
    let channel = s(&input["channel"]);
    let query = s(&input["query"]).to_lowercase();
    let words: Vec<_> = query.split_whitespace().collect();
    let state = &input["state"];
    let read: HashSet<_> = array(&state["read"]).iter().map(s).collect();
    let saved = state["saved"].as_object();
    let mut channels = std::collections::BTreeSet::new();
    let mut unique = HashSet::new();
    let mut rows = vec![];
    let mut clusters = std::collections::HashMap::<String, usize>::new();
    let mut candidates: Vec<(V, Vec<String>)> = vec![];
    // Cross-source fingerprinting is redundant when all rows share a feed.
    // GUID/status deduplication remains in effect for every timeline.
    let cross_source = input["rules"]["deduplicate"] != false && mode != "saved" && {
        let mut origins = array(&feeds).iter().flat_map(array).map(|p| &p["origin"]);
        origins.next().is_some_and(|first| origins.any(|value| value != first))
    };
    let into_rows = |value| match value {
        V::Array(rows) => rows,
        _ => Vec::new(),
    };
    let live = into_rows(feeds).into_iter().flat_map(into_rows);
    let snapshots = saved.filter(|_| mode == "saved").into_iter().flat_map(|map| map.values());
    let origins: HashSet<_> = array(&input["origins"]).iter().map(s).collect();
    for post in live.chain(snapshots.cloned()) {
        let p = &post;
        if input["origins"].is_array() && !origins.contains(s(&p["origin"])) {
            continue;
        }
        let name = s(&p["channel"]);
        if !name.is_empty() {
            channels.insert(name.to_owned());
        }
        if (!channel.is_empty() && channel != name)
            || !filters::content(p,s(&input["content"]))
            || (mode == "media" && array(&p["media"]).is_empty())
        {
            continue;
        }
        let id = key(p);
        if !matches(p, &words) || !rules.allows(p, false) || !unique.insert(id.clone()) {
            continue;
        }
        if cross_source {
            if let Some(sig) = fingerprint(p) {
                let pos = *clusters.entry(sig).or_insert(candidates.len());
                if let Some((representative, ids)) = candidates.get_mut(pos) {
                    if p["origin"] != representative["origin"] {
                        if array(&p["media"]).len() > array(&representative["media"]).len() {
                            *representative = post;
                        }
                        ids.push(id);
                        continue;
                    }
                }
            }
        }
        candidates.push((post, vec![id]));
    }
    drop(unique);
    drop(clusters);
    let mut unread = 0;
    for (mut row, ids) in candidates {
        let is_read = ids.iter().any(|id| read.contains(id.as_str()));
        let is_saved = saved.is_some_and(|m| ids.iter().any(|id| m.contains_key(id)));
        if (mode == "unread" && is_read)
            || (mode == "saved" && !is_saved)
            || (is_read && input["rules"]["unread"] == true)
        {
            continue;
        }
        if !is_read { unread += 1; }
        if let Some(obj) = row.as_object_mut() {
            obj.remove("copies");
        }
        if ids.len() > 1 {
            row["copies"] = json!(ids);
        }
        if !widget { row["card"] = preview::card(&row); }
        row["read"] = json!(is_read);
        row["saved"] = json!(is_saved);
        rows.push(row);
    }
    rows.sort_by_key(|p| std::cmp::Reverse(p["time"].as_i64()));
    identity::resolve(&mut rows);
    if !widget { filters::portraits(&mut rows); }
    if input["rules"]["oldest"] == true {
        rows.sort_by_key(|p| p["time"].as_i64());
    }
    if widget {
        // Resolve names on the complete sorted set, then cross JNI with
        // only as many compact cards as the largest widget needs.
        rows.truncate(input["widgetLimit"].as_u64().unwrap_or(2).clamp(1, 24) as usize);
        for row in &mut rows {
            let files = array(&row["media"]);
            let cover = files.iter().map(preview::cover).find(|s| !s.is_empty()).unwrap_or("");
            let kind = if files.iter().any(|m| s(&m["type"]).starts_with("video")) {
                "Video"
            } else if files.len() > 1 { "Gallery" } else if files.is_empty() { "" } else { "Image" };
            let thumb = V::String(cover.to_owned());
            row["thumb"] = thumb;
            row["kind"] = V::String(kind.into());
            let title = s(&row["title"]);
            let snippet: String = (if title.is_empty() { s(&row["text"]) } else { title })
                .chars().take(145).collect();
            row["text"] = V::String(snippet);
            if let Some(obj) = row.as_object_mut() {
                obj.retain(|k, _| matches!(k.as_str(), "id" | "origin" | "displayName" | "channel" | "author" | "text" | "read" | "time" | "thumb" | "kind"));
            }
        }
    }
    let mut result = json!({"channels":channels,"unread":unread});
    result["rows"] = V::Array(rows);
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn widget_counts_filtered_rows_and_keeps_tap_targets() {
        let posts: Vec<V> = (0..20).map(|i| json!({"id":i.to_string(),"origin":"feed",
            "author":"@studio","time":i,"text":"東京".repeat(140),"media":[],"channel":"Art"})).collect();
        let mut req = json!({"feeds":[posts],"state":{"read":[key(&posts[19])]},"mode":"latest","widget":true});
        let head = timeline(&req);
        assert_eq!(head["unread"], 19);
        assert_eq!(head["rows"][0]["id"],"19");
        assert_eq!(head["rows"][0]["read"],true);
        assert_eq!(head["rows"][1]["origin"],"feed");
        assert_eq!(array(&head["rows"]).len(),2);
        assert!(head["rows"][0]["card"].is_null());
        assert_eq!(s(&head["rows"][0]["text"]).chars().count(),145);
        req["widgetLimit"]=json!(12);
        assert_eq!(array(&timeline(&req)["rows"]).len(),12);
        req["rules"]=json!({"oldest":true,"unread":true});
        assert_eq!(timeline(&req)["rows"][0]["id"],"0");
        req["query"]=json!("missing");
        assert_eq!(timeline(&req)["unread"],0);
    }
    #[test]
    fn resizable_widget_bounds_projection_and_selects_video_poster() {
        let posts: Vec<V> = (0..50).map(|i| json!({"id":i.to_string(),"time":i,
            "media":[{"type":"video","url":"movie.mp4","poster":"frame.jpg"}]})).collect();
        let head=timeline(&json!({"feeds":[posts],"mode":"latest","widget":true,"widgetLimit":999}));
        assert_eq!(array(&head["rows"]).len(),24);
        assert_eq!(head["unread"],50);
        assert_eq!(head["rows"][0]["thumb"],"frame.jpg");
        assert_eq!(head["rows"][0]["kind"],"Video");
        assert!(head["rows"][0]["media"].is_null());
    }
    fn sample() -> V {
        json!({"id":"1","channel":"Miresi","author":"@Artist","text":"First\nEdición 東京","media":[],"links":[{"label":"website","url":"https://example.org/photo"}]})
    }
    #[test]
    fn folder_limits_saved() {
        let mut post = sample();
        post["origin"] = json!("news");
        let mut input =
            json!({"state":{"saved":{(key(&post)):post}},"mode":"saved","origins":["art"]});
        assert_eq!(timeline(&input)["rows"], json!([]));
        input["origins"] = json!(["news"]);
        assert_eq!(array(&timeline(&input)["rows"]).len(), 1);
    }
    #[test]
    fn offline_search() {
        let mut q =
            json!({"feeds":[[sample()]],"query":"東京  @ARTIST EDICIÓN photo","channel":"Miresi"});
        assert_eq!(array(&timeline(&q)["rows"]).len(), 1);
        q["query"] = json!("missing");
        assert_eq!(array(&timeline(&q)["rows"]).len(), 0);
        q["query"] = json!("artist");
        q["channel"] = json!("other");
        assert_eq!(array(&timeline(&q)["rows"]).len(), 0);
    }
    #[test]
    fn reading_cycle() {
        let path = std::env::temp_dir().join(format!("reading-{}.json", std::process::id()));
        let _ = std::fs::remove_file(&path);
        let mut req = json!({"library":path,"post":sample(),"value":true,"field":"saved"});
        update(req.clone()).unwrap();
        req["field"] = json!("read");
        update(req.clone()).unwrap();
        let state = load(&path).unwrap();
        let q = json!({"mode":"saved","state":state,"feeds":[]});
        let row = &timeline(&q)["rows"][0];
        assert_eq!(row["read"], true);
        assert_eq!(row["saved"], true);
        assert_eq!(row["text"], sample()["text"]);
        let mut live = sample();
        live["text"] = json!("updated");
        let mut q = json!({"mode":"saved","state":state,"feeds":[[live]]});
        assert_eq!(timeline(&q)["rows"][0]["text"], "updated");
        q["mode"] = json!("unread");
        assert_eq!(timeline(&q)["rows"], json!([]));
        req["value"] = json!(false);
        update(req.clone()).unwrap();
        req["field"] = json!("saved");
        update(req).unwrap();
        assert_eq!(load(&path).unwrap(), json!({"saved":{},"read":[]}));
        std::fs::remove_file(path).unwrap();
    }
    #[test]
    fn identity() {
        let mut a = sample();
        let mut b = sample();
        a["origin"] = json!("a");
        b["origin"] = json!("b");
        assert_ne!(key(&a), key(&b));
        a["link"] = json!("https://x.com/user/status/123");
        b["link"] = json!("https://mirror.example/user/status/123");
        assert_eq!(key(&a), key(&b));
    }
}

#[test]
fn cross_feed() {
    let mut req = json!({"feeds":[[{"origin":"a","id":"1","link":"https://example.org/post?id=7&utm_campaign=a"}],[{"origin":"b","id":"2","link":"https://example.org/post?fbclid=x&id=7"},{"origin":"b","id":"3","link":"https://example.org/post?id=8"}]]});
    assert_eq!(array(&timeline(&req)["rows"]).len(), 2);
    req["state"]["read"] = json!([key(&req["feeds"][0][0])]);
    req["mode"] = json!("unread");
    assert_eq!(array(&timeline(&req)["rows"]).len(), 1);
    req["rules"]["deduplicate"] = json!(false);
    assert_eq!(array(&timeline(&req)["rows"]).len(), 2);
}

#[test]
fn same_text_conservative() {
    let a = json!({"origin":"a","id":"a","author":"@writer","time":1700010000000_i64,"text":"Hello  world. ".repeat(10)});
    let mut b = json!({"origin":"b","id":"b","author":"@Writer","time":1700010000000_i64,"text":"hello world. ".repeat(10)});
    assert_eq!(fingerprint(&a), fingerprint(&b));
    b["time"] = json!(1700010000001_i64);
    assert_ne!(fingerprint(&a), fingerprint(&b));
    b["text"] = json!("short");
    assert!(fingerprint(&b).is_none());
}
#[test]
fn batch_is_atomic() {
    let path = std::env::temp_dir().join(format!("zw-batch-{}.json", std::process::id()));
    let _ = std::fs::remove_file(&path);
    let mut request = json!({"library":path,"day":"2026-12-17","field":"read","value":true,"posts":[{"id":"a"},{"id":"b"}]});
    update(request.clone()).unwrap();
    update(request.clone()).unwrap();
    let before = load(&path).unwrap();
    assert_eq!(array(&before["read"]).len(), 2);
    assert_eq!(before["activity"]["2026-12-17"]["read"], 2);
    request["value"] = json!(false);
    request["posts"][1] = json!({});
    assert!(update(request).is_err());
    assert_eq!(before, load(&path).unwrap());
    std::fs::remove_file(path).unwrap();
}
