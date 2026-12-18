// Check on disk before installing a backup. A large JSON document never
// has to be copied through a JVM string.
use super::*;
pub(super) fn valid_post(p: &V) -> bool {
    if !p.is_object() || s(&p["id"]).is_empty() || !p["media"].is_array() {
        return false;
    }
    let web =
        |value: &V| value.is_null() || s(value).is_empty() || s(value).starts_with("https://");
    web(&p["avatar"])
        && array(&p["media"]).iter().all(|m| {
            m.is_object()
                && matches!(s(&m["type"]), "image" | "video" | "video-thumbnail")
                && s(&m["url"]).starts_with("https://")
                && web(&m["poster"])
        })
        && array(&p["links"])
            .iter()
            .all(|l| l.is_object() && web(&l["url"]))
}
pub(super) fn verify(input: &V) -> Result<V, String> {
    let path = std::path::Path::new(s(&input["path"]));
    let state: V = serde_json::from_reader(std::io::BufReader::new(
        std::fs::File::open(path).map_err(|_| "Missing backup data")?,
    ))
    .map_err(|_| "Invalid document")?;
    if input["feed"] == true {
        let posts = state["posts"].as_array().ok_or("Missing posts")?;
        if !posts.iter().all(valid_post) {
            return Err("Invalid cached post".into());
        }
        return Ok(json!({"count":posts.len()}));
    }
    let saved = state["saved"].as_object().ok_or("Missing bookmarks")?;
    let read = state["read"].as_array().ok_or("Missing history")?;
    if read.len() > 10000
        || !read.iter().all(V::is_string)
        || !saved.values().all(valid_post)
        || !(state["activity"].is_null()
            || state["activity"]
                .as_object()
                .is_some_and(|o| o.values().all(V::is_object)))
    {
        return Err("Invalid reading data".into());
    }
    Ok(json!({"saved":saved.len(),"read":read.len()}))
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn backup_urls() {
        assert!(valid_post(&json!({"id":"a","media":[]})));
        assert!(!valid_post(
            &json!({"id":"a","media":[{"type":"image","url":"file:///bad"}]})
        ));
    }
    #[test]
    #[ignore = "manual large-feed benchmark"]
    fn large_feed() {
        for size in [1000, 5000, 10000] {
            let mut times = Vec::new();
            for _ in 0..5 {
                let posts:Vec<V>=(0..size).map(|i|json!({"id":i.to_string(),"origin":"fixture","channel":"Studio","author":"@studio","time":1700000000000_i64+i,
            "text":"Behind the scenes in the studio. ".repeat(4),"metrics":{"likes":100},"media":if i%3==0{json!([{"type":"image","url":"https://example.org/photo.jpg"}])}else{json!([])}})).collect();
                let mut req = json!({"mode":"latest"});
                req["feeds"] = V::Array(vec![V::Array(posts)]);
                let start = std::time::Instant::now();
                let result = reading::assemble(req);
                assert_eq!(array(&result["rows"]).len(), size as usize);
                std::hint::black_box(serde_json::to_vec(&result).unwrap());
                times.push(start.elapsed().as_millis());
            }
            times.sort();
            let rss = std::fs::read_to_string("/proc/self/status").unwrap_or_default();
            println!(
                "benchmark {size} posts {:?} ms median {} ms {}",
                times,
                times[2],
                rss.lines().find(|l| l.starts_with("VmHWM:")).unwrap_or("")
            );
        }
    }
}
