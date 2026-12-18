use super::*;
use std::collections::HashMap;

fn username(value: &str) -> Option<String> {
    let name = value.trim_start_matches('@');
    (!name.is_empty()
        && name.len() <= 30
        && name.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_'))
    .then(|| format!("@{name}"))
}
pub fn handle(p: &V) -> String {
    let author = s(&p["author"]);
    let raw = [
        s(&p["handle"]),
        s(&p["author"]["screen_name"]),
        s(&p["screen_name"]),
        s(&p["username"]),
    ];
    raw.into_iter()
        .filter(|v| !v.is_empty())
        .find_map(username)
        .or_else(|| author.starts_with('@').then(|| username(author)).flatten())
        .or_else(|| status(s(&p["link"])).and_then(|(n, _)| username(&n)))
        .unwrap_or_default()
}
pub fn supplied(p: &V) -> String {
    let author = s(&p["author"]);
    [
        s(&p["displayName"]),
        s(&p["display_name"]),
        s(&p["author_name"]),
        s(&p["author"]["name"]),
        author,
    ]
    .into_iter()
    .find(|n| !n.is_empty() && !n.starts_with('@'))
    .unwrap_or("")
    .chars()
    .take(100)
    .collect()
}
// Archive snapshot, 2026-12-17. Feed and enrichment names always take precedence.
// Public profile references are recorded in README.md.
pub fn known(handle: &str) -> &'static str {
    match handle.to_ascii_lowercase().as_str() {
        "@nte_gl" => "Neverness to Everness",
        "@ananta_en" => "Ananta",
        "@miresi_en" => "MIRESI: Invisible Future",
        "@recadence_en" => "RewindingCadence",
        "@secretfj520" => "緋潔",
        "@iaoseagrass" => "爻",
        "@recnepssais" => "SAIS",
        "@novelance" => "Novelance",
        "@tunmengtun" => "Kuuus",
        "@akuryox_ax" => "AX来咯",
        _ => "",
    }
}
pub fn resolve(rows: &mut [V]) {
    let mut names = HashMap::new();
    for row in rows.iter_mut() {
        let handle = handle(row);
        let name = supplied(row);
        if !handle.is_empty() && !name.is_empty() {
            names.entry(handle.to_lowercase()).or_insert(name);
        }
        row["handle"] = json!(handle);
    }
    for row in rows {
        let handle = s(&row["handle"]);
        let name = if handle.is_empty() {
            first(supplied(row), s(&row["channel"]).into())
        } else {
            names
                .get(&handle.to_lowercase())
                .cloned()
                .unwrap_or_else(|| known(handle).to_owned())
        };
        row["displayName"] = json!(name);
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn archived_and_reposted() {
        let mut rows = [
            json!({"channel":"NTE","author":"@NTE_GL"}),
            json!({"channel":"NTE","author":"@artist"}),
            json!({"link":"https://x.com/artist/status/123","author":"Artist Name"}),
            json!({"author":"@someone","channel":"NTE"}),
        ];
        resolve(&mut rows);
        assert_eq!(rows[0]["displayName"], "Neverness to Everness");
        assert_eq!(rows[1]["displayName"], "Artist Name");
        assert_eq!(rows[2]["handle"], "@artist");
        assert_eq!(rows[3]["displayName"], "");
    }
    #[test]
    fn nested_and_enriched() {
        let raw = r#"{"posts":[{"link":"https://x.com/user/status/123","author":{"name":"Example","screen_name":"user"},"text":"hello","date":"2026-12-17T06:00:12Z"}]}"#;
        let mut rows = parse(raw, &Url::parse("https://example.org/").unwrap()).unwrap();
        assert_eq!(rows[0]["displayName"], "Example");
        assert_eq!(rows[0]["time"], 1797487212000i64);
        enrich(
            &mut rows[0],
            &json!({"tweet":{"id":"123","author":{"name":"New Name","screen_name":"user"}}}),
        );
        assert_eq!(rows[0]["displayName"], "New Name");
    }
}
