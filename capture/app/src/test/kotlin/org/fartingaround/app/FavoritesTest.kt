package org.fartingaround.app

import org.fartingaround.app.consume.Feed
import org.fartingaround.app.consume.Opml
import org.fartingaround.app.consume.keepingYoursFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Favorite feeds: the reader's own mark on a feed, which the Timeline's
 * Favorites chip filters by. Plain JVM tests: nothing here needs a phone.
 */
class FavoritesTest {
	private val quiet = Feed(url = "https://quiet.example/feed.json", title = "Quiet", siteUrl = "https://quiet.example/", favorite = true)
	private val noisy = Feed(url = "https://noisy.example/rss.xml", title = "Noisy")

	@Test fun aNewFeedIsNotAFavorite() {
		assertFalse(Feed(url = "https://a.example/rss", title = "A").favorite)
	}

	@Test fun aRefreshKeepsTheFavoriteMarkAndWhenItWasAdded() {
		val before = quiet.copy(addedAt = 1_000L)
		// What a refresh builds from the feed itself: new title, nothing of yours.
		val fetched = Feed(url = before.url, title = "Quiet, renamed", addedAt = 9_999L, lastFetchedAt = 9_999L)
		val after = fetched.keepingYoursFrom(before)
		assertTrue(after.favorite)
		assertEquals(1_000L, after.addedAt)
		assertEquals("Quiet, renamed", after.title)
		assertEquals(9_999L, after.lastFetchedAt)
		// And a feed that wasn't one doesn't become one.
		assertFalse(fetched.keepingYoursFrom(noisy.copy(url = before.url)).favorite)
	}

	@Test fun theSiteBackupNeverCarriesFavorites() {
		// The backup is published as the blogroll: which feeds you favor stays on the phone.
		val xml = Opml.export(listOf(quiet, noisy))
		assertFalse(xml.contains("category="))
	}

	@Test fun yourOwnExportMarksOnlyTheFavorites() {
		val xml = Opml.export(listOf(quiet, noisy), withFavorites = true)
		val lines = xml.lines()
		assertTrue(lines.single { "quiet.example" in it }.contains("""category="favorite""""))
		assertFalse(lines.single { "noisy.example" in it }.contains("category="))
	}

	@Test fun theFavoriteTagIsReadFromAnOutlinesCategory() {
		assertTrue(Opml.isFavorite("favorite"))
		assertTrue(Opml.isFavorite("Favorite"))
		assertTrue(Opml.isFavorite("news, favorite"))
		assertTrue(Opml.isFavorite("/favorite"))
		assertFalse(Opml.isFavorite(null))
		assertFalse(Opml.isFavorite(""))
		assertFalse(Opml.isFavorite("favorites"))
		assertFalse(Opml.isFavorite("/Tech/favorite"))
	}
}
