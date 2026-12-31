// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import kotlin.test.*

class PostMediaTest {
  @Test
  fun resumeOnlyInProgress() {
    assertEquals(0L, resumePoint(999, 10_000))
    assertEquals(0L, resumePoint(7_000, 10_000))
    assertEquals(6_999L, resumePoint(6_999, 10_000))
    assertEquals(0L, resumePoint(6_999, -1))
  }

  @Test
  fun qualityKeepsSignedAndUnrelatedUrlsIntact() {
    val image = "https://pbs.twimg.com/media/id?format=jpg&name=small"
    assertEquals(image.replace("small", "orig"), offlineVariant(image, true))
    assertEquals(image.replace("small", "medium"), offlineVariant(image, false))
    for (url in
      listOf(
        "$image&token=abc",
        image.replace("pbs.twimg.com", "example.com"),
        "$image#fragment",
      )) {
      assertEquals(url, offlineVariant(url, true))
    }
  }

  @Test
  fun mixedArchivePreservesOrderAndDecodesQueries() {
    val html =
      """<img src="https://a.example/a.jpg" alt="Cover &amp; art">
 <video controls src="https://a.example/v.mp4?a=1&amp;b=2" poster="https://a.example/p.jpg"></video>
 <blockquote><img src='https://a.example/c.jpg'></blockquote>"""
    val items = parseAttachments(html, "https://a.example/a.jpg")
    assertEquals(
      listOf(
        "https://a.example/a.jpg",
        "https://a.example/v.mp4?a=1&b=2",
        "https://a.example/c.jpg",
      ),
      items.map { it.url },
    )
    assertEquals("Cover & art", items.first().alt)
    assertEquals("https://a.example/p.jpg", items[1].preview)
    assertTrue(items[1].video)
  }

  @Test
  fun noDuplicatePostersOrCover() {
    val s =
      """<img src="https://a.co/p"><video poster="https://a.co/p"><source src="https://a.co/v"></video><img src="https://a.co/p">"""
    assertEquals(
      listOf(Attachment("https://a.co/v", true, "https://a.co/p")),
      parseAttachments(s, "https://a.co/p"),
    )
  }

  @Test
  fun unsafeLinksAndTrackingPixelsAreSkipped() {
    val s =
      """<img src="data:text/plain,x"><img src="https://user:pass@site.com/secret"><img src="https://a.co/t" width="1"><video src="file:///etc/hosts"></video><img src="http://test.org/i"><img src="https://a.co/i">"""
    assertEquals(listOf(Attachment("https://a.co/i")), parseAttachments(s, null))
    assertTrue(parseAttachments(null, "https://a.co/f").isEmpty())
  }

  @Test
  fun missingPosterDoesNotTurnAVideoIntoAnImage() {
    val entry = parseAttachments("""<video src="https://a.co/v.mp4"></video>""", null).single()
    assertTrue(entry.video)
    assertNull(entry.preview)
  }

  @Test
  fun limitsLargeAndDuplicateFeeds() {
    val html = (1..200).joinToString("") { "<img src='https://a.co/$it'>" }
    val media = parseAttachments(html, "https://a.co/title")
    assertEquals(16, media.size)
    assertEquals("https://a.co/title", media.first().url)
    assertEquals(1, parseAttachments("<img data-src='https://a.co/p'>".repeat(8), null).size)
    assertTrue(parseAttachments(html.repeat(300), null).isEmpty())
  }

  @Test
  fun everyOtherDirectionIsReachable() {
    val choices = (0..3).toSet()
    assertEquals(choices, (0..3).map { tileDirection(-1, it) }.toSet())
    for (prev in choices) assertEquals(
      choices - prev,
      (0..2).map { tileDirection(prev, it) }.toSet(),
    )
  }

  @Test
  fun moveStripWhenUnfoldingAndReturnItOnCover() {
    for ((w, h, side) in
      listOf(
        Triple(360f, 800f, false),
        Triple(720f, 812f, true),
        Triple(860f, 920f, true),
        Triple(760f, 388f, true),
        Triple(1280f, 850f, true),
        Triple(420f, 900f, false),
      )) assertEquals(side, useSideStrip(w, h))
  }
}
