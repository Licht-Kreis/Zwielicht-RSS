use super::*;

fn handle(p: &V) -> String {
    let author = s(&p["author"]).trim();
    let name = if author.is_empty() {
        status(s(&p["link"])).map(|x| x.0).unwrap_or_default()
    } else {
        author.into()
    };
    name.trim_start_matches('@').to_lowercase()
}
fn list(v: &V) -> Vec<String> {
    s(v).split([',', '\n'])
        .map(|x| x.trim().to_lowercase())
        .filter(|x| !x.is_empty())
        .collect()
}

pub(super) struct Rules {
    muted: Vec<String>,
    blocked: Vec<String>,
    authors: Vec<String>,
    terms: Vec<String>,
    kind: String,
    unread: bool,
}
impl Rules {
    pub fn new(v: &V) -> Self {
        Self {
            muted: list(&v["muted"]),
            blocked: list(&v["blocked"]),
            authors: list(&v["authors"]),
            terms: s(&v["terms"])
                .to_lowercase()
                .split_whitespace()
                .map(str::to_owned)
                .collect(),
            kind: s(&v["kind"]).to_owned(),
            unread: v["unread"] == true,
        }
    }
    pub fn allows(&self, p: &V, read: bool) -> bool {
        if self.unread && read {
            return false;
        }
        let media = array(&p["media"]);
        match self.kind.as_str() {
            "photos" if !media.iter().any(|m| m["type"] == "image") => return false,
            "videos" if !media.iter().any(|m| matches!(s(&m["type"]), "video" | "video-thumbnail")) => return false,
            "text" if !media.is_empty() => return false,
            _ => (),
        }
        if !self.blocked.is_empty() || !self.authors.is_empty() {
            let author = handle(p);
            let same = |name: &String| name.trim_start_matches('@') == author;
            if self.blocked.iter().any(same)
                || (!self.authors.is_empty() && !self.authors.iter().any(same))
            {
                return false;
            }
        }
        if self.muted.is_empty() && self.terms.is_empty() {
            return true;
        }
        let body = format!("{}\n{}", s(&p["title"]), s(&p["text"])).to_lowercase();
        !self.muted.iter().any(|word| body.contains(word))
            && self.terms.iter().all(|word| body.contains(word))
    }
}

pub(super) fn portraits(rows: &mut [V]) {
    let mut known = std::collections::HashMap::new();
    let identity = |p: &V| {
        let id = handle(p);
        if id.is_empty() {
            return None;
        }
        let scope = if status(s(&p["link"])).is_some() {
            ""
        } else {
            s(&p["origin"])
        };
        Some((scope.to_owned(), id))
    };
    for p in rows.iter() {
        if s(&p["avatar"]).starts_with("https://") {
            if let Some(key) = identity(p) {
                known.entry(key).or_insert_with(|| p["avatar"].clone());
            }
        }
    }
    if known.is_empty() { return; }
    for p in rows {
        if s(&p["avatar"]).is_empty() {
            if let Some(pic) = identity(p).and_then(|key| known.get(&key)) {
                p["avatar"] = pic.clone();
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn feed_icons() {
        let url = Url::parse("https://example.org/rss").unwrap();
        for raw in ["<rss><channel><image><url>/pic.png</url></image><item><title>Post</title></item></channel></rss>",
            "<feed><icon>/pic.png</icon><entry><title>Post</title></entry></feed>"]{
            let posts=xml(raw,&url).unwrap();
            assert_eq!(posts[0]["avatar"],"https://example.org/pic.png");
            assert_eq!(posts[0]["media"],json!([]));
        }
    }
    #[test]
    fn collections() {
        let p = json!({"text":"Café Summer","author":"@Artist","media":[{"type":"video"}]});
        let rules = Rules::new(
            &json!({"terms":"summer CAFÉ","authors":"other,artist","kind":"videos","unread":true}),
        );
        assert!(rules.allows(&p, false));
        assert!(!rules.allows(&p, true));
        for rule in [
            json!({"muted":"café summer,spoiler"}),
            json!({"authors":"art"}),
            json!({"blocked":"ARTIST"}),
            json!({"kind":"photos"}),
        ] {
            assert!(!Rules::new(&rule).allows(&p, false))
        }
    }
    #[test]
    fn sorted_portraits() {
        let mut req = json!({"feeds":[[{"id":"a","time":2,"author":"@A","avatar":"https://a.org/a.png"},{"id":"b","time":1,"author":"@a"},{"id":"c","time":3,"author":"@b"}]],"rules":{"oldest":true}});
        let r = reading::timeline(&req);
        assert_eq!(r["rows"][0]["id"], "b");
        assert_eq!(r["rows"][0]["avatar"], "https://a.org/a.png");
        assert!(r["rows"][2]["avatar"].is_null());
        req["rules"] = json!({"blocked":"a"});
        assert_eq!(array(&reading::timeline(&req)["rows"]).len(), 1);
    }
}

// Quick media filters are independent of smart collections. A poster-only
// movie is video content and must never turn a pure video post into a mix.
pub(super) fn content(p: &V, kind: &str) -> bool {
    if kind.is_empty() || kind == "all" {return true;}
    let files=array(&p["media"]);
    let image=files.iter().any(|m| m["type"]=="image");
    let movie=files.iter().any(|m| matches!(s(&m["type"]), "video" | "video-thumbnail"));
    match kind {
        "media" => image || movie,
        "images" => image && !movie,
        "movies" => movie && !image,
        "mixed" => image && movie,
        "text" => files.is_empty(),
        _ => true,
    }
}

#[test]
fn exclusive_media_types() {
    let examples = [
        (json!({ "media":[] }),"text"),
        (json!({ "media":[{"type":"image"}] }),"images"),
        (json!({ "media":[{"type":"video","poster":"still.jpg"}] }),"movies"),
        (json!({ "media":[{"type":"video-thumbnail"}] }),"movies"),
        (json!({ "media":[{"type":"image"},{"type":"video"}] }),"mixed"),
    ];
    for (post, matching) in examples {
        assert!(content(&post,"all"));
        assert_eq!(content(&post,"media"),matching!="text");
        for kind in ["images","movies","mixed","text"] {
            assert_eq!(content(&post,kind), matching==kind);
        }
    }
}
