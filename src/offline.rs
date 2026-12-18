// Derive the cache from durable bookmarks, independent of the current feed list.
use super::*;
pub(super) fn plan(state: &V, videos: bool) -> Result<V, String> {
    let mut saved: Vec<_> = state["saved"]
        .as_object()
        .ok_or("Invalid library")?
        .values()
        .collect();
    saved.sort_by_key(|p| std::cmp::Reverse(p["time"].as_i64()));
    let mut seen = HashSet::new();
    let mut files = vec![];
    let mut skipped = 0;
    for post in saved {
        for item in array(&post["media"]) {
            let video = s(&item["type"]) == "video";
            if video && !s(&item["poster"]).is_empty() {
                let poster = json!({"url":item["poster"],"type":"image"});
                if let Ok(spec) = download::plan(&poster, 0) {
                    if seen.insert(spec["url"].clone()) {
                        files.push(spec);
                    }
                }
            }
            if video && !videos {
                continue;
            }
            match download::plan(item, 0) {
                Ok(spec) => {
                    if seen.insert(spec["url"].clone()) {
                        files.push(spec);
                    }
                }
                Err(_) => skipped += 1,
            }
        }
    }
    Ok(json!({"files":files,"unsupported":skipped}))
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn newest_first_shared_poster() {
        let state = json!({"saved":{"a":{"time":1,"media":[{"type":"image","url":"https://x.org/a.jpg"},{"type":"image","url":"https://x.org/b.png"}]},"b":{"time":2,"media":[{"type":"video","poster":"https://x.org/b.png","url":"https://x.org/v.mp4?sig=123"}]}}});
        let plan1 = plan(&state, false).unwrap();
        assert_eq!(array(&plan1["files"]).len(), 2);
        assert_eq!(plan1["files"][0]["url"], "https://x.org/b.png");
        assert_eq!(
            plan(&state, true).unwrap()["files"][1]["url"],
            "https://x.org/v.mp4?sig=123"
        );
    }
    #[test]
    fn excludes_streams_and_insecure_links() {
        let state = json!({"saved":{"p":{"media":[{"type":"video","url":"https://a.org/x.m3u8"},{"type":"image","url":"http://a.org/x.jpg"}]}}});
        let p = plan(&state, true).unwrap();
        assert_eq!(p["files"], json!([]));
        assert_eq!(p["unsupported"], 2);
    }
}
