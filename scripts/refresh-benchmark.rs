// Append to a scratch copy of src/lib.rs to time the private refresh function.
// No network access. Input generation and the first refresh are outside the timed loop.
#[test]
fn cached_refresh_timing() {
    let posts: Vec<V> = (1..=500).map(|i| json!({
        "id":i.to_string(), "link":format!("https://example.org/account/status/{}",1000+i),
        "text":"A new post from the archive", "author":"@account"
    })).collect();
    let mut req = json!({"url":"https://example.org/feed","fx":true,
                         "body":json!({"posts":posts}).to_string()});
    let mut old = refresh(&req).unwrap();
    for post in old["posts"].as_array_mut().unwrap() {
        post["metrics"] = json!({"likes":73,"views":512});
    }
    req["old"] = old;
    for n in 0..13 {
        let t = std::time::Instant::now();
        let state = refresh(&req).unwrap();
        let micros = t.elapsed().as_micros();
        let items = array(&state["posts"]);
        assert_eq!(items.len(), 500);
        assert!(items.iter().all(|p| p["metrics"]["likes"] == 73));
        assert_eq!(state["fresh"],json!([]));
        assert_eq!(state["requests"],json!([]));
        if n>=3 { println!("sample_us {micros}"); }
    }
}
