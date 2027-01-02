package org.fartingaround.app.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate
import java.time.ZoneId

/*
 * Typed, immutable access to a Story kept as JsonObject. Every mutator
 * returns a new object and leaves everything it doesn't know about intact.
 * Field names follow src/lib/types.js on the web side exactly.
 */

// ── Reading ─────────────────────────────────────────────────────────────────

fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
fun JsonObject.long(k: String): Long? = (this[k] as? JsonPrimitive)?.longOrNull
fun JsonObject.dbl(k: String): Double? = (this[k] as? JsonPrimitive)?.doubleOrNull
fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.booleanOrNull
fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray) ?: emptyList()
fun JsonObject.objs(k: String): List<JsonObject> = arr(k).mapNotNull { it as? JsonObject }
fun JsonObject.strs(k: String): List<String> = arr(k).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

/** Copy with one key set, or removed when [v] is null. */
fun JsonObject.with(k: String, v: JsonElement?): JsonObject =
	JsonObject(if (v == null || v is JsonNull) this - k else this + (k to v))

fun JsonObject.with(k: String, v: String?) = with(k, v?.let(::JsonPrimitive))
fun JsonObject.with(k: String, v: Number?) = with(k, v?.let(::JsonPrimitive))
fun JsonObject.with(k: String, v: Boolean?) = with(k, v?.let(::JsonPrimitive))
fun JsonObject.withStrings(k: String, v: List<String>) = with(k, JsonArray(v.map(::JsonPrimitive)))

/** Serialize one of our typed snapshots into the document. */
inline fun <reified T> JsonObject.withTyped(k: String, v: T?): JsonObject =
	with(k, v?.let { AppJson.encodeToJsonElement(kotlinx.serialization.serializer<T>(), it) })

inline fun <reified T> JsonObject.typed(k: String): T? =
	this[k]?.let { runCatching { AppJson.decodeFromJsonElement(kotlinx.serialization.serializer<T>(), it) }.getOrNull() }

// ── Story-level ─────────────────────────────────────────────────────────────

object StoryDoc {
	/** A fresh draft dated today, nothing in it. */
	fun empty(now: String = nowIso()): JsonObject = JsonObject(
		mapOf(
			"title" to JsonPrimitive(""),
			"date" to JsonPrimitive(LocalDate.now(ZoneId.systemDefault()).toString()),
			"location" to JsonPrimitive(""),
			"summary" to JsonPrimitive(""),
			"tags" to JsonArray(emptyList()),
			"blocks" to JsonArray(emptyList()),
			"draft" to JsonPrimitive(true),
			"createdAt" to JsonPrimitive(now),
			"updatedAt" to JsonPrimitive(now)
		)
	)

	// Block builders. Shapes per types.js; ids per the server's convention.
	fun textBlock(body: String) = JsonObject(mapOf("type" to JsonPrimitive("text"), "id" to JsonPrimitive(newBlockId("text")), "body" to JsonPrimitive(body)))
	fun pullBlock(body: String) = JsonObject(mapOf("type" to JsonPrimitive("pull"), "id" to JsonPrimitive(newBlockId("pull")), "body" to JsonPrimitive(body)))
	fun headingBlock(body: String = "") = JsonObject(mapOf("type" to JsonPrimitive("heading"), "id" to JsonPrimitive(newBlockId("heading")), "body" to JsonPrimitive(body)))
	fun codeBlock(body: String = "") = JsonObject(mapOf("type" to JsonPrimitive("code"), "id" to JsonPrimitive(newBlockId("code")), "body" to JsonPrimitive(body)))
	fun asideBlock(body: String = "") = JsonObject(mapOf("type" to JsonPrimitive("aside"), "id" to JsonPrimitive(newBlockId("aside")), "body" to JsonPrimitive(body)))
	fun dividerBlock() = JsonObject(mapOf("type" to JsonPrimitive("divider"), "id" to JsonPrimitive(newBlockId("divider"))))

	fun photoBlock(imageIdOrPlaceholder: String, caption: String? = null) =
		JsonObject(mapOf("type" to JsonPrimitive("photo"), "id" to JsonPrimitive(newBlockId("photo")), "imageId" to JsonPrimitive(imageIdOrPlaceholder)))
			.with("caption", caption)

	fun dumpPhoto(imageIdOrPlaceholder: String, w: Int?, h: Int?, caption: String? = null) =
		JsonObject(mapOf("imageId" to JsonPrimitive(imageIdOrPlaceholder))).with("w", w).with("h", h).with("caption", caption)

	/**
	 * The same photo, noting where its file says it was taken. Kept in `exif`,
	 * as the site does: private to the author, never shown to readers, there so
	 * the editor can offer it as the story's location.
	 */
	fun JsonObject.takenAt(place: Pair<Double, Double>?): JsonObject =
		if (place == null) this else with("exif", JsonObject((obj("exif") ?: JsonObject(emptyMap())) + mapOf("lat" to JsonPrimitive(place.first), "lon" to JsonPrimitive(place.second))))

	fun dumpBlock(photos: List<JsonObject>) = JsonObject(
		mapOf(
			"type" to JsonPrimitive("dump"), "id" to JsonPrimitive(newBlockId("dump")),
			"photos" to JsonArray(photos), "size" to JsonPrimitive("wide"), "rowSize" to JsonPrimitive("m"), "map" to JsonPrimitive("none")
		)
	)

	/** `id` doubles as the server media id; `r2Key` holds the placeholder until uploaded. */
	fun audioBlock(id: String, keyOrPlaceholder: String, mimeType: String, durationMs: Long?) =
		JsonObject(mapOf("type" to JsonPrimitive("audio"), "id" to JsonPrimitive(id), "r2Key" to JsonPrimitive(keyOrPlaceholder), "mimeType" to JsonPrimitive(mimeType)))
			.with("durationMs", durationMs)

	fun videoBlock(id: String, keyOrPlaceholder: String, mimeType: String, durationMs: Long?) =
		JsonObject(mapOf("type" to JsonPrimitive("video"), "id" to JsonPrimitive(id), "r2Key" to JsonPrimitive(keyOrPlaceholder), "mimeType" to JsonPrimitive(mimeType), "size" to JsonPrimitive("wide")))
			.with("durationMs", durationMs)

	/** A dump photo's spoken caption, pre-upload. */
	fun photoAudio(id: String, keyOrPlaceholder: String, mimeType: String, durationMs: Long?) =
		JsonObject(mapOf("id" to JsonPrimitive(id), "key" to JsonPrimitive(keyOrPlaceholder), "mimeType" to JsonPrimitive(mimeType)))
			.with("durationMs", durationMs)
}

val JsonObject.blocks: List<JsonObject> get() = objs("blocks")
fun JsonObject.withBlocks(blocks: List<JsonObject>): JsonObject = with("blocks", JsonArray(blocks))
fun JsonObject.appendBlock(block: JsonObject): JsonObject = withBlocks(blocks + block)
fun JsonObject.removeBlock(id: String): JsonObject = withBlocks(blocks.filterNot { it.str("id") == id })
fun JsonObject.updateBlock(id: String, f: (JsonObject) -> JsonObject): JsonObject =
	withBlocks(blocks.map { if (it.str("id") == id) f(it) else it })

/** Move a block up (-1) or down (+1); no-op at the ends. */
fun JsonObject.moveBlock(id: String, delta: Int): JsonObject {
	val list = blocks.toMutableList()
	val i = list.indexOfFirst { it.str("id") == id }
	val j = i + delta
	if (i < 0 || j < 0 || j >= list.size) return this
	val b = list.removeAt(i); list.add(j, b)
	return withBlocks(list)
}

/** Put a block right after another one, or at the end when there is no such block. */
fun JsonObject.insertAfter(afterId: String?, block: JsonObject): JsonObject {
	val i = blocks.indexOfFirst { it.str("id") == afterId }
	return if (i < 0) appendBlock(block) else withBlocks(blocks.take(i + 1) + block + blocks.drop(i + 1))
}

/** Move a block to a place in the list (0 is the top). */
fun JsonObject.moveBlockTo(id: String, to: Int): JsonObject {
	val list = blocks.toMutableList()
	val i = list.indexOfFirst { it.str("id") == id }
	if (i < 0) return this
	val b = list.removeAt(i)
	list.add(to.coerceIn(0, list.size), b)
	return withBlocks(list)
}

/** Write a block's words, making the paragraph when it isn't there yet: the empty one at the end of the page is not in the story until something is typed in it. */
fun JsonObject.withWords(id: String, body: String): JsonObject = when {
	blocks.any { it.str("id") == id } -> updateBlock(id) { it.with("body", body) }
	body.isBlank() -> this
	else -> appendBlock(StoryDoc.textBlock(body).with("id", id))
}

private val WORDS = setOf("text", "heading", "pull", "aside", "code")

/** Without the words blocks nobody wrote in. Left where they are on the phone; never sent. */
fun JsonObject.tidied(): JsonObject {
	val kept = blocks.filterNot { it.str("type") in WORDS && it.str("body").isNullOrBlank() && it.str("caption").isNullOrBlank() }
	return if (kept.size == blocks.size) this else withBlocks(kept)
}

/** Nothing of anyone's in it: a story opened and left again. */
val JsonObject.isUntouched: Boolean get() =
	tidied().blocks.isEmpty() && listOf("title", "location", "summary", "coverImageId").all { str(it).isNullOrBlank() } && strs("tags").isEmpty() && obj("coords") == null

/** The leading text block is "notes" in the capture UI: read it… */
val JsonObject.notes: String get() = blocks.firstOrNull { it.str("type") == "text" }?.str("body") ?: ""

/** …and write it (created at the top when missing, removed when blanked). */
fun JsonObject.withNotes(text: String): JsonObject {
	val first = blocks.firstOrNull { it.str("type") == "text" }
	return when {
		first != null && text.isBlank() -> removeBlock(first.str("id")!!)
		first != null -> updateBlock(first.str("id")!!, { it.with("body", text) })
		text.isBlank() -> this
		else -> withBlocks(listOf(StoryDoc.textBlock(text)) + blocks)
	}
}

// ── Notes: stories with no title (specs/notes-titleless-posts.md) ────────────

private fun clipLabel(text: String?, max: Int = 80): String? {
	val line = text?.trim()?.lineSequence()?.firstOrNull()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
	if (line.isEmpty()) return null
	if (line.length <= max) return line
	val cut = line.take(max - 1)
	val at = cut.lastIndexOf(' ')
	return (if (at > max * 0.6) cut.take(at) else cut).trimEnd() + "…"
}

/**
 * What to call a story where a title is needed (lists). The title when there
 * is one; otherwise, as on the site: the summary, a caption, the first line of
 * text, the start of a transcript, or the kind and date.
 */
val JsonObject.label: String get() {
	str("title")?.trim()?.takeIf { it.isNotEmpty() && !it.equals("Untitled", ignoreCase = true) }?.let { return it }
	clipLabel(str("summary"))?.let { return it }
	val bs = blocks
	bs.firstNotNullOfOrNull { b -> clipLabel(b.str("caption")) ?: if (b.str("type") == "dump") b.objs("photos").firstNotNullOfOrNull { clipLabel(it.str("caption")) } else null }?.let { return it }
	bs.firstNotNullOfOrNull { b -> if (b.str("type") in setOf("text", "pull", "aside")) clipLabel(b.str("body")) else null }?.let { return it }
	bs.firstNotNullOfOrNull { b -> if (b.str("type") == "audio") clipLabel(b.str("transcript")) else null }?.let { return it }
	val kind = when (bs.firstOrNull { it.str("type") != "divider" }?.str("type")) {
		"photo" -> "Photo"
		"dump", "gallery", "diptych" -> "Photos"
		"audio" -> "Recording"
		"video" -> "Video"
		else -> "Note"
	}
	val day = runCatching { LocalDate.parse(str("date") ?: "").format(java.time.format.DateTimeFormatter.ofPattern("MMM d")) }.getOrNull()
	return if (day != null) "$kind · $day" else kind
}

/**
 * Add photos the way a trip wants them: into the existing dump if there is
 * one; otherwise, once there are three or more photos in total (counting
 * loose photo blocks already in the story), gather them all into one dump
 * where the first photo sat; below that, as photo blocks.
 */
fun JsonObject.addPhotos(photos: List<JsonObject>): JsonObject {
	if (photos.isEmpty()) return this
	val dump = blocks.lastOrNull { it.str("type") == "dump" }
	if (dump != null) return updateBlock(dump.str("id")!!) { d -> d.with("photos", JsonArray(d.objs("photos") + photos)) }

	val loose = blocks.filter { it.str("type") == "photo" }
	if (loose.size + photos.size >= 3) {
		val merged = loose.map { it.asDumpPhoto() } + photos
		val firstIdx = blocks.indexOfFirst { it.str("type") == "photo" }
		val rest = blocks.filterNot { it.str("type") == "photo" }
		val at = if (firstIdx < 0) rest.size else minOf(firstIdx, rest.size)
		return withBlocks(rest.take(at) + StoryDoc.dumpBlock(merged) + rest.drop(at))
	}
	return photos.fold(this) { doc, p -> doc.appendBlock(p.asPhotoBlock()) }
}

/**
 * Add photos after the block being worked on. Into a pile when that is where
 * you are; otherwise beside it, where three or more photos in a row (the ones
 * already there counted) become one pile. With no such block, [addPhotos].
 *
 * Returns the story and the block the photos are in, so the next ones follow.
 */
fun JsonObject.addPhotosAfter(afterId: String?, photos: List<JsonObject>): Pair<JsonObject, String?> {
	val list = blocks
	val i = list.indexOfFirst { it.str("id") == afterId }
	if (photos.isEmpty()) return this to afterId
	if (i < 0) {
		val next = addPhotos(photos)
		return next to next.blocks.lastOrNull { it.str("type") == "dump" || it.str("type") == "photo" }?.str("id")
	}
	if (list[i].str("type") == "dump") return updateBlock(afterId!!) { d -> d.with("photos", JsonArray(d.objs("photos") + photos)) } to afterId

	// The run of single photos we are standing in, if any.
	var from = i + 1; var to = i + 1
	if (list[i].str("type") == "photo") {
		from = i; while (from > 0 && list[from - 1].str("type") == "photo") from--
		while (to < list.size && list[to].str("type") == "photo") to++
	}
	val run = list.subList(from, to)
	if (run.size + photos.size >= 3) {
		val at = i + 1 - from
		val loose = run.map { it.asDumpPhoto() }
		val dump = StoryDoc.dumpBlock(loose.take(at) + photos + loose.drop(at))
		return withBlocks(list.take(from) + dump + list.drop(to)) to dump.str("id")
	}
	val added = photos.map { it.asPhotoBlock() }
	return withBlocks(list.take(i + 1) + added + list.drop(i + 1)) to added.last().str("id")
}

/**
 * Put what another app shared into a story. In a new one the words come first
 * and a subject is its title; in one already started everything goes at the
 * end, where it can be seen to have arrived, and its title stays.
 */
fun JsonObject.withShared(photos: List<JsonObject>, others: List<JsonObject>, text: String?, subject: String?): JsonObject {
	var d = if (str("title").isNullOrBlank() && blocks.isEmpty()) with("title", subject?.trim().orEmpty()) else this
	if (!text.isNullOrBlank()) d = d.appendBlock(StoryDoc.textBlock(text.trim()))
	others.forEach { d = d.appendBlock(it) }
	val end = d.blocks.lastOrNull()?.str("id")
	return d.addPhotosAfter(end, photos).first
}

/** What a photo carries whichever way it is shown. */
private val PHOTO_FIELDS = listOf("w", "h", "caption", "alt", "exif", "takenAt")
private fun JsonObject.asDumpPhoto(): JsonObject = PHOTO_FIELDS.fold(StoryDoc.dumpPhoto(str("imageId") ?: "", null, null)) { p, k -> p.with(k, this[k]) }
private fun JsonObject.asPhotoBlock(): JsonObject = PHOTO_FIELDS.fold(StoryDoc.photoBlock(str("imageId") ?: "")) { b, k -> b.with(k, this[k]) }

/** One photo in a story: a block of its own, or the [at]th in a pile. */
data class PhotoRef(val block: String, val at: Int? = null)

fun JsonObject.photo(ref: PhotoRef): JsonObject? =
	blocks.firstOrNull { it.str("id") == ref.block }?.let { b -> if (ref.at == null) b else b.objs("photos").getOrNull(ref.at) }

fun JsonObject.updatePhoto(ref: PhotoRef, f: (JsonObject) -> JsonObject): JsonObject =
	if (ref.at == null) updateBlock(ref.block, f) else updateDumpPhoto(ref.block, ref.at, f)

/**
 * Update the photo that was [img] when its page was opened. Its place in the
 * pile may have changed since, or its name (once it is uploaded); if it has
 * gone, nothing is written on the one that took its place.
 */
fun JsonObject.updatePhoto(ref: PhotoRef, img: String?, f: (JsonObject) -> JsonObject): JsonObject {
	val now = photo(ref)?.str("imageId")
	if (now == img) return updatePhoto(ref, f)
	blocks.firstOrNull { it.str("id") == ref.block }?.objs("photos")?.indexOfFirst { it.str("imageId") == img }?.takeIf { it >= 0 }?.let { return updatePhoto(PhotoRef(ref.block, it), f) }
	return if (PendingMedia.isPlaceholder(img) && now != null && !PendingMedia.isPlaceholder(now)) updatePhoto(ref, f) else this
}

/** Every photo with nothing said about it for someone who can't see it. */
fun JsonObject.undescribed(): List<PhotoRef> = blocks.flatMap { b ->
	val id = b.str("id") ?: return@flatMap emptyList()
	when (b.str("type")) {
		"photo" -> if (b.str("alt").isNullOrBlank()) listOf(PhotoRef(id)) else emptyList()
		"dump" -> b.objs("photos").mapIndexedNotNull { i, p -> if (p.str("alt").isNullOrBlank()) PhotoRef(id, i) else null }
		else -> emptyList()
	}
}

/** Move a photo inside its pile. */
fun JsonObject.moveDumpPhoto(blockId: String, from: Int, to: Int): JsonObject = updateBlock(blockId) { d ->
	val list = d.objs("photos").toMutableList()
	if (from !in list.indices) d else { val p = list.removeAt(from); list.add(to.coerceIn(0, list.size), p); d.with("photos", JsonArray(list)) }
}

/** Put a pile in a new order, given as the old positions. Ignored if the pile has changed size since. */
fun JsonObject.sortDump(blockId: String, order: List<Int>): JsonObject = updateBlock(blockId) { d ->
	val list = d.objs("photos")
	if (order.sorted() != list.indices.toList()) d else d.with("photos", JsonArray(order.map { list[it] }))
}

/** Put the blocks in the order of [ids]. Any not named keep their order, after them. */
fun JsonObject.sortBlocks(ids: List<String>): JsonObject {
	val rank = ids.withIndex().associate { (i, id) -> id to i }
	return withBlocks(blocks.sortedBy { rank[it.str("id")] ?: Int.MAX_VALUE })
}

/** Oldest first, by when each was taken. Photos that don't say keep their order, at the end. */
fun JsonObject.sortDumpByTime(blockId: String): JsonObject = updateBlock(blockId) { d ->
	d.with("photos", JsonArray(d.objs("photos").sortedWith(compareBy(nullsLast()) { it.str("takenAt") })))
}

/**
 * Where a photo in this story was taken, for "use the photo's location": the
 * first photo that knows. A dump photo's chosen location (`coords`) counts as
 * well as what any photo's file said (`exif`).
 */
fun JsonObject.photoLocation(): Coords? {
	fun JsonObject?.place(): Coords? { val lat = this?.dbl("lat") ?: return null; val lon = this?.dbl("lon") ?: return null; return Coords(lat, lon) }
	for (b in blocks) when (b.str("type")) {
		"photo" -> b.obj("exif").place()?.let { return it }
		"dump" -> for (p in b.objs("photos")) (p.obj("coords").place() ?: p.obj("exif").place())?.let { return it }
	}
	return null
}

/** The photo that stands for the story when it has no cover. */
fun JsonObject.firstPhoto(): String? = photoIds().firstOrNull()

/** Every photo in the story, in order. */
fun JsonObject.photoIds(): List<String> = blocks.flatMap { b ->
	when (b.str("type")) {
		"photo" -> listOf(b.str("imageId"))
		"dump" -> b.objs("photos").map { it.str("imageId") }
		"diptych" -> listOf(b.obj("left")?.str("imageId"), b.obj("right")?.str("imageId"))
		else -> emptyList()
	}
}.filterNotNull().filter { it.isNotBlank() }

/** Update one photo inside a dump block by index. */
fun JsonObject.updateDumpPhoto(blockId: String, index: Int, f: (JsonObject) -> JsonObject): JsonObject =
	updateBlock(blockId) { d -> d.with("photos", JsonArray(d.objs("photos").mapIndexed { i, p -> if (i == index) f(p) else p })) }

fun JsonObject.removeDumpPhoto(blockId: String, index: Int): JsonObject =
	updateBlock(blockId) { d -> d.with("photos", JsonArray(d.objs("photos").filterIndexed { i, _ -> i != index })) }

/** 📷 / 🎙 / 🎬 counts for list rows. */
data class MediaCounts(val photos: Int, val audio: Int, val video: Int)
fun JsonObject.mediaCounts(): MediaCounts {
	var p = 0; var a = 0; var v = 0
	for (b in blocks) when (b.str("type")) {
		"photo" -> p++
		"diptych" -> p += 2
		"gallery" -> p += b.objs("items").size
		"dump" -> { val ph = b.objs("photos"); p += ph.size; a += ph.count { it.obj("audio") != null } }
		"audio" -> a++
		"video" -> v++
	}
	return MediaCounts(p, a, v)
}

/** Every string value equal to a `pending:` placeholder, anywhere in the document. */
fun JsonObject.placeholders(): Set<String> {
	val out = mutableSetOf<String>()
	fun walk(e: JsonElement) {
		when (e) {
			is JsonObject -> e.values.forEach(::walk)
			is JsonArray -> e.forEach(::walk)
			is JsonPrimitive -> e.contentOrNull?.let { if (PendingMedia.isPlaceholder(it)) out += it }
		}
	}
	walk(this)
	return out
}

/**
 * Deep-map every object in the document. [f] receives each JsonObject (after
 * its children were mapped) and returns a replacement. Used to swap a
 * placeholder for the real server value once media is uploaded.
 */
fun JsonObject.mapObjects(f: (JsonObject) -> JsonObject): JsonObject {
	fun walk(e: JsonElement): JsonElement = when (e) {
		is JsonObject -> f(JsonObject(e.mapValues { (_, v) -> walk(v) }))
		is JsonArray -> JsonArray(e.map(::walk))
		else -> e
	}
	return walk(this) as JsonObject
}

/** What goes over the wire: the document minus server-owned timestamps. */
fun JsonObject.forServer(): JsonObject = JsonObject(this - "createdAt" - "updatedAt")
