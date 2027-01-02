package org.fartingaround.app.model

import kotlinx.serialization.json.JsonObject

/*
 * Who gets a story, and where it is on its way there. Pure, so the rules can
 * be tested without a phone.
 *
 * Choosing a stamp does not change the document. It is kept beside it in
 * [LocalStory.postTo] until the site has the story, so a story waiting for
 * signal is still a draft, and saying "not after all" leaves nothing to undo.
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

/**
 * The site has [saved], made from [sent]; `this` is the story as it is now.
 * Anything written here while it was on its way stays, as a change the site
 * doesn't have yet. Only an untouched story takes the site's copy whole.
 */
fun LocalStory.afterPush(sent: LocalStory, saved: JsonObject): LocalStory {
	val next = copy(
		askedToCreate = false, slug = saved.str("slug"), baseUpdatedAt = saved.str("updatedAt"),
		postTo = postTo.takeIf { it != sent.postTo }, syncError = null, conflict = null
	)
	if (doc == sent.doc && pending.isEmpty()) return next.copy(doc = saved, docSync = SyncState.SYNCED)
	return next.copy(doc = FROM_THE_SITE.fold(doc) { d, k -> d.with(k, saved[k]) }, docSync = SyncState.LOCAL)
}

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
		postTo == Stamp.NONE -> Whereabouts(if (online) "Taking it back" else "Comes back when there’s signal")
		postTo != null && !online -> Whereabouts("Posts itself when there’s signal")
		postTo != null && docSync != SyncState.SYNCING && syncError != null -> Whereabouts("Your site isn’t answering. Still trying")
		postTo != null -> Whereabouts("Posting now$files")
		docSync == SyncState.SYNCING -> Whereabouts("Saving to your site$files")
		!isDraft && isDirty -> Whereabouts("Changes not posted yet")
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
		to == stamp && !isDirty -> "Leave it as it is"
		!online -> "Post it when there’s signal"
		isDraft -> "Post to $who"
		isDirty -> "Update for $who"
		else -> "Give it to $who"
	}
}
