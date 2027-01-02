package org.fartingaround.app.ui.editor

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.fartingaround.app.captureApp
import org.fartingaround.app.data.BlobStore
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.PendingMedia
import org.fartingaround.app.model.PhotoRef
import org.fartingaround.app.model.int
import org.fartingaround.app.model.long
import org.fartingaround.app.model.moveBlock
import org.fartingaround.app.model.obj
import org.fartingaround.app.model.objs
import org.fartingaround.app.model.str
import org.fartingaround.app.model.updateBlock
import org.fartingaround.app.model.with
import org.fartingaround.app.model.withWords
import org.fartingaround.app.sync.Transcribe
import org.fartingaround.app.ui.components.ErrorText
import org.fartingaround.app.ui.components.Muted
import org.fartingaround.app.ui.components.fmtDuration
import org.fartingaround.app.ui.theme.LocalCaptureColors
import org.fartingaround.app.ui.theme.imageFilter
import java.io.File

/** What a person would call each kind of block. */
internal fun blockName(type: String?): String = when (type) {
	"text" -> "Words"; "photo" -> "Photo"; "dump" -> "Pile"; "audio" -> "Voice"; "video" -> "Film"
	"heading" -> "Section"; "pull" -> "Quote"; "aside" -> "Aside"; "code" -> "Code"; "divider" -> "Line"
	"diptych" -> "Pair of photos"; "gallery" -> "Gallery"
	else -> "Something"
}

/**
 * One block on the page, looking the way it will read. Words are written in
 * place; a photo, a recording or a pile opens what there is to say about it.
 * The block being worked on shows its tools underneath, and nothing else does.
 */
@Composable
fun PageBlock(page: StoryPage, story: LocalStory, block: JsonObject, imgBase: String, first: Boolean, last: Boolean, real: Boolean) {
	val c = LocalCaptureColors.current
	val id = block.str("id") ?: return
	val type = block.str("type")
	val here = page.at == id
	val write = { v: String -> page.edit { it.withWords(id, v) }; Unit }
	val focus = remember(id) { FocusRequester() }
	LaunchedEffect(page.wantsCursor) { if (page.wantsCursor == id) { runCatching { focus.requestFocus() }; page.wantsCursor = null } }
	val onFocus = { page.at = id }

	Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
		when (type) {
			"text" -> PageWords(id, block.str("body") ?: "", MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.08f),
				if (real || !first) "Go on…" else "Write something, or add a photo below.", write, Modifier.padding(horizontal = 20.dp), focus = focus, onFocus = onFocus)
			"heading" -> PageWords(id, block.str("body") ?: "", MaterialTheme.typography.headlineSmall, "Name this section", write, Modifier.padding(horizontal = 20.dp), singleLine = true, focus = focus, onFocus = onFocus)
			"pull" -> Row(Modifier.height(IntrinsicSize.Min).padding(horizontal = 20.dp)) {
				Box(Modifier.width(3.dp).fillMaxHeight().background(c.wax))
				PageWords(id, block.str("body") ?: "", MaterialTheme.typography.titleMedium, "The line worth repeating", write, Modifier.padding(start = 14.dp), focus = focus, onFocus = onFocus)
			}
			"aside" -> Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
				if (here || !block.str("label").isNullOrBlank()) PageWords("$id-label", block.str("label") ?: "", MaterialTheme.typography.labelSmall, "A label, if it wants one",
					{ v -> page.edit { it.updateBlock(id) { b -> b.with("label", v.ifBlank { null }) } } }, singleLine = true, onFocus = onFocus)
				PageWords(id, block.str("body") ?: "", MaterialTheme.typography.bodyMedium, "By the way…", write, focus = focus, onFocus = onFocus)
			}
			"code" -> Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
				PageWords(id, block.str("body") ?: "", MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), "Shown exactly as typed", write, focus = focus, onFocus = onFocus)
				if (here || !block.str("caption").isNullOrBlank()) Caption(page, block, "A note under it", onFocus)
			}
			"photo" -> {
				val w = block.int("w"); val h = block.int("h")
				Picture(story, block, imgBase, 960, Modifier.fillMaxWidth().aspectRatio(if (w != null && h != null && w > 0 && h > 0) (w.toFloat() / h).coerceIn(0.66f, 3f) else 1.5f).clickable(onClickLabel = "Caption it", role = Role.Button) { page.at = id; page.over = StoryPage.Over.Photo(PhotoRef(id)) })
				PhotoNote(block, here) { page.at = id; page.over = StoryPage.Over.Photo(PhotoRef(id)) }
			}
			"dump" -> PileOnPage(page, story, block, imgBase)
			"audio" -> {
				val app = LocalContext.current.captureApp
				val local = localFile(story, block.str("r2Key"), app.blobStore) ?: story.localFiles[id]?.let { app.blobStore.file(it) }?.takeIf { it.isFile }
				Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
					.clickable(onClickLabel = "Words and caption", role = Role.Button) { page.at = id; page.over = StoryPage.Over.Voice(id) }.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
					when {
						local != null -> AudioPlayer(file = local)
						!story.isDraft && !story.isPrivate && story.slug != null -> AudioPlayer(uri = Uri.parse("$imgBase/api/stories/${story.slug}/audio/$id"))
						else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Mic, null, Modifier.size(18.dp)); Muted("A recording, ${fmtDuration(block.long("durationMs"))}. It plays on your site.") }
					}
					val said = block.str("transcript")
					Text(block.str("caption") ?: said ?: "Tap to add its words", style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = if (said == null && block.str("caption") == null) c.pencil else MaterialTheme.colorScheme.onSurface)
				}
			}
			"video" -> {
				val local = localFile(story, block.str("r2Key"), LocalContext.current.captureApp.blobStore)
				var playing by remember { mutableStateOf(false) }
				Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black).clickable(onClickLabel = if (local != null) "Play" else null, role = Role.Button) { page.at = id; playing = local != null }, contentAlignment = Alignment.Center) {
					if (local != null) AsyncImage(local, "Film", Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = imageFilter())
					if (local != null) Icon(Icons.Filled.PlayArrow, null, Modifier.size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(10.dp), tint = Color.White)
					else Text("Film, on your site" + (fmtDuration(block.long("durationMs")).takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = Color.White)
				}
				if (playing && local != null) VideoDialog(file = local, onDismiss = { playing = false })
				if (here || !block.str("caption").isNullOrBlank()) Box(Modifier.padding(horizontal = 20.dp)) { Caption(page, block, "Say something about it", onFocus) }
			}
			"divider" -> Column(Modifier.fillMaxWidth().clickable { page.at = id }.padding(horizontal = 20.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
				HorizontalDivider(Modifier.width(120.dp), color = c.pencilSoft)
				listOfNotNull(block.str("place"), block.str("date")).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotEmpty() }?.let { Muted(it, Modifier.padding(top = 6.dp)) }
			}
			else -> Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clickable { page.at = id }.border(1.dp, MaterialTheme.colorScheme.outlineVariant).padding(14.dp)) {
				Text(blockName(type), style = MaterialTheme.typography.titleMedium)
				Muted("This one is edited on your site. Here it can be moved or taken out.")
			}
		}
		if (here && real) Tools(page, block, first, last)
	}
}

@Composable
private fun Caption(page: StoryPage, block: JsonObject, placeholder: String, onFocus: () -> Unit) {
	val id = block.str("id")!!
	PageWords("$id-cap", block.str("caption") ?: "", MaterialTheme.typography.bodyMedium, placeholder, { v -> page.edit { it.updateBlock(id) { b -> b.with("caption", v.ifBlank { null }) } } }, onFocus = onFocus)
}

/** Move it or take it out: only under the block you are on. */
@Composable
private fun Tools(page: StoryPage, block: JsonObject, first: Boolean, last: Boolean) {
	val id = block.str("id")!!
	val name = blockName(block.str("type"))
	val tint = LocalCaptureColors.current.pencil
	Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
		if (block.str("type") == "dump") TextButton(onClick = { page.over = StoryPage.Over.Pile(id) }) { Text("Sort the pile") }
		Spacer(Modifier.weight(1f))
		IconButton(onClick = { page.edit { it.moveBlock(id, -1) } }, enabled = !first) { Icon(Icons.Filled.ArrowUpward, "Move up", Modifier.size(20.dp), tint = if (first) LocalCaptureColors.current.pencilSoft else tint) }
		IconButton(onClick = { page.edit { it.moveBlock(id, 1) } }, enabled = !last) { Icon(Icons.Filled.ArrowDownward, "Move down", Modifier.size(20.dp), tint = if (last) LocalCaptureColors.current.pencilSoft else tint) }
		IconButton(onClick = { page.takeOut(id, name) }) { Icon(Icons.Filled.Delete, "Take it out", Modifier.size(20.dp), tint = tint) }
	}
}

// ── Photos ───────────────────────────────────────────────────────────────────

/** A photo from this phone or the site, with its own small marks: still to go up, or didn't. */
@Composable
internal fun Picture(story: LocalStory, photo: JsonObject, imgBase: String, width: Int, modifier: Modifier, crop: Boolean = true) {
	val c = LocalCaptureColors.current
	val blobs = LocalContext.current.captureApp.blobStore
	val ref = photo.str("imageId")
	val failed = PendingMedia.isPlaceholder(ref) && story.pending.any { it.placeholder == ref && it.error != null }
	val name = photo.str("caption") ?: photo.str("alt") ?: "Photo, nothing said about it yet"
	Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant).semantics(mergeDescendants = true) { contentDescription = name }) {
		AsyncImage(imageModel(story, ref, imgBase, width, blobs), null, Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit, colorFilter = imageFilter())
		if (photo.obj("audio") != null) Icon(Icons.Filled.Mic, "with a voice over it", Modifier.align(Alignment.TopStart).padding(5.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(3.dp).size(13.dp), tint = Color.White)
		if (failed) Text("Didn’t go up", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.background, modifier = Modifier.align(Alignment.BottomStart).background(c.wax).padding(horizontal = 5.dp, vertical = 2.dp))
	}
}

@Composable
private fun PhotoNote(block: JsonObject, here: Boolean, onOpen: () -> Unit) {
	val said = block.str("caption")
	if (said == null && !here) return
	Text(said ?: "Say something about it", style = MaterialTheme.typography.bodyMedium, color = if (said == null) LocalCaptureColors.current.pencil else MaterialTheme.colorScheme.onSurfaceVariant,
		modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 4.dp))
}

/** Photos set in rows that fill the width, as on the site: each row takes photos until it is about [full] wide for its height. */
internal fun pileRows(shapes: List<Float>, full: Float = 2.7f): List<List<Int>> {
	val rows = mutableListOf<MutableList<Int>>()
	var sum = Float.MAX_VALUE
	shapes.forEachIndexed { i, s -> if (sum >= full) { rows += mutableListOf<Int>(); sum = 0f }; rows.last() += i; sum += s }
	return rows
}

internal fun JsonObject.shape(): Float {
	val w = int("w") ?: 3; val h = int("h") ?: 2
	return if (w > 0 && h > 0) (w.toFloat() / h).coerceIn(0.5f, 2.6f) else 1.5f
}

private const val PILE_SHOWS = 11

@Composable
private fun PileOnPage(page: StoryPage, story: LocalStory, block: JsonObject, imgBase: String) {
	val id = block.str("id")!!
	val photos = block.objs("photos")
	val shown = if (photos.size > PILE_SHOWS + 1) photos.take(PILE_SHOWS) else photos
	val shapes = shown.map { it.shape() }
	Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
		pileRows(shapes).forEach { row ->
			val sum = row.sumOf { shapes[it].toDouble() }.toFloat()
			val short = (2.7f - sum).coerceAtLeast(0f).takeIf { it > 0.35f } ?: 0f
			Row(Modifier.fillMaxWidth().aspectRatio(sum + short), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
				row.forEach { i ->
					Box(Modifier.weight(shapes[i]).fillMaxHeight()) {
						val more = photos.size - shown.size
						Picture(story, shown[i], imgBase, 480, Modifier.fillMaxSize().clickable(role = Role.Button) {
							page.at = id
							page.over = if (more > 0 && i == shown.lastIndex) StoryPage.Over.Pile(id) else StoryPage.Over.Photo(PhotoRef(id, i))
						})
						if (more > 0 && i == shown.lastIndex) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) { Text("+$more", style = MaterialTheme.typography.headlineSmall, color = Color.White) }
					}
				}
				if (short > 0f) Spacer(Modifier.weight(short))
			}
		}
		if (page.at == id || !block.str("caption").isNullOrBlank()) Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { Caption(page, block, "A line for the whole pile") { page.at = id } }
	}
}

// ── Voice ────────────────────────────────────────────────────────────────────

/** "Transcribe with ElevenLabs" using the phone's own key; pulls the clip back from the site when it's no longer on the device. */
@Composable
internal fun TranscribeRow(story: LocalStory, mediaId: String, local: File?, mimeType: String, existing: String?, onResult: (Transcribe.Result) -> Unit) {
	val context = LocalContext.current
	val app = context.captureApp
	val scope = rememberCoroutineScope()
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	OutlinedButton(enabled = !busy, onClick = {
		scope.launch {
			busy = true; error = null
			try {
				val settings = app.settings.load()
				val file = local ?: run {
					val slug = story.slug ?: throw IllegalStateException("The recording isn’t on this phone any more, and your site doesn’t have it yet.")
					if (settings.apiToken.isBlank()) throw IllegalStateException("Connect this phone to your site first, in Settings.")
					val tmp = File(context.cacheDir, "transcribe-$mediaId")
					app.api.session(settings.base, settings.apiToken).fetchAudio(slug, mediaId, tmp)
					tmp
				}
				val result = Transcribe.run(app.api.http, settings, file, mimeType)
				if (file !== local) file.delete()
				onResult(result)
			} catch (e: Exception) {
				error = e.message ?: "Couldn’t write it down"
			} finally {
				busy = false
			}
		}
	}) { Text(if (busy) "Writing it down…" else if (existing == null) "Write down the words (ElevenLabs)" else "Write them down again") }
	error?.let { ErrorText(it) }
}

// ── Files ───────────────────────────────────────────────────────────────────

/** Where to load an image from: the pending local file, or the site's resizer. */
internal fun imageModel(story: LocalStory, imageId: String?, imgBase: String, width: Int, blobs: BlobStore): Any? {
	if (imageId == null) return null
	localFile(story, imageId, blobs)?.let { return it }
	return "$imgBase/img/$imageId/w=$width,q=80,fit=scale-down"
}

/** The local file behind a `pending:` placeholder, if the bytes are still here. */
internal fun localFile(story: LocalStory, ref: String?, blobs: BlobStore): File? {
	if (!PendingMedia.isPlaceholder(ref)) return null
	val id = ref!!.removePrefix("pending:")
	val p = story.pending.firstOrNull { it.id == id } ?: return null
	return blobs.file(p.blobId).takeIf { it.isFile }
}
