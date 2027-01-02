package org.fartingaround.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.PendingMedia
import org.fartingaround.app.model.PhotoRef
import org.fartingaround.app.model.Stamp
import org.fartingaround.app.model.StoryDoc
import org.fartingaround.app.model.SyncState
import org.fartingaround.app.model.addPhotos
import org.fartingaround.app.model.addPhotosAfter
import org.fartingaround.app.model.afterPush
import org.fartingaround.app.model.afterStamp
import org.fartingaround.app.model.blocks
import org.fartingaround.app.model.bool
import org.fartingaround.app.model.insertAfter
import org.fartingaround.app.model.Typed
import org.fartingaround.app.model.goesAlone
import org.fartingaround.app.model.keepingPosted
import org.fartingaround.app.model.isOurs
import org.fartingaround.app.model.isUntouched
import org.fartingaround.app.model.moveBlockTo
import org.fartingaround.app.model.moveDumpPhoto
import org.fartingaround.app.model.objs
import org.fartingaround.app.model.photo
import org.fartingaround.app.model.postWord
import org.fartingaround.app.model.sortDump
import org.fartingaround.app.model.sortDumpByTime
import org.fartingaround.app.model.stamp
import org.fartingaround.app.model.stamped
import org.fartingaround.app.model.str
import org.fartingaround.app.model.tidied
import org.fartingaround.app.model.undescribed
import org.fartingaround.app.model.updatePhoto
import org.fartingaround.app.model.whereabouts
import org.fartingaround.app.model.with
import org.fartingaround.app.model.withShared
import org.fartingaround.app.model.withWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Posting from the phone, and where things land on its writing page. */
class PostingTest {
	private fun doc(json: String): JsonObject = Json.parseToJsonElement(json).jsonObject
	private fun JsonObject.ids() = blocks.map { it.str("id") }
	private fun JsonObject.pile(id: String) = blocks.first { it.str("id") == id }.objs("photos").map { it.str("imageId") }
	private fun photo(id: String) = StoryDoc.dumpPhoto(id, 4, 3)
	private fun story(json: String, sync: SyncState = SyncState.LOCAL) =
		LocalStory(localId = "l", slug = "s", baseUpdatedAt = "1", doc = doc(json), docSync = sync, createdAt = "0", updatedAt = "0")

	private val draft = story("""{"title":"T","draft":true,"blocks":[{"type":"text","id":"a","body":"one"}]}""")
	private val saved = doc("""{"title":"T","slug":"t","draft":false,"visibility":"public","updatedAt":"2","blocks":[{"type":"text","id":"a","body":"one"}]}""")

	// ── Posting ──────────────────────────────────────────────────────────────

	@Test fun aStoryWaitingToGoOutIsStillADraft() {
		val waiting = draft.copy(postTo = Stamp.EVERYONE)
		assertTrue(waiting.isDraft)
		assertEquals(Stamp.NONE, waiting.stamp)
		assertTrue("the site doesn't have it yet, so it must not be replaced by the site's copy", waiting.copy(docSync = SyncState.SYNCED).isDirty)
	}

	@Test fun theStampGoesOnWhatIsSent() {
		assertEquals(false, draft.doc.stamped(Stamp.MEMBERS).bool("draft"))
		assertEquals("private", draft.doc.stamped(Stamp.MEMBERS).str("visibility"))
		assertSame(draft.doc, draft.doc.stamped(null))
		// Taken back, it stays a members' story for next time.
		val back = doc("""{"draft":false,"visibility":"private"}""").stamped(Stamp.NONE)
		assertEquals(true, back.bool("draft"))
		assertEquals("private", back.str("visibility"))
	}

	@Test fun anUntouchedStoryTakesTheSitesCopy() {
		val sent = draft.copy(postTo = Stamp.EVERYONE)
		val now = sent.afterPush(sent, saved)
		assertEquals(saved, now.doc)
		assertEquals("t", now.slug)
		assertEquals("2", now.baseUpdatedAt)
		assertNull(now.postTo)
		assertFalse(now.isDirty)
	}

	@Test fun wordsTypedWhileItWasOnItsWayAreKept() {
		val sent = draft.copy(postTo = Stamp.EVERYONE)
		val typed = sent.copy(doc = sent.doc.withWords("a", "one and two"))
		val now = typed.afterPush(sent, saved)
		assertEquals("one and two", now.doc.blocks[0].str("body"))
		// It did go out, so it is out; the new words are a change the site doesn't have.
		assertFalse(now.isDraft)
		assertEquals("t", now.slug)
		assertEquals("2", now.baseUpdatedAt)
		assertTrue(now.isDirty)
		assertNull(now.postTo)
	}

	@Test fun aStampChosenWhileADraftWasSavingStillGoesOut() {
		val savedDraft = saved.with("draft", true)
		val now = draft.copy(postTo = Stamp.MEMBERS).afterPush(draft, savedDraft)
		assertEquals(Stamp.MEMBERS, now.postTo)
		assertTrue(now.isDirty)
	}

	@Test fun aPhotoAddedOnTheWayKeepsTheStoryUnsent() {
		val p = PendingMedia("p", "photo", "b", "image/jpeg")
		assertTrue(draft.copy(pending = listOf(p)).afterPush(draft, saved).isDirty)
	}

	@Test fun theLineSaysWhereItIs() {
		assertEquals("A clean page", LocalStory.empty().whereabouts(true).text)
		assertEquals("Saved on this phone", draft.whereabouts(true).text)
		assertEquals("Saved here and on your site", draft.copy(docSync = SyncState.SYNCED).whereabouts(true).text)
		assertEquals("Posts itself when there’s signal", draft.copy(postTo = Stamp.EVERYONE).whereabouts(false).text)
		assertEquals("Posting now", draft.copy(postTo = Stamp.EVERYONE, docSync = SyncState.SYNCING).whereabouts(true).text)
		assertTrue(draft.copy(docSync = SyncState.ERROR, syncError = "no").whereabouts(true).bad)
		val out = story("""{"draft":false,"visibility":"public"}""", SyncState.SYNCED)
		assertEquals("Out, for everyone", out.whereabouts(true).text)
		val waits = out.copy(posted = doc("{}"))
		assertEquals("Saved. Waits for Update", waits.whereabouts(true).text)
		assertEquals("Saved on this phone. Waits for Update", waits.copy(docSync = SyncState.LOCAL).whereabouts(true).text)
		assertEquals("Changing who sees it", waits.copy(postTo = Stamp.MEMBERS, stampOnly = true).whereabouts(true).text)
	}

	@Test fun theButtonSaysWhatItWillDo() {
		assertEquals("Post to everyone", draft.postWord(Stamp.EVERYONE, true))
		assertEquals("Post it when there’s signal", draft.postWord(Stamp.EVERYONE, false))
		assertEquals("Keep it to myself", draft.postWord(Stamp.NONE, true))
		val out = story("""{"draft":false,"visibility":"public"}""", SyncState.SYNCED)
		assertEquals("Leave it as it is", out.postWord(Stamp.EVERYONE, true))
		assertEquals("Leave it as it is", out.postWord(Stamp.EVERYONE, false))
		assertEquals("Give it to members", out.postWord(Stamp.MEMBERS, true))
		assertEquals("Update for everyone", out.copy(docSync = SyncState.LOCAL).postWord(Stamp.EVERYONE, true))
		assertEquals("Take it back", out.postWord(Stamp.NONE, true))
		// With changes waiting, a new stamp goes on by itself.
		val waits = out.copy(posted = doc("{}"))
		assertEquals("Update for everyone", waits.postWord(Stamp.EVERYONE, true))
		assertEquals("Give it to members", waits.postWord(Stamp.MEMBERS, true))
		assertEquals("Change it when there’s signal", waits.postWord(Stamp.MEMBERS, false))
		assertTrue(waits.goesAlone(Stamp.MEMBERS))
		assertFalse(waits.goesAlone(Stamp.EVERYONE))
		assertFalse(waits.goesAlone(Stamp.NONE))
		assertFalse(out.goesAlone(Stamp.MEMBERS))
		assertFalse(draft.goesAlone(Stamp.MEMBERS))
	}

	// ── Changes that wait for Update (docs/models/waiting-changes.als) ───────

	private val out = story(saved.toString(), SyncState.SYNCED)
	private fun LocalStory.typed(words: String) = copy(doc = doc.withWords("a", words), docSync = SyncState.LOCAL).keepingPosted(this)

	@Test fun theFirstChangeRemembersWhatReadersHave() {
		assertFalse(out.changed)
		val one = out.typed("two")
		assertEquals(out.doc, one.posted)
		assertTrue(one.changed)
		// The next one doesn't take the first for what readers have.
		assertEquals(out.doc, one.typed("three").posted)
		// Put back is not a change, though the site still has to hear of it.
		val back = one.copy(doc = one.posted!!).keepingPosted(one)
		assertFalse(back.changed)
		assertTrue(back.isDirty)
		assertNull("a draft has nothing waiting", draft.typed("x").posted)
	}

	@Test fun savedChangesGoOnWaiting() {
		val sent = out.typed("two")
		val waiting = sent.doc.with("updatedAt", "3")
		val now = sent.afterPush(sent, waiting, posted = out.doc)
		assertFalse(now.isDirty)
		assertTrue(now.changed)
		assertEquals("3", now.baseUpdatedAt)
		// Typed on while an Update was on its way: what went out is what readers have.
		val pressed = sent.copy(postTo = Stamp.EVERYONE)
		val went = sent.doc.with("updatedAt", "4")
		val more = pressed.typed("three").afterPush(pressed, went)
		assertEquals("two", more.posted?.blocks?.get(0)?.str("body"))
		assertTrue(more.changed)
	}

	@Test fun theStampAloneLeavesTheWordsWaiting() {
		val sent = out.typed("two").copy(docSync = SyncState.SYNCED, postTo = Stamp.MEMBERS, stampOnly = true)
		val readers = out.doc.with("visibility", "private").with("updatedAt", "5")
		val now = sent.afterStamp(sent, sent.doc.with("visibility", "private").with("updatedAt", "5"), readers)
		assertEquals(Stamp.MEMBERS, now.stamp)
		assertEquals("two", now.doc.blocks[0].str("body"))
		assertEquals(readers, now.posted)
		assertNull(now.postTo)
		assertFalse(now.stampOnly)
		assertTrue(now.changed && !now.isDirty)
	}

	// ── Where things land ────────────────────────────────────────────────────

	private val page = doc("""{"blocks":[{"type":"text","id":"a","body":"one"},{"type":"photo","id":"p","imageId":"1","caption":"c","alt":"d"},{"type":"text","id":"b","body":"two"}]}""")

	@Test fun newThingsLandAfterTheBlockYouAreIn() {
		assertEquals(listOf("a", "x", "p", "b"), page.insertAfter("a", doc("""{"id":"x"}""")).ids())
		assertEquals(listOf("a", "p", "b", "x"), page.insertAfter("gone", doc("""{"id":"x"}""")).ids())
		assertEquals(listOf("b", "a", "p"), page.moveBlockTo("b", 0).ids())
		assertEquals(listOf("p", "b", "a"), page.moveBlockTo("a", 99).ids())
	}

	@Test fun photosLandWhereYouAreAndThreeInARowMakeAPile() {
		val (one, at) = page.addPhotosAfter("a", listOf(photo("2")))
		assertEquals("2", one.blocks[1].str("imageId"))
		assertEquals(one.blocks[1].str("id"), at)
		// Two more beside the one with a caption: a pile, in order, that keeps its words.
		val (pile, id) = page.addPhotosAfter("p", listOf(photo("2"), photo("3")))
		assertEquals(listOf("a", id, "b"), pile.ids())
		assertEquals(listOf("1", "2", "3"), pile.pile(id!!))
		assertEquals("c", pile.blocks[1].objs("photos")[0].str("caption"))
		assertEquals("d", pile.blocks[1].objs("photos")[0].str("alt"))
		// And the next ones go into that pile.
		assertEquals(listOf("1", "2", "3", "4"), pile.addPhotosAfter(id, listOf(photo("4"))).first.pile(id))
	}

	@Test fun gatheringLoosePhotosKeepsTheirDescriptions() {
		val pile = page.addPhotos(listOf(photo("2"), photo("3"))).blocks.first { it.str("type") == "dump" }
		assertEquals("d", pile.objs("photos")[0].str("alt"))
	}

	@Test fun sharedThingsGoIntoANewStoryOrTheEndOfOneStarted() {
		val fresh = StoryDoc.empty().withShared(listOf(photo("1"), photo("2"), photo("3")), emptyList(), "look at this", "Sunday")
		assertEquals("Sunday", fresh.str("title"))
		assertEquals(listOf("text", "dump"), fresh.blocks.map { it.str("type") })
		// Started already: its title and its order stay, and the new ones are last.
		val more = page.with("title", "Mine").withShared(listOf(photo("9")), emptyList(), null, "Theirs")
		assertEquals("Mine", more.str("title"))
		assertEquals(listOf("a", "p", "b"), more.ids().take(3))
		assertEquals("9", more.blocks.last().str("imageId"))
		// A pile at the end takes them in.
		val pile = page.addPhotosAfter("b", listOf(photo("2"), photo("3"), photo("4"))).first
		assertEquals(4, pile.withShared(listOf(photo("5")), emptyList(), null, null).blocks.last().objs("photos").size)
	}

	@Test fun whatIsSaidAboutAPhotoStaysWithThatPhoto() {
		val d = doc("""{"blocks":[{"type":"dump","id":"d","photos":[{"imageId":"1"},{"imageId":"pending:x"},{"imageId":"3"}]}]}""")
		// Sorted while its page was open: written on the same photo, in its new place.
		assertEquals("c", d.sortDump("d", listOf(2, 0, 1)).updatePhoto(PhotoRef("d", 0), "1") { it.with("caption", "c") }.photo(PhotoRef("d", 1))?.str("caption"))
		// Uploaded meanwhile: it has a real name now, in the same place.
		val up = d.updatePhoto(PhotoRef("d", 1)) { it.with("imageId", "2") }
		assertEquals("c", up.updatePhoto(PhotoRef("d", 1), "pending:x") { it.with("caption", "c") }.photo(PhotoRef("d", 1))?.str("caption"))
		// Taken out: not written on its neighbour.
		assertSame(d, d.updatePhoto(PhotoRef("d", 0), "gone") { it.with("caption", "c") })
	}

	@Test fun aFieldNeverLosesWhatIsBeingTyped() {
		val t = Typed("")
		t.text = "a"; assertEquals("a", t.toSave())
		t.text = "ab"; assertEquals("ab", t.toSave())
		// Our own saves come back late and out of step: nothing under the cursor changes.
		assertFalse(t.arrived("a")); assertEquals("ab", t.text)
		assertFalse(t.arrived("ab"))
		assertNull(t.toSave())
		// Back to what it was at the start is a change like any other.
		t.text = ""; assertEquals("", t.toSave()); assertFalse(t.arrived(""))
		// The site's version, or Undo, shows when nothing is half typed.
		assertTrue(t.arrived("theirs")); assertEquals("theirs", t.text)
		t.text = "theirs and mine"
		assertFalse(t.arrived("something else")); assertEquals("theirs and mine", t.text)
		assertEquals("theirs and mine", t.toSave())
	}

	@Test fun ourOwnSaveIsKnownWhenItsAnswerWasLost() {
		val sent = doc("""{"title":"T ","date":"2026-01-01","tags":["x"],"draft":true,"blocks":[{"type":"photo","id":"p","imageId":"1","caption":"c"}]}""")
		val back = doc("""{"slug":"t","title":"T","date":"2026-01-01","location":"","tags":["x"],"draft":true,"visibility":"public","updatedAt":"9","blocks":[{"type":"photo","id":"p","imageId":"1","caption":"c","size":"wide"}]}""")
		assertTrue(isOurs(sent, back))
		assertFalse(isOurs(sent, back.with("title", "Their title")))
		assertFalse(isOurs(sent, back.with("draft", false)))
		assertFalse(isOurs(sent, back.updatePhoto(PhotoRef("p")) { it.with("caption", "theirs") }))
		assertFalse(isOurs(sent, back.insertAfter(null, StoryDoc.textBlock("more"))))
	}

	@Test fun aPileCanBeSorted() {
		val d = doc("""{"blocks":[{"type":"dump","id":"d","photos":[{"imageId":"1","takenAt":"2026-01-02T00:00:00Z"},{"imageId":"2"},{"imageId":"3","takenAt":"2026-01-01T00:00:00Z"}]}]}""")
		assertEquals(listOf("2", "3", "1"), d.moveDumpPhoto("d", 0, 9).pile("d"))
		assertEquals(listOf("3", "1", "2"), d.moveDumpPhoto("d", 2, 0).pile("d"))
		assertEquals(listOf("3", "1", "2"), d.sortDumpByTime("d").pile("d"))
		assertEquals(listOf("1", "2", "3"), d.moveDumpPhoto("d", 7, 0).pile("d"))
	}

	@Test fun photosWithoutADescriptionAreFound() {
		val d = doc("""{"blocks":[{"type":"photo","id":"p","imageId":"1","alt":"a dog"},{"type":"dump","id":"d","photos":[{"imageId":"2"},{"imageId":"3","alt":"x"}]}]}""")
		assertEquals(listOf(PhotoRef("d", 0)), d.undescribed())
		val said = d.updatePhoto(PhotoRef("d", 0)) { it.with("alt", "a cat") }
		assertEquals("a cat", said.photo(PhotoRef("d", 0))?.str("alt"))
		assertTrue(said.undescribed().isEmpty())
		assertNull(d.photo(PhotoRef("d", 5)))
	}

	@Test fun theEmptyParagraphIsNotInTheStoryUntilItIsWrittenIn() {
		assertSame(page, page.withWords("new", "  "))
		assertEquals("hi", page.withWords("new", "hi").blocks.last().str("body"))
		assertEquals("new", page.withWords("new", "hi").blocks.last().str("id"))
		assertEquals(3, page.withWords("b", "").blocks.size)
		assertEquals(listOf("a", "p"), page.withWords("b", "").tidied().ids())
	}

	@Test fun aStoryOpenedAndLeftIsUntouched() {
		assertTrue(StoryDoc.empty().isUntouched)
		assertTrue(StoryDoc.empty().insertAfter(null, StoryDoc.textBlock("")).isUntouched)
		assertFalse(StoryDoc.empty().with("title", "x").isUntouched)
		assertFalse(page.isUntouched)
		// A line between two places is something, though it has no words.
		assertFalse(StoryDoc.empty().insertAfter(null, StoryDoc.dividerBlock()).isUntouched)
	}
}
