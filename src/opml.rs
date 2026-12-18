// Only subscription metadata is portable. Cached stories, read history, error
// messages and notification credentials are never written to OPML.
use super::*;
use std::collections::BTreeMap;
use std::fmt::Write;

const LIMIT: usize = 2_097_152;
const ALERT_NS: &str = "urn:lichtkreis:zwielicht:rss:1";

pub(super) fn canonical(raw: &str) -> Result<String, String> {
    let mut url = Url::parse(raw.trim()).map_err(|_| "Invalid address")?;
    if url.scheme() != "https"
        || !url.has_host()
        || !url.username().is_empty()
        || url.password().is_some()
        || raw.len() > 8192
    {
        return Err("Use an HTTPS feed URL without a username or password".into());
    }
    url.set_fragment(None);
    Ok(url.into())
}
fn attr<'a>(node: Node<'a, '_>, key: &str) -> Option<&'a str> {
    node.attributes()
        .find(|a| a.namespace().is_none() && a.name().eq_ignore_ascii_case(key))
        .map(|a| a.value().trim())
}
fn title(node: Node) -> String {
    attr(node, "title")
        .filter(|v| !v.is_empty())
        .or_else(|| attr(node, "text"))
        .unwrap_or_default()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
        .chars()
        .take(180)
        .collect()
}
fn folder_parts(path: &str) -> impl Iterator<Item = &str> {
    path.split('/').map(str::trim).filter(|v| !v.is_empty())
}

pub(super) fn import(input: &V) -> Result<V, String> {
    let raw = s(&input["xml"]).trim_start_matches('\u{feff}');
    if raw.len() > LIMIT {
        return Err("OPML exceeds 2 MiB".into());
    }
    let options = roxmltree::ParsingOptions {
        nodes_limit: 30000,
        allow_dtd: false,
        ..Default::default()
    };
    let doc = roxmltree::Document::parse_with_options(raw, options)
        .map_err(|_| "Invalid OPML or unsupported document type")?;
    let root = doc.root_element();
    if !root.has_tag_name("opml") {
        return Err("Expected an OPML document".into());
    }
    let body = root
        .children()
        .find(|n| n.has_tag_name("body"))
        .ok_or("Missing OPML body")?;
    let mut known: HashSet<_> = array(&input["existing"])
        .iter()
        .filter_map(|u| canonical(s(u)).ok())
        .collect();
    let mut entries = vec![];
    let (mut duplicate, mut invalid) = (0, 0);
    for node in body.descendants().filter(|n| n.has_tag_name("outline")) {
        let Some(raw) = attr(node, "xmlUrl") else {
            if attr(node, "type").is_some_and(|t| matches!(t, "rss" | "atom")) {
                invalid += 1
            }
            continue;
        };
        let Ok(url) = canonical(raw) else {
            invalid += 1;
            continue;
        };
        if !known.insert(url.clone()) {
            duplicate += 1;
            continue;
        }
        if entries.len() >= 500 {
            return Err("Import up to 500 new feeds at a time".into());
        }
        let mut parents = vec![];
        for n in node
            .ancestors()
            .skip(1)
            .filter(|n| n.has_tag_name("outline"))
        {
            if parents.len() >= 16 {
                return Err("Folder nesting exceeds 16 levels".into());
            }
            if attr(n, "xmlUrl").is_none() {
                parents.push(title(n));
            }
        }
        parents.reverse();
        let folder = folder_parts(&parents.join("/"))
            .collect::<Vec<_>>()
            .join(" / ");
        if folder.len() > 1024 || folder_parts(&folder).count() > 16 {
            return Err("Folder path is too long".into());
        }
        let alerts = node.attribute((ALERT_NS, "alerts")) != Some("false");
        entries.push(json!({"url":url,"title":title(node),"folder":folder,"alerts":alerts}));
    }
    Ok(json!({"entries":entries,"duplicates":duplicate,"invalid":invalid}))
}
fn escape(text: &str) -> String {
    let mut out = String::new();
    for c in text.chars() {
        match c {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '"' => out.push_str("&quot;"),
            '\'' => out.push_str("&apos;"),
            ch if !ch.is_control() && ch != '\u{fffe}' && ch != '\u{ffff}' => out.push(ch),
            _ => out.push(' '),
        }
    }
    out
}
#[derive(Default)]
struct Folder<'a> {
    items: Vec<&'a V>,
    children: BTreeMap<&'a str, Folder<'a>>,
}
impl Folder<'_> {
    fn write(&self, out: &mut String, depth: usize) -> Result<(), String> {
        let pad = "  ".repeat(depth);
        for item in &self.items {
            let raw = s(&item["url"]);
            canonical(raw)?;
            let url = escape(raw);
            let label = escape(if s(&item["title"]).is_empty() {
                raw
            } else {
                s(&item["title"])
            });
            let alerts = item["alerts"] != false;
            writeln!(out,r#"{pad}<outline type="rss" text="{label}" title="{label}" xmlUrl="{url}" z:alerts="{alerts}"/>"#).unwrap();
        }
        for (name, folder) in &self.children {
            writeln!(out, r#"{pad}<outline text="{}">"#, escape(name)).unwrap();
            folder.write(out, depth + 1)?;
            writeln!(out, "{pad}</outline>").unwrap();
        }
        Ok(())
    }
}
pub(super) fn export(input: &V) -> Result<V, String> {
    let mut root = Folder::default();
    for item in array(&input["entries"]) {
        let mut node = &mut root;
        for (i, name) in folder_parts(s(&item["folder"])).enumerate() {
            if i >= 16 {
                return Err("Folder nesting exceeds 16 levels".into());
            }
            node = node.children.entry(name).or_default();
        }
        node.items.push(item);
    }
    let mut out = format!(
        r#"<?xml version="1.0" encoding="UTF-8"?>
<opml version="2.0" xmlns:z="{ALERT_NS}">
  <head><title>Zwielicht RSS</title></head>
  <body>
"#
    );
    root.write(&mut out, 2)?;
    out.push_str("  </body>\n</opml>\n");
    Ok(json!({"xml":out}))
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn roundtrip() {
        let input = json!({"entries":[{"url":"https://example.org/a?x=1&y=2","title":"A <B> & \"C\"","folder":"日本 / México","alerts":false},{"url":"https://example.org/c","folder":"日本 / México","title":"文","alerts":true}]});
        let doc = export(&input).unwrap();
        assert_eq!(import(&doc).unwrap()["entries"], input["entries"]);
    }
    #[test]
    fn merge() {
        let raw = r#"<opml><body><outline xmlUrl="https://EXAMPLE.org:443/#test"/><outline xmlUrl="http://insecure.test"/><outline xmlurl="https://new.test/feed"/><outline xmlUrl="https://new.test/feed"/><outline xmlUrl="https://u:p@site.test/feed"/></body></opml>"#;
        let doc = import(&json!({"xml":raw,"existing":["https://example.org"]})).unwrap();
        assert_eq!(doc["duplicates"], 2);
        assert_eq!(doc["invalid"], 2);
        assert_eq!(array(&doc["entries"]).len(), 1);
        assert_eq!(doc["entries"][0]["alerts"], true);
    }
    #[test]
    fn malformed() {
        for xml in [
            "<rss/>",
            "<opml/>",
            "<opml><body>",
            "<!DOCTYPE opml [<!ENTITY x 'hi'>]><opml><body>&x;</body></opml>",
        ] {
            assert!(import(&json!({"xml":xml})).is_err());
        }
    }
}
