// Derived each time a timeline is requested so 0.1 caches need no migration.
use super::*;

fn abbreviate(n: u64) -> String {
    for (scale, unit) in [(1_000_000_000, "B"), (1_000_000, "M"), (1_000, "K")] {
        if n >= scale {
            let whole = n / scale;
            let tenth = (n % scale) * 10 / scale;
            if whole < 10 && tenth > 0 {
                return format!("{whole}.{tenth}{unit}");
            }
            return format!("{whole}{unit}");
        }
    }
    n.to_string()
}

pub(super) fn cover(media: &V) -> &str {
    if media["type"] == "video" {
        s(&media["poster"])
    } else {
        s(&media["url"])
    }
}

pub(super) fn card(post: &V) -> V {
    let files = array(&post["media"]);
    let index = files
        .iter()
        .position(|file| !cover(file).is_empty())
        .unwrap_or(0);
    let primary = files.get(index).unwrap_or(&V::Null);
    let video = s(&primary["type"]).starts_with("video");
    let caption = s(&post["text"])
        .split_whitespace()
        .take(64)
        .collect::<Vec<_>>()
        .join(" ");
    let source = first(s(&post["channel"]).into(), s(&post["author"]).into());
    let metrics = &post["metrics"];
    let summary = ["likes", "views"]
        .iter()
        .filter_map(|&key| {
            let n = metrics[key].as_u64()?;
            let noun = if n == 1 {
                key.trim_end_matches('s')
            } else {
                key
            };
            Some(format!("{} {noun}", abbreviate(n)))
        })
        .collect::<Vec<_>>()
        .join("  ·  ");
    // Reserve a stable footprint while thumbnails load. The gallery uses fit-center.
    let aspect = if video {
        16.0 / 9.0
    } else if files.len() > 1 {
        1.0
    } else {
        4.0 / 3.0
    };
    json!({"source":source,"caption":caption,"summary":summary,
        "index":index,"cover":cover(primary),"aspect":aspect,"video":video})
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn mixed_gallery() {
        let p = json!({"media":[{"type":"video","poster":""},{"type":"image","url":"https://example.org/a.png"}],"metrics":{"likes":0,"views":1800}});
        let c = card(&p);
        assert_eq!(c["index"], 1);
        assert_eq!(c["cover"], p["media"][1]["url"]);
        assert_eq!(c["summary"], "0 likes  ·  1.8K views");
        assert_eq!(c["aspect"], 1.0);
    }
    #[test]
    fn text_and_poster() {
        let p = json!({"author":"@name","text":" A\n  B  "});
        let c = card(&p);
        assert_eq!(c["caption"], "A B");
        assert_eq!(c["source"], "@name");
        assert_eq!(c["summary"], "");
        assert_eq!(c["cover"], "");
        let movie = card(
            &json!({"media":[{"type":"video","poster":"https://example.org/a.jpg","url":"https://example.org/a.mp4"}]}),
        );
        assert_eq!(movie["cover"], "https://example.org/a.jpg");
        assert_eq!(movie["video"], true);
    }
}
