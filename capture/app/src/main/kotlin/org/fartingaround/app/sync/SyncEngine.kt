package org.fartingaround.app.sync

import org.fartingaround.app.data.BlobStore
import org.fartingaround.app.data.MediaInfo
import org.fartingaround.app.data.Settings
import org.fartingaround.app.data.StoryStore
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.PendingMedia
import org.fartingaround.app.model.SyncState
import org.fartingaround.app.model.afterPush
import org.fartingaround.app.model.afterStamp
import org.fartingaround.app.model.bool
import org.fartingaround.app.model.forServer
import org.fartingaround.app.model.inPlaceOf
import org.fartingaround.app.model.isOurs
import org.fartingaround.app.model.mapObjects
import org.fartingaround.app.model.obj
import org.fartingaround.app.model.stamped
import org.fartingaround.app.model.str
import org.fartingaround.app.model.tidied
import org.fartingaround.app.model.with
import org.fartingaround.app.net.ApiClient
import org.fartingaround.app.net.ApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Pushes a story to the site. Order, per story:
 *   1. every [PendingMedia]: upload (photo → multipart; audio/video → sign,
 *      PUT, confirm), then substitute its `pending:<id>` placeholder in the
 *      document with the real `imageId` / `key`;
 *   2. the document: POST when the server has never seen it (it picks the
 *      slug), otherwise a conditional PUT with If-Match = baseUpdatedAt.
 *      A 409 is stored on the story as [LocalStory.conflict] for the UI to
 *      resolve with [resolveConflict]; nothing is overwritten silently.
 *
 * What goes is the story as it stands. A stamp chosen for it
 * ([LocalStory.postTo]) goes on here, in the document that is sent; words
 * written while it is on its way stay as changes the site doesn't have yet
 * (see LocalStory.afterPush). Without a stamp, a posted story's words go to be
 * kept beside it (PUT …/waiting), and its readers see nothing new.
 *
 * Not reaching the site is not a failure: the story goes back to waiting and
 * the error says [SyncException.offline], so SyncWorker tries again later.
 *
 * Every step persists through StoryStore.update so a crash mid-way leaves a
 * resumable state and the UI (observing the store) shows progress live.
 */
class SyncEngine(
	private val stories: StoryStore,
	private val blobs: BlobStore,
	private val settings: Settings,
	private val api: ApiClient
) {
	class SyncException(message: String, val status: Int? = null, val offline: Boolean = false) : Exception(message)
	/** Thrown when the PUT was refused with 409; the conflict is already saved on the story. */
	class ConflictException(val localId: String) : Exception("The story was changed on the site. Choose which version to keep.")

	private suspend fun session(): ApiClient.Session {
		val s = settings.load()
		if (s.apiToken.isBlank()) throw SyncException("No capture token set. Open Settings.")
		return api.session(s.base, s.apiToken)
	}

	/** One send at a time per story: a draft being saved and the same story being posted take turns. */
	private val turns = ConcurrentHashMap<String, Mutex>()

	/**
	 * Send one story. [quiet] is a story saving itself, which leaves alone
	 * anything that a button was pressed for.
	 */
	suspend fun syncStory(localId: String, quiet: Boolean = false): LocalStory = turns.getOrPut(localId) { Mutex() }.withLock {
		val now = stories.get(localId) ?: throw SyncException("Story no longer exists")
		if (!now.isDirty || (quiet && now.postTo != null)) return@withLock now
		if (now.conflict != null) throw ConflictException(localId)
		try {
			if (now.postTo != null && now.stampOnly) stampOnly(now) else send(localId)
		} catch (e: CancellationException) {
			// Stopped half way (the signal went, or Android wanted the room): it is waiting again, not on its way.
			withContext(NonCancellable) { stories.update(localId) { it.waiting() } }
			throw e
		}
	}

	/** Change who sees it, and leave the words for later. */
	private suspend fun stampOnly(story: LocalStory): LocalStory = reaching(story.localId) {
		val to = story.postTo!!
		val now = when (val r = session().putStamp(story.slug!!, to, story.baseUpdatedAt)) {
			is ApiClient.PutResult.Saved -> r.now
			is ApiClient.PutResult.Conflict ->
				if (isOurs(story.doc.tidied().stamped(to).forServer(), r.current)) r.asSite() else conflict(story.localId, r)
			ApiClient.PutResult.Unknown -> throw SyncException("Your site needs its latest version before it can do this by itself. Update sends the stamp and your changes together.")
		}
		stories.update(story.localId) { it.afterStamp(story, now.newest, now.posted) } ?: throw SyncException("Story no longer exists")
	}

	private fun ApiClient.PutResult.Conflict.asSite() = posted?.let { ApiClient.SiteStory(it, current) } ?: ApiClient.SiteStory(current, null)

	private suspend fun conflict(localId: String, r: ApiClient.PutResult.Conflict): Nothing {
		stories.update(localId) { it.copy(conflict = r.current, conflictPosted = r.posted, docSync = SyncState.ERROR, syncError = "Changed on the site since you last synced.") }
		throw ConflictException(localId)
	}

	/** Say on the story what went wrong, unless it is only the signal. */
	private suspend fun <T> reaching(localId: String, block: suspend () -> T): T = try {
		block()
	} catch (e: ConflictException) {
		throw e
	} catch (e: CancellationException) {
		throw e
	} catch (e: Exception) {
		stories.update(localId) { if (e.isOffline()) it.waiting(e.message) else it.copy(docSync = SyncState.ERROR, syncError = e.message) }
		throw wrap(e)
	}

	private fun LocalStory.waiting(why: String? = null) =
		copy(docSync = SyncState.LOCAL, syncError = why, pending = pending.map { if (it.sync == SyncState.SYNCING) it.copy(sync = SyncState.LOCAL) else it })

	private suspend fun send(localId: String): LocalStory {
		val session = try { session() } catch (e: SyncException) {
			stories.update(localId) { it.copy(docSync = SyncState.ERROR, syncError = e.message) }
			throw e
		}
		var story = stories.update(localId) { it.copy(docSync = SyncState.SYNCING, syncError = null) }
			?: throw SyncException("Story no longer exists")

		// 1. Media, including any added while the rest was going up.
		while (story.pending.isNotEmpty()) {
			val p = story.pending.first()
			stories.update(localId) { s -> s.copy(pending = s.pending.map { if (it.id == p.id) it.copy(sync = SyncState.SYNCING, error = null) else it }) }
			try {
				story = uploadPending(session, localId, p)
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				if (e.isOffline()) { stories.update(localId) { it.waiting(e.message) }; throw wrap(e) }
				val msg = e.message ?: "upload failed"
				stories.update(localId) { s ->
					s.copy(docSync = SyncState.ERROR, syncError = msg, pending = s.pending.map { if (it.id == p.id) it.copy(sync = SyncState.ERROR, error = msg) else it })
				}
				throw wrap(e)
			}
		}

		// 2. Document.
		return pushDoc(session, localId)
	}

	/**
	 * After a 409: keep what's on the phone, or take the site's copy. Keeping
	 * mine makes it the next version after the one the site has now. It still
	 * has to be sent, and if the site's has changed yet again, it asks again.
	 * It is the words that are kept: whether the story is out, and who sees it,
	 * is as the site has it.
	 */
	suspend fun resolveConflict(localId: String, keepMine: Boolean): LocalStory {
		val before = stories.get(localId) ?: throw SyncException("Story no longer exists")
		val server = before.conflict ?: return before
		if (keepMine) return stories.update(localId) {
			it.copy(
				doc = it.doc.inPlaceOf(server), posted = if (server.bool("draft") == true) null else it.conflictPosted ?: server,
				slug = server.str("slug") ?: it.slug, baseUpdatedAt = server.str("updatedAt"), conflict = null, conflictPosted = null, docSync = SyncState.LOCAL, syncError = null
			)
		} ?: throw SyncException("Story no longer exists")
		val next = stories.update(localId) { s ->
			s.copy(doc = server, posted = s.conflictPosted, baseUpdatedAt = server.str("updatedAt"), pending = emptyList(), conflict = null, conflictPosted = null, postTo = null, stampOnly = false, docSync = SyncState.SYNCED, syncError = null)
		} ?: throw SyncException("Story no longer exists")
		// Taking theirs means any media we hadn't uploaded yet has nowhere to go.
		before.pending.forEach { blobs.delete(it.blobId) }
		return next
	}

	/**
	 * Fetch the site's stories into the local store — by default the drafts, the
	 * posted ones with changes waiting for Update, and whatever is on the phone
	 * already; everything with [includePublished]. A local copy with unsynced edits is
	 * never clobbered; one already at the site's version is skipped.
	 *
	 * Also the place a story deleted on the site leaves the phone: a local copy
	 * that came from the site, has nothing unsynced, and is no longer in the
	 * site's list is forgotten. One with unsynced work is kept.
	 */
	suspend fun pullDrafts(includePublished: Boolean = false): Int {
		val session = session()
		val asked = java.time.Instant.now()
		// The whole list, always: only that can say a story is gone.
		val all = session.listStories()
		var n = 0
		for (summary in all) {
			val slug = summary.str("slug") ?: continue
			val local = stories.bySlug(slug)
			val beingWritten = summary.bool("draft") == true || summary.str("waitingAt") != null
			if (!includePublished && !beingWritten && local == null) continue
			if (local != null && (local.isDirty || local.baseUpdatedAt == (summary.str("waitingAt") ?: summary.str("updatedAt")))) continue
			stories.upsertFromServer(session.getStory(slug))
			n++
		}
		val onSite = all.mapNotNull { it.str("slug") }.toSet()
		for (local in stories.stories.value.values.toList()) {
			val slug = local.slug ?: continue // never synced: only the phone has it
			if (slug in onSite || local.isDirty) continue
			// Touched after the list was asked for (a sync that just created it): not in that list yet.
			val touched = runCatching { java.time.Instant.parse(local.updatedAt) }.getOrNull()
			if (touched == null || !touched.isBefore(asked)) continue
			stories.delete(local.localId)
		}
		return n
	}

	private suspend fun pushDoc(session: ApiClient.Session, localId: String): LocalStory {
		val story = stories.get(localId) ?: throw SyncException("Story no longer exists")
		// Something added in the moment since the last upload. It goes too.
		if (story.pending.isNotEmpty()) return send(localId)
		val words = story.doc.tidied().forServer()
		val out = words.stamped(story.postTo)
		/** Kept beside a posted story, not sent to its readers. */
		val waits = !story.isDraft && story.postTo == null
		return reaching(localId) {
			val now: ApiClient.SiteStory = if (story.slug == null) {
				val made = if (story.askedToCreate) findOurs(session, out) else null
				stories.update(localId) { it.copy(askedToCreate = true) }
				ApiClient.SiteStory(made ?: session.createStory(out), null)
			} else {
				suspend fun put(base: String?) = if (!waits) session.putStory(story.slug, out, base) else try {
					session.putWaiting(story.slug, out, base)
				} catch (e: ApiException) {
					if (e.code == "story_not_found") throw SyncException("This story was thrown away on your site. Press Update to put it back there.") else throw e
				}
				var r = put(story.baseUpdatedAt)
				fun sentAlready(c: ApiClient.PutResult.Conflict) = isOurs(out, c.current) && (waits || c.posted == null)
				// The site has these very words, from our last save, whose answer never
				// reached us. Only the button is new: press it on those.
				(r as? ApiClient.PutResult.Conflict)?.let { if (!sentAlready(it) && isOurs(words, it.current)) r = put(it.current.str("updatedAt")) }
				when (val last = r) {
					is ApiClient.PutResult.Saved -> last.now
					// Our own last save. Not somebody else's change.
					is ApiClient.PutResult.Conflict -> if (sentAlready(last)) last.asSite() else conflict(localId, last)
					// A site from before it kept these: they wait on the phone, as they used to.
					ApiClient.PutResult.Unknown ->
						if (waits) return@reaching stories.update(localId) { it.waiting() }!! else throw SyncException("Your site doesn’t have this story any more.")
				}
			}
			stories.update(localId) { it.afterPush(story, now.newest, now.posted) } ?: throw SyncException("Story deleted during sync")
		}
	}

	/** The story we asked for and never heard about, if the site did make it. */
	private suspend fun findOurs(session: ApiClient.Session, out: JsonObject): JsonObject? = session.listStories()
		.filter { it.str("title").orEmpty() == out.str("title").orEmpty().trim() && it.str("date") == out.str("date") }
		.mapNotNull { it.str("slug") }
		.filter { stories.bySlug(it) == null }
		.firstNotNullOfOrNull { slug -> session.getStory(slug).newest.takeIf { isOurs(out, it) } }

	// ── Media ────────────────────────────────────────────────────────────────

	private suspend fun uploadPending(session: ApiClient.Session, localId: String, p: PendingMedia): LocalStory {
		val file = blobs.file(p.blobId)
		// Taken out of the story while it was going up: its bytes are not ours to
		// clear away, because the editor may still be offering to put it back.
		var wanted = true
		if (!file.isFile) {
			// The flag says local but the bytes are gone: drop the reference rather than retry forever.
			return stories.update(localId) { s ->
				s.copy(
					pending = s.pending.filterNot { it.id == p.id },
					// …including the cover, when it was this photo.
					doc = dropPlaceholder(s.doc, p.placeholder).let { d -> if (d.str("coverImageId") == p.placeholder) JsonObject(d - "coverImageId") else d }
				)
			}!!
		}
		return when (p.kind) {
			"photo" -> {
				val r = session.uploadPhoto(file, p.mimeType, "${p.id}.${MediaInfo.extFor(p.mimeType)}")
				val imageId = r.str("imageId") ?: throw SyncException("server returned no imageId")
				val done = stories.update(localId) { s ->
					wanted = s.pending.any { it.id == p.id }
					s.copy(pending = s.pending.filterNot { it.id == p.id }, doc = s.doc.mapObjects { o ->
						if (o.str("imageId") != p.placeholder) o
						else {
							var next = o.with("imageId", imageId)
							// A dump photo (no `type`) wants the layout + ordering data; a photo block just the id.
							if (o.str("type") == null) {
								next = next.with("w", r["w"]).with("h", r["h"]).with("takenAt", r["takenAt"])
							}
							// What the file says about where it was taken (private to the author):
							// the site's reading, else what this phone read when the photo was added.
							next = next.with("exif", r["exif"] ?: o["exif"])
							next
						}
					// The story's cover can be this same photo (or a cover-only upload): point it at the real image too.
					}.let { d -> if (d.str("coverImageId") == p.placeholder) d.with("coverImageId", imageId) else d })
				}!!
				if (wanted) blobs.delete(p.blobId)
				done
			}
			"audio", "video" -> {
				// Trust the file's own header over the label it arrived with: a shared
				// .mp4 can come in as "video/mpeg", which the site refuses (bad_mime).
				val mime = MediaInfo.containerMime(file, p.kind, p.mimeType)
				val signed = session.signMedia(p.kind, mime, p.id)
				val key = signed.str("key") ?: throw SyncException("server returned no key")
				api.signedPut(signed.str("url")!!, file, mime)
				session.confirmMedia(listOf(key))
				val keepLocal = p.kind == "audio" // small, and wanted for playback/transcription offline
				val done = stories.update(localId) { s ->
					wanted = s.pending.any { it.id == p.id }
					s.copy(
						pending = s.pending.filterNot { it.id == p.id },
						localFiles = if (keepLocal && wanted) s.localFiles + (p.id to p.blobId) else s.localFiles,
						doc = s.doc.mapObjects { o ->
							when (p.placeholder) {
								// Also correct the stored type, so playback isn't served with the wrong label.
								o.str("r2Key") -> o.with("r2Key", key).with("mimeType", mime)
								o.str("key") -> o.with("key", key).with("mimeType", mime)
								else -> o
							}
						}
					)
				}!!
				if (!keepLocal && wanted) blobs.delete(p.blobId)
				done
			}
			else -> throw SyncException("unknown media kind ${p.kind}")
		}
	}

	/** Remove whatever referenced a placeholder whose bytes vanished: the dump photo, the block, or the photo's audio caption. */
	private fun dropPlaceholder(doc: JsonObject, placeholder: String): JsonObject = doc.mapObjects { o ->
		var next = o
		(o["photos"] as? JsonArray)?.let { photos ->
			next = next.with("photos", JsonArray(photos.filter { (it as? JsonObject)?.str("imageId") != placeholder }))
		}
		(o["blocks"] as? JsonArray)?.let { blocks ->
			next = next.with("blocks", JsonArray(blocks.filter { b ->
				val bo = b as? JsonObject
				bo?.str("imageId") != placeholder && bo?.str("r2Key") != placeholder
			}))
		}
		if (o.obj("audio")?.str("key") == placeholder) next = JsonObject(next - "audio")
		next
	}

	/** The site couldn't be reached, or is too busy to answer: nothing wrong with the story. */
	private fun Exception.isOffline() = this is ApiException && (offline || status in setOf(408, 429, 502, 503, 504))

	private fun wrap(e: Exception) = when (e) {
		is SyncException, is ConflictException -> e
		is ApiException -> SyncException(e.message ?: "Sync failed", e.status, e.isOffline())
		else -> SyncException(e.message ?: e.toString())
	}
}
