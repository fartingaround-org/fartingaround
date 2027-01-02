package org.fartingaround.app.model

import kotlinx.serialization.json.JsonObject

/*
 * Who gets a story, and where it is on its way there. Pure, so the rules can
 * be tested without a phone.
 *
 * Choosing a stamp does not change the document. It is kept beside it in
 * [LocalStory.postTo] until the site has the story, so a story waiting for
 * signal is still a draft, and saying "not after all" leaves nothing to undo.
 *
 * Words written in a posted story wait for Update. The phone saves them to the
 * site like a draft's, where they are kept beside what readers have, and the
 * laptop shows the same ones. The rules are in docs/models/waiting-changes.als.
 */

/** The three stamps, as the site spells them. */
object Stamp {
	const val EVERYONE = "public"
	const val MEMBERS = "private"
	/** No stamp: only you. */
	const val NONE = "draft"
}

/** The stamp on the story as the site has it. */
val LocalStory.stamp: String get() = if (isDraft) Stamp.NONE else if (isPrivate) Stamp.MEMBERS else Stamp.EVERYONE

/** The document with [to] stuck on it. Taking a story back leaves its members/everyone setting alone. */
fun JsonObject.stamped(to: String?): JsonObject = when (to) {
	null -> this
	Stamp.NONE -> with("draft", true)
	else -> with("draft", false).with("visibility", to)
}

/** What only the site decides about a story. */
private val FROM_THE_SITE = listOf("slug", "draft", "visibility", "publishedAt", "createdAt", "updatedAt")

/** These words, in the story as the site has it now. */
fun JsonObject.inPlaceOf(theirs: JsonObject): JsonObject = FROM_THE_SITE.fold(this) { d, k -> d.with(k, theirs[k]) }

/**
 * The site has [saved], made from [sent]; `this` is the story as it is now.
 * [posted] is what readers have, when [saved] waits for Update.
 * Anything written here while it was on its way stays, as a change the site
 * doesn't have yet. Only an untouched story takes the site's copy whole.
 */
fun LocalStory.afterPush(sent: LocalStory, saved: JsonObject, posted: JsonObject? = null): LocalStory {
	val next = copy(
		askedToCreate = false, slug = saved.str("slug"), baseUpdatedAt = saved.str("updatedAt"),
		postTo = postTo.takeIf { it != sent.postTo }, stampOnly = stampOnly && postTo != sent.postTo,
		syncError = null, conflict = null, conflictPosted = null
	)
	if (doc == sent.doc && pending.isEmpty()) return next.copy(doc = saved, posted = posted, docSync = SyncState.SYNCED)
	return next.copy(doc = doc.inPlaceOf(saved), posted = (posted ?: saved).takeUnless { it.bool("draft") == true }, docSync = SyncState.LOCAL)
}

/**
 * Only the stamp of [sent] went on. The words here stay as they are, and so
 * does whether the site has them. [newest] and [posted] are as in [afterPush].
 */
fun LocalStory.afterStamp(sent: LocalStory, newest: JsonObject, posted: JsonObject?): LocalStory = copy(
	doc = doc.inPlaceOf(newest), baseUpdatedAt = newest.str("updatedAt"),
	posted = if (changed) posted ?: newest else null,
	postTo = postTo.takeIf { it != sent.postTo }, stampOnly = stampOnly && postTo != sent.postTo, syncError = null
)

/** After a change made here: when it is the first since the story was posted, [before] is what readers have. */
fun LocalStory.keepingPosted(before: LocalStory): LocalStory = when {
	isDraft -> if (posted == null) this else copy(posted = null)
	posted == null && !before.isDraft && before.docSync == SyncState.SYNCED && before.pending.isEmpty() &&
		docSync == SyncState.LOCAL && doc != before.doc -> copy(posted = before.doc)
	else -> this
}

/** Choosing [to] changes who sees the story and leaves the changes waiting. */
fun LocalStory.goesAlone(to: String) = changed && to != Stamp.NONE && to != stamp

/**
 * Whether [theirs] is what we sent ([sent]), come back to us: the signal can go
 * after the site has saved a story and before it has said so. Compares what a
 * person would call the story. When in doubt the answer is no, and the person
 * is asked which one to keep.
 */
fun isOurs(sent: JsonObject, theirs: JsonObject): Boolean {
	fun same(a: JsonObject, b: JsonObject, vararg keys: String) = keys.all { a.str(it)?.trim().orEmpty() == b.str(it)?.trim().orEmpty() }
	fun same(a: List<JsonObject>, b: List<JsonObject>, vararg keys: String) = a.size == b.size && a.indices.all { i ->
		same(a[i], b[i], *keys) && a[i].objs("photos").size == b[i].objs("photos").size &&
			a[i].objs("photos").zip(b[i].objs("photos")).all { (p, q) -> same(p, q, "imageId", "caption", "alt") }
	}
	return same(sent, theirs, "title", "date", "location", "summary", "coverImageId", "draft") &&
		(sent["visibility"] == null || same(sent, theirs, "visibility")) &&
		sent.strs("tags") == theirs.strs("tags") &&
		same(sent.blocks, theirs.blocks, "id", "type", "body", "label", "caption", "alt", "imageId", "r2Key", "transcript")
}

/** One line on where a story is. [bad] when it needs the person. */
data class Whereabouts(val text: String, val bad: Boolean = false)

fun LocalStory.whereabouts(online: Boolean): Whereabouts {
	val files = if (pending.size > 1) ", ${pending.size} files to go" else ""
	return when {
		slug == null && postTo == null && pending.isEmpty() && doc.isUntouched -> Whereabouts("A clean page")
		conflict != null -> Whereabouts("Changed in two places", bad = true)
		docSync == SyncState.ERROR -> Whereabouts(if (postTo != null) "It didn’t go out" else "It didn’t reach your site", bad = true)
		postTo != null && stampOnly -> Whereabouts(if (online) "Changing who sees it" else "Changes who sees it when there’s signal")
		postTo == Stamp.NONE -> Whereabouts(if (online) "Taking it back" else "Comes back when there’s signal")
		postTo != null && !online -> Whereabouts("Posts itself when there’s signal")
		postTo != null && docSync != SyncState.SYNCING && syncError != null -> Whereabouts("Your site isn’t answering. Still trying")
		postTo != null -> Whereabouts("Posting now$files")
		docSync == SyncState.SYNCING -> Whereabouts("Saving to your site$files")
		changed && isDirty -> Whereabouts("Saved on this phone. Waits for Update")
		changed -> Whereabouts("Saved. Waits for Update")
		!isDraft && isDirty -> Whereabouts("Back to what readers have")
		isDraft && isDirty -> Whereabouts("Saved on this phone")
		isDraft -> Whereabouts("Saved here and on your site")
		isPrivate -> Whereabouts("Out, for members")
		else -> Whereabouts("Out, for everyone")
	}
}

/** What the button on the sheet says: what pressing it will do. */
fun LocalStory.postWord(to: String, online: Boolean): String {
	val who = if (to == Stamp.EVERYONE) "everyone" else "members"
	return when {
		to == Stamp.NONE -> if (isDraft) "Keep it to myself" else "Take it back"
		to == stamp && !changed -> "Leave it as it is"
		goesAlone(to) -> if (online) "Give it to $who" else "Change it when there’s signal"
		!online -> "Post it when there’s signal"
		isDraft -> "Post to $who"
		changed -> "Update for $who"
		else -> "Give it to $who"
	}
}
