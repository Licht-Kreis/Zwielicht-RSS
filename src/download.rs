// Keep the original signed URL intact. Only a fixed set of filename extensions
// is used, never a path supplied by the publisher.
use super::*;
pub(super) fn plan(item: &V, index: u64) -> Result<V, String> {
    let raw = s(&item["url"]);
    let url = Url::parse(raw).map_err(|_| "Invalid media URL")?;
    if url.scheme() != "https"
        || !url.has_host()
        || !url.username().is_empty()
        || url.password().is_some()
    {
        return Err("An HTTPS media link is required".into());
    }
    let kind = s(&item["type"]);
    let video = kind == "video";
    if !matches!(kind, "image" | "video" | "video-thumbnail") {
        return Err("Unsupported attachment".into());
    }
    let path = url.path().to_ascii_lowercase();
    let suffix = path
        .rsplit('/')
        .next()
        .and_then(|file| file.rsplit_once('.'))
        .map(|(_, v)| v)
        .unwrap_or("");
    let format = url
        .query_pairs()
        .find(|(k, _)| k == "format")
        .map(|(_, v)| v.to_ascii_lowercase())
        .unwrap_or_default();
    if matches!(suffix, "m3u" | "m3u8" | "mpd")
        || matches!(format.as_str(), "hls" | "m3u8" | "dash")
    {
        return Err("Streaming playlist · open the original post instead".into());
    }
    let ext = if suffix.is_empty() {
        format.as_str()
    } else {
        suffix
    };
    let (extension, mime) = match (video, ext) {
        (false, "jpg" | "jpeg" | "jfif") => ("jpg", "image/jpeg"),
        (false, "png") => ("png", "image/png"),
        (false, "webp") => ("webp", "image/webp"),
        (false, "gif") => ("gif", "image/gif"),
        (false, "avif") => ("avif", "image/avif"),
        (false, "heic") => ("heic", "image/heic"),
        (true, "mp4" | "m4v") => ("mp4", "video/mp4"),
        (true, "webm") => ("webm", "video/webm"),
        (true, "mov") => ("mov", "video/quicktime"),
        _ => return Err("No supported direct media file found".into()),
    };
    let label = if kind == "video-thumbnail" {
        "preview"
    } else if video {
        "video"
    } else {
        "image"
    };
    Ok(json!({"url":raw,"extension":extension,"mime":mime,
        "stem":format!("Zwielicht-{}-{:02}",label,index.saturating_add(1))}))
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn query_and_signature() {
        let u = "https://pbs.twimg.com/card_img/10/A?format=jpg&name=600x314&token=abc%20def";
        let p = plan(&json!({"url":u,"type":"image"}), 1).unwrap();
        assert_eq!(p["url"], u);
        assert_eq!(p["mime"], "image/jpeg");
        assert_eq!(p["stem"], "Zwielicht-image-02");
    }
    #[test]
    fn video_and_preview() {
        let v = json!({"url":"https://video.twimg.com/a.MP4?tag=27","poster":"https://example.org/p.jpg","type":"video"});
        let p = plan(&v, 0).unwrap();
        assert_eq!(p["url"], v["url"]);
        assert_eq!(p["extension"], "mp4");
        let mut still = v.clone();
        still["type"] = json!("video-thumbnail");
        still["url"] = v["poster"].clone();
        assert_eq!(plan(&still, 0).unwrap()["stem"], "Zwielicht-preview-01");
    }
    #[test]
    fn reject_unsafe_and_playlists() {
        for u in [
            "http://example.org/a.mp4",
            "file:///tmp/test.mp4",
            "https://user@example.org/a.mp4",
            "https://example.org/movie.m3u8?download=1",
            "https://example.org/file.apk",
            "https://example.org/v.mp4?format=hls",
        ] {
            assert!(plan(&json!({"url":u,"type":"video"}), 0).is_err());
        }
    }
    #[test]
    #[ignore]
    fn archive_downloads() {
        let doc: V =
            serde_json::from_slice(&std::fs::read(std::env::var("ARCHIVE_FILE").unwrap()).unwrap())
                .unwrap();
        let mut count = 0;
        for post in array(&doc["posts"]) {
            for (i, m) in array(&post["media"]).iter().enumerate() {
                if s(&m["url"]).contains(".m3u8") {
                    continue;
                }
                let spec = plan(m, i as u64).unwrap();
                assert_eq!(spec["url"], m["url"]);
                count += 1;
            }
        }
        assert!(count > 0);
        println!("Validated {count} attachment download plans");
    }
}

// Only request variants on the public photo endpoint. Signed and third-party
// URLs, video streams and poster URLs must survive byte-for-byte.
pub(super) fn quality(item: &V, size: &str) -> V {
    let mut result = item.clone();
    if s(&item["type"]) != "image" || !matches!(size, "medium" | "large" | "orig") {
        return result;
    }
    let Ok(mut url) = Url::parse(s(&item["url"])) else {
        return result;
    };
    if url.host_str() != Some("pbs.twimg.com")
        || !url.path().starts_with("/media/")
        || url
            .query_pairs()
            .any(|(key, _)| !matches!(key.as_ref(), "format" | "name"))
    {
        return result;
    }
    let path = url.path().trim_start_matches("/media/");
    let (id, format) = path
        .rsplit_once('.')
        .map(|(a, b)| (a, b.to_string()))
        .unwrap_or_else(|| {
            (
                path,
                url.query_pairs()
                    .find(|(key, _)| key == "format")
                    .map(|(_, v)| v.to_string())
                    .unwrap_or_default(),
            )
        });
    if id.is_empty()
        || !id
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')
        || !matches!(format.as_str(), "jpg" | "png" | "webp" | "jpeg")
    {
        return result;
    }
    let path = format!("/media/{id}");
    url.set_path(&path);
    url.set_query(None);
    url.query_pairs_mut()
        .append_pair("format", &format)
        .append_pair("name", size);
    result["url"] = json!(url.as_str());
    result
}

#[test]
fn photo_variants() {
    for raw in [
        "https://pbs.twimg.com/media/a-B.jpg",
        "https://pbs.twimg.com/media/a-B?format=jpg&name=small",
    ] {
        let item = json!({"type":"image","url":raw});
        assert_eq!(quality(&item, "source"), item);
        for size in ["medium", "large", "orig"] {
            let v = quality(&item, size);
            assert_eq!(
                plan(&v, 0).unwrap()["url"],
                format!("https://pbs.twimg.com/media/a-B?format=jpg&name={size}")
            );
        }
    }
    for raw in [
        "https://pbs.twimg.com/media/x.jpg?sig=test",
        "https://example.org/media/x.png",
        "https://pbs.twimg.com/card_img/x.jpg",
    ] {
        let item = json!({"type":"image","url":raw});
        assert_eq!(quality(&item, "orig"), item);
    }
}
