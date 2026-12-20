// Project a small archive index from the unfiltered cache. Never infer a
// publication from a post author: an archive entry can be a repost.
use super::*;
use std::collections::BTreeMap;

fn label(v: &V) -> String {
    s(v).chars().filter(|c| !c.is_control()).take(120).collect()
}

fn avatar(v: &V) -> String {
    let raw = s(v);
    if raw.len() <= 2048 && raw.starts_with("https://") {
        if let Ok(u) = Url::parse(raw) {
            if u.has_host() && u.username().is_empty() && u.password().is_none() {
                return u.into();
            }
        }
    }
    String::new()
}

// Keep only the metadata used by the reader, including channels with no posts.
pub fn metadata(channels: &V) -> V {
    let mut result = serde_json::Map::new();
    if let Some(entries) = channels.as_object() {
        for (key, entry) in entries.iter().take(500) {
            let key = key.trim();
            if key.is_empty() || key.len() > 512 || key.chars().any(char::is_control) {
                continue;
            }
            let name = ["displayName", "display_name", "name", "title"]
                .iter()
                .map(|k| label(&entry[*k]))
                .find(|v| !v.is_empty())
                .unwrap_or_default();
            result.insert(
                key.to_owned(),
                json!({"name":name, "avatar":avatar(&entry["avatar"])}),
            );
        }
    }
    V::Object(result)
}

pub fn project(state: &V) -> V {
    if !state["posts"].is_array() {
        return V::Null;
    }
    let mut entries = BTreeMap::new();
    if let V::Object(map) = metadata(&state["directory"]) {
        for (key, value) in map {
            entries.insert(key, (value, 0u32));
        }
    }
    for post in array(&state["posts"]) {
        let key = s(&post["channel"]);
        if key.is_empty() {
            continue;
        }
        let (meta, count) = entries
            .entry(key.to_owned())
            .or_insert_with(|| (json!({"name":"","avatar":""}), 0));
        *count += 1;
        if s(&meta["avatar"]).is_empty() && !s(&post["avatar"]).is_empty() {
            let owner = match key {
                "NTE" => "NTE_GL",
                "ReCadence" => "ReCadence_EN",
                "Ananta" => "Ananta_EN",
                "Miresi" => "Miresi_en",
                _ => key.trim_start_matches('@'),
            };
            if identity::handle(post)
                .trim_start_matches('@')
                .eq_ignore_ascii_case(owner)
            {
                meta["avatar"] = V::String(avatar(&post["avatar"]));
            }
        }
    }
    V::Array(
        entries
            .into_iter()
            .map(|(key, (mut entry, count))| {
                entry["id"] = V::String(key);
                entry["count"] = json!(count);
                entry
            })
            .collect(),
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rc2_cache_needs_no_resync_and_ignores_repost_identity() {
        let old = json!({"posts":[
            {"channel":"MyriaSands","author":"@other","avatar":"https://example.org/other.jpg"},
            {"channel":"MyriaSands","author":"@MyriaSands","avatar":"https://example.org/m.jpg"}
        ]});
        let list = project(&old);
        assert_eq!(array(&list).len(), 1);
        assert_eq!(list[0]["id"], "MyriaSands");
        assert_eq!(list[0]["avatar"], "https://example.org/m.jpg");
        assert_eq!(list[0]["count"], 2);
        assert!(project(&V::Null).is_null());
    }

    #[test]
    fn declared_and_post_only_channels_survive_cache_roundtrip() {
        let raw = json!({"channels":{"Upcoming":{"name":"Coming soon","avatar":"file:///bad"},
            "MyriaSands":{"avatar":"https://example.org/brand.jpg"}},
            "posts":[{"id":"1","channel":"MyriaSands"},{"id":"2","channel":"Other"}]});
        let state =
            refresh(&json!({"url":"https://example.org/archive","body":raw.to_string()})).unwrap();
        let channels = project(&state);
        assert_eq!(array(&channels).len(), 3);
        assert_eq!(channels[0]["avatar"], "https://example.org/brand.jpg");
        assert_eq!(channels[1]["id"], "Other");
        assert_eq!(
            channels[2],
            json!({"id":"Upcoming","name":"Coming soon","avatar":"","count":0})
        );
        let next = refresh(
            &json!({"url":"https://example.org/archive","body":"{\"posts\":[]}","old":state}),
        )
        .unwrap();
        assert_eq!(project(&next), json!([]));
    }
}
