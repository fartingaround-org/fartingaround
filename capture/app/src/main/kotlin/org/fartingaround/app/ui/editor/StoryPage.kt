package org.fartingaround.app.ui.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.fartingaround.app.CaptureApp
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.PendingMedia
import org.fartingaround.app.model.PhotoRef
import org.fartingaround.app.model.StoryDoc
import org.fartingaround.app.model.SyncState
import org.fartingaround.app.model.addPhotosAfter
import org.fartingaround.app.model.blocks
import org.fartingaround.app.model.insertAfter
import org.fartingaround.app.model.newBlockId
import org.fartingaround.app.model.obj
import org.fartingaround.app.model.objs
import org.fartingaround.app.model.photo
import org.fartingaround.app.model.placeholders
import org.fartingaround.app.model.removeBlock
import org.fartingaround.app.model.removeDumpPhoto
import org.fartingaround.app.model.str
import org.fartingaround.app.model.updateBlock
import org.fartingaround.app.model.updatePhoto
import org.fartingaround.app.model.with
import org.fartingaround.app.model.withBlocks

/**
 * One story being written: where you are in it, what is open over it, and
 * every change you can make to it. The story itself lives in the store; what
 * is here is only about this visit.
 *
 * Changes run on the app's own scope, so the last one is kept when you leave.
 */
@Stable
class StoryPage(private val app: CaptureApp, val localId: String) {
	/** What is open over the page. */
	sealed interface Over {
		data object Post : Over
		data object Details : Over
		data object Words : Over
		data object Arrange : Over
		data class Photo(val ref: PhotoRef) : Over
		data class Voice(val block: String) : Over
		data class Pile(val block: String) : Over
		data class Posted(val to: String, val again: Boolean) : Over
	}

	/** Something just taken out, and how to put it back. Its files are only cleared away when the slip goes. */
	class Slip(val text: String, internal val files: List<String>, val undo: () -> Unit)

	/** The block being worked on: new things land after it. */
	var at by mutableStateOf<String?>(null)
	var over by mutableStateOf<Over?>(null)
	var slip by mutableStateOf<Slip?>(null)
		private set
	/** A block that should take the cursor when it appears. */
	var wantsCursor by mutableStateOf<String?>(null)

	fun edit(transform: (JsonObject) -> JsonObject): Job = app.scope.launch { app.storyStore.edit(localId, transform) }

	private fun change(transform: (LocalStory) -> LocalStory): Job = app.scope.launch {
		app.storyStore.update(localId) { transform(it).copy(docSync = SyncState.LOCAL, syncError = null) }
	}

	// ── Adding ──────────────────────────────────────────────────────────────

	/** Something just photographed, filmed, recorded or picked. Returns once it is in the story. */
	suspend fun add(cap: Captured) {
		val id = newBlockId(cap.kind)
		val ph = PendingMedia.placeholderFor(id)
		var landed: String? = null
		app.storyStore.update(localId) { cur ->
			val next = when (cap.kind) {
				"photo" -> {
					val photo = with(StoryDoc) { dumpPhoto(ph, cap.w, cap.h).takenAt(cap.place) }.with("takenAt", cap.takenAt)
					cur.doc.addPhotosAfter(at, listOf(photo)).let { (d, where) -> landed = where; d }
				}
				"audio" -> cur.doc.insertAfter(at, StoryDoc.audioBlock(id, ph, cap.mimeType, cap.durationMs)).also { landed = id }
				else -> cur.doc.insertAfter(at, StoryDoc.videoBlock(id, ph, cap.mimeType, cap.durationMs)).also { landed = id }
			}
			cur.copy(doc = next, pending = cur.pending + PendingMedia(id, cap.kind, cap.blobId, cap.mimeType, cap.durationMs), docSync = SyncState.LOCAL, syncError = null)
		}
		at = landed
	}

	fun addWords(block: JsonObject) {
		val id = block.str("id")
		val after = at
		edit { it.insertAfter(after, block) }
		at = id
		if (block["body"] != null) wantsCursor = id
	}

	/** A voice recorded over one photo, on its way up with the rest. */
	fun sayOver(ref: PhotoRef, img: String?, blobId: String, mimeType: String, durationMs: Long) {
		val id = newBlockId("audio")
		val p = PendingMedia(id, "audio", blobId, mimeType, durationMs)
		change { s -> s.copy(doc = s.doc.updatePhoto(ref, img) { it.with("audio", StoryDoc.photoAudio(id, p.placeholder, mimeType, durationMs)) }, pending = s.pending + p) }
	}

	// ── Taking out ──────────────────────────────────────────────────────────

	/** Files only [gone] used: a photo that is also the cover keeps its bytes. */
	private fun LocalStory.orphans(after: JsonObject): List<PendingMedia> {
		val used = after.placeholders()
		return pending.filter { it.placeholder !in used && it.placeholder in doc.placeholders() }
	}

	/** Change the story in a way that can be taken back. [back] puts it back into whatever the story is by then. */
	private fun take(text: String, out: (JsonObject) -> JsonObject, back: (JsonObject, JsonObject) -> JsonObject) {
		app.scope.launch {
			var before: LocalStory? = null
			var dropped = emptyList<PendingMedia>()
			app.storyStore.update(localId) { cur ->
				before = cur
				val next = out(cur.doc)
				dropped = cur.orphans(next)
				cur.copy(doc = next, pending = cur.pending - dropped.toSet(), docSync = SyncState.LOCAL, syncError = null)
			}
			val was = before ?: return@launch
			offer(Slip(text, dropped.map { it.blobId }) {
				change { cur ->
					val now = back(cur.doc, was.doc)
					val needed = now.placeholders()
					cur.copy(doc = now, pending = cur.pending + dropped.filter { d -> d.placeholder in needed && cur.pending.none { it.id == d.id } })
				}
			})
		}
	}

	/** Drop the changes that wait for Update: back to [posted], what readers have. */
	fun putBack(posted: JsonObject) = take("Back to what readers have", { posted }, { _, mine -> mine })

	private fun offer(next: Slip) { slip?.let { forget(it) }; slip = next }
	private fun forget(s: Slip) { if (s.files.isNotEmpty()) app.scope.launch { s.files.forEach { app.blobStore.delete(it) } } }

	/** The slip has been up long enough, or the page is closing. */
	fun letGo(s: Slip? = slip) { if (s != null && slip === s) { slip = null; forget(s) } }
	fun undo() { slip?.let { s -> slip = null; s.undo() } }

	fun takeOut(id: String, name: String) = take("$name taken out", { it.removeBlock(id) }) { now, was ->
		val i = was.blocks.indexOfFirst { it.str("id") == id }
		if (i < 0 || now.blocks.any { it.str("id") == id }) now
		// After whatever it stood after, if that is still there.
		else if (i == 0) now.withBlocks(listOf(was.blocks[0]) + now.blocks)
		else now.insertAfter(was.blocks[i - 1].str("id"), was.blocks[i])
	}

	fun takeOutPhoto(ref: PhotoRef) {
		if (ref.at == null) return takeOut(ref.block, "Photo")
		take("Photo taken out", { d -> d.removeDumpPhoto(ref.block, ref.at).let { n -> if (n.blocks.first { it.str("id") == ref.block }.objs("photos").isEmpty()) n.removeBlock(ref.block) else n } }) { now, was ->
			val photo = was.photo(ref) ?: return@take now
			if (now.blocks.none { it.str("id") == ref.block }) now.insertAfter(was.blocks.getOrNull(was.blocks.indexOfFirst { it.str("id") == ref.block } - 1)?.str("id"), was.blocks.first { it.str("id") == ref.block })
			else now.updateBlock(ref.block) { d -> val ps = d.objs("photos"); val i = ref.at.coerceAtMost(ps.size); d.with("photos", JsonArray(ps.take(i) + photo + ps.drop(i))) }
		}
	}

	fun unsay(ref: PhotoRef, img: String?) = take("Your voice is off that photo", { d -> d.updatePhoto(ref, img) { JsonObject(it - "audio") } }) { now, was ->
		now.updatePhoto(ref, img) { it.with("audio", was.photo(ref)?.obj("audio")) }
	}

	/** A new order, for the blocks or for a pile, that can be taken back. */
	fun reorder(text: String, change: (JsonObject) -> JsonObject) = take(text, change) { now, was ->
		val order = was.blocks.mapNotNull { it.str("id") }
		val rank = order.withIndex().associate { (i, id) -> id to i }
		now.withBlocks(now.blocks.sortedBy { rank[it.str("id")] ?: Int.MAX_VALUE }.map { b ->
			val before = was.blocks.firstOrNull { it.str("id") == b.str("id") }?.objs("photos").orEmpty().mapNotNull { it.str("imageId") }
			if (b.str("type") != "dump") b else b.with("photos", JsonArray(b.objs("photos").sortedBy { p -> before.indexOf(p.str("imageId")).let { if (it < 0) Int.MAX_VALUE else it } }))
		})
	}

	// ── Cover ───────────────────────────────────────────────────────────────

	/** Point the cover at [ref] (an image, or one still on this phone), or go without. [add] brings the bytes of one picked from the library. */
	fun cover(ref: String?, add: PendingMedia? = null) {
		fun put(d: JsonObject, id: JsonObject?): JsonObject = JsonObject(d - "coverImageId" - "coverFocus").let { bare -> if (id == null) bare else JsonObject(bare + id) }
		val next = ref?.let { JsonObject(mapOf("coverImageId" to JsonPrimitive(it))) }
		app.scope.launch {
			if (add != null) app.storyStore.update(localId) { it.copy(pending = it.pending + add) }
			take(if (ref == null) "No cover" else "That’s the cover now", { put(it, next) }) { now, was -> put(now, JsonObject(was.filterKeys { it == "coverImageId" || it == "coverFocus" })) }
		}
	}
}
