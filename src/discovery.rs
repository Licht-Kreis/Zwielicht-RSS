// Feed autodiscovery never fetches an advertised URL. The user picks one first.
use super::*;
pub(super) fn find(input: &V) -> Result<V, String> {
    let base = Url::parse(&opml::canonical(s(&input["url"]))?).map_err(|_| "Invalid website")?;
    let body = s(&input["body"]).trim_start_matches('\u{feff}');
    if body.len() > 4_000_000 {
        return Err("Page exceeds 4 MB".into());
    }
    if let Ok(doc) = roxmltree::Document::parse_with_options(
        body,
        roxmltree::ParsingOptions {
            nodes_limit: 100000,
            ..Default::default()
        },
    ) {
        let root = doc.root_element();
        if matches!(root.tag_name().name(), "rss" | "feed" | "RDF") {
            return Ok(json!({"feeds":[{"url":base.as_str(),"title":"Direct feed"}]}));
        }
    }
    let doc = Html::parse_document(body);
    let location = doc
        .select(&Selector::parse("base[href]").unwrap())
        .next()
        .and_then(|e| base.join(e.value().attr("href")?).ok())
        .filter(|u| u.scheme() == "https")
        .unwrap_or(base);
    let mut feeds = vec![];
    let mut seen = HashSet::new();
    for el in doc.select(&Selector::parse("link[href],a[href]").unwrap()) {
        let e = el.value();
        let Ok(url) = location.join(e.attr("href").unwrap_or_default()) else {
            continue;
        };
        let mime = e
            .attr("type")
            .unwrap_or("")
            .split(';')
            .next()
            .unwrap_or("")
            .trim()
            .to_ascii_lowercase();
        let rel = e
            .attr("rel")
            .unwrap_or("")
            .split_ascii_whitespace()
            .any(|v| v.eq_ignore_ascii_case("alternate"));
        let path = url.path().trim_end_matches('/').to_ascii_lowercase();
        let likely = [
            ".rss",
            ".atom",
            "/rss",
            "/feed",
            "/atom",
            "/feed.xml",
            "/rss.xml",
            "/atom.xml",
            "/index.xml",
        ]
        .iter()
        .any(|x| path.ends_with(x));
        if !(rel
            && matches!(
                mime.as_str(),
                "application/rss+xml"
                    | "application/atom+xml"
                    | "application/rdf+xml"
                    | "application/xml"
                    | "text/xml"
            )
            || likely && (rel || e.name() == "a"))
        {
            continue;
        }
        let Ok(address) = opml::canonical(url.as_str()) else {
            continue;
        };
        if !seen.insert(address.clone()) {
            continue;
        }
        let label = e
            .attr("title")
            .map(str::to_owned)
            .unwrap_or_else(|| el.text().collect::<String>());
        feeds.push(
            json!({"url":address,"title":label.trim().chars().take(140).collect::<String>()}),
        );
        if feeds.len() == 32 {
            break;
        }
    }
    Ok(json!({"feeds":feeds}))
}
#[test]
fn web_links() {
    let f=find(&json!({"url":"https://example.org/news","body":r#"<base href="/blog/"><link rel="ALTERNATE" href="feed.xml" type="application/rss+xml; charset=utf-8" title="Blog"><a href="/blog/feed.xml#top">RSS</a><a href="http://bad.com/rss">bad</a><a href="https://u:p@other.org/rss">bad</a><a href="../atom">Atom</a>"#})).unwrap();
    assert_eq!(
        f["feeds"],
        json!([{"title":"Blog","url":"https://example.org/blog/feed.xml"},{"title":"Atom","url":"https://example.org/atom"}])
    );
    assert_eq!(
        find(&json!({"url":"https://example.org/rss","body":"<rss><channel/></rss>"})).unwrap()
            ["feeds"][0]["title"],
        "Direct feed"
    );
}
