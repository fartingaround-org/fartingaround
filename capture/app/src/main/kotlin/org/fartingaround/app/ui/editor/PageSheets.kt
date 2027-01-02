package org.fartingaround.app.ui.editor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.MyLocation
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.fartingaround.app.capture.Astro
import org.fartingaround.app.capture.Location
import org.fartingaround.app.capture.Weather
import org.fartingaround.app.captureApp
import org.fartingaround.app.data.CaptureSettings
import org.fartingaround.app.model.AstroSnapshot
import org.fartingaround.app.model.Coords
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.PendingMedia
import org.fartingaround.app.model.PhotoRef
import org.fartingaround.app.model.StoryDoc
import org.fartingaround.app.model.WeatherSnapshot
import org.fartingaround.app.model.blocks
import org.fartingaround.app.model.dbl
import org.fartingaround.app.model.long
import org.fartingaround.app.model.newBlockId
import org.fartingaround.app.model.obj
import org.fartingaround.app.model.objs
import org.fartingaround.app.model.photo
import org.fartingaround.app.model.photoLocation
import org.fartingaround.app.model.str
import org.fartingaround.app.model.strs
import org.fartingaround.app.model.typed
import org.fartingaround.app.model.updateBlock
import org.fartingaround.app.model.updatePhoto
import org.fartingaround.app.model.with
import org.fartingaround.app.model.withStrings
import org.fartingaround.app.model.withTyped
import org.fartingaround.app.ui.components.DeskSheet
import org.fartingaround.app.ui.components.ErrorText
import org.fartingaround.app.ui.components.Eyebrow
import org.fartingaround.app.ui.components.Muted
import org.fartingaround.app.ui.components.fmtDuration
import org.fartingaround.app.ui.theme.LocalCaptureColors
import org.fartingaround.app.ui.theme.imageFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

// ── One photo ────────────────────────────────────────────────────────────────

/** A photo and everything there is to say about it. In a pile, the arrows go to its neighbours. */
@Composable
fun PhotoSheet(page: StoryPage, story: LocalStory, ref: PhotoRef, settings: CaptureSettings) {
	val app = LocalContext.current.captureApp
	val c = LocalCaptureColors.current
	val p = story.doc.photo(ref)
	LaunchedEffect(p == null) { if (p == null) page.over = null }
	if (p == null) return
	val img = p.str("imageId")
	val count = if (ref.at == null) 1 else story.doc.blocks.first { it.str("id") == ref.block }.objs("photos").size
	// The same photo keeps its fields while it goes from "on this phone" to "on the site".
	val key = "${ref.block}-${ref.at}"
	var error by remember(key) { mutableStateOf<String?>(null) }
	fun write(k: String, v: String) { page.edit { it.updatePhoto(ref, img) { ph -> ph.with(k, v.ifBlank { null }) } } }

	DeskSheet(if (count > 1) "Photo ${ref.at!! + 1} of $count" else "This photo", { page.over = null }) {
		Box {
			Picture(story, p, settings.base, 960, Modifier.fillMaxWidth().aspectRatio(p.shape().coerceAtLeast(1f)).heightIn(max = 300.dp).clip(RoundedCornerShape(2.dp)), crop = false)
			if (count > 1) Row(Modifier.fillMaxWidth().align(Alignment.Center), horizontalArrangement = Arrangement.SpaceBetween) {
				Turn(Icons.AutoMirrored.Filled.ArrowBack, "The one before", ref.at!! > 0) { page.over = StoryPage.Over.Photo(ref.copy(at = ref.at - 1)) }
				Turn(Icons.AutoMirrored.Filled.ArrowForward, "The next one", ref.at < count - 1) { page.over = StoryPage.Over.Photo(ref.copy(at = ref.at + 1)) }
			}
		}
		DebouncedField("$key-cap", p.str("caption") ?: "", "Caption", { write("caption", it) }, Modifier.fillMaxWidth(), placeholder = "What was going on", singleLine = false)
		DebouncedField("$key-alt", p.str("alt") ?: "", "For someone who can’t see it", { write("alt", it) }, Modifier.fillMaxWidth(), placeholder = "A brown dog, ears flat in the wind", singleLine = false)

		// Only a photo in a pile can carry a voice: the site plays it in the pile's slideshow.
		val audio = p.obj("audio")
		if (ref.at != null && audio == null) {
			RecordButton("Say it instead", Modifier.fillMaxWidth(), onError = { error = it }, onRecorded = { r ->
				app.scope.launch { page.sayOver(ref, img, app.blobStore.adoptFile(r.file), r.mimeType, r.durationMs) }
			})
		} else if (audio != null) {
			val aid = audio.str("id") ?: ""
			val local = localFile(story, audio.str("key"), app.blobStore) ?: story.localFiles[aid]?.let { app.blobStore.file(it) }?.takeIf { it.isFile }
			Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
				Eyebrow("Your voice over it")
				when {
					local != null -> AudioPlayer(file = local)
					!story.isDraft && !story.isPrivate && story.slug != null -> AudioPlayer(uri = Uri.parse("${settings.base}/api/stories/${story.slug}/audio/$aid"))
					else -> Muted("${fmtDuration(audio.long("durationMs"))}. It plays on your site.")
				}
				if (settings.elevenLabsApiKey.isNotBlank()) TranscribeRow(story, aid, local, audio.str("mimeType") ?: "audio/mp4", audio.str("transcript")) { res ->
					page.edit { it.updatePhoto(ref, img) { ph -> ph.with("audio", (ph.obj("audio") ?: audio).with("transcript", res.text).with("words", res.wordsJson()).with("transcriptModel", res.model)) } }
				}
				audio.str("transcript")?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
				TextButton(onClick = { page.unsay(ref, img) }, contentPadding = PaddingValues(0.dp)) { Text("Take the voice off", color = c.wax) }
			}
		}
		error?.let { ErrorText(it) }

		Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
			if (story.doc.str("coverImageId") == img) Muted("This is the cover.") else TextButton(onClick = { page.cover(img); page.over = null }, contentPadding = PaddingValues(0.dp)) { Text("Make it the cover") }
			Spacer(Modifier.weight(1f))
			TextButton(onClick = { page.over = null; page.takeOutPhoto(ref) }, contentPadding = PaddingValues(0.dp)) { Text("Take it out", color = c.wax) }
		}
	}
}

@Composable
private fun Turn(icon: androidx.compose.ui.graphics.vector.ImageVector, what: String, can: Boolean, onClick: () -> Unit) {
	if (can) IconButton(onClick) { Icon(icon, what, Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.5f)).padding(7.dp).size(20.dp), tint = Color.White) }
	else Spacer(Modifier.size(48.dp))
}

// ── A recording ──────────────────────────────────────────────────────────────

@Composable
fun VoiceSheet(page: StoryPage, story: LocalStory, id: String, settings: CaptureSettings) {
	val app = LocalContext.current.captureApp
	val block = story.doc.blocks.firstOrNull { it.str("id") == id }
	LaunchedEffect(block == null) { if (block == null) page.over = null }
	if (block == null) return
	val local = localFile(story, block.str("r2Key"), app.blobStore) ?: story.localFiles[id]?.let { app.blobStore.file(it) }?.takeIf { it.isFile }
	DeskSheet("This recording", { page.over = null }) {
		if (local != null) AudioPlayer(file = local)
		DebouncedField("$id-cap", block.str("caption") ?: "", "Caption", { v -> page.edit { it.updateBlock(id) { b -> b.with("caption", v.ifBlank { null }) } } }, Modifier.fillMaxWidth(), singleLine = false)
		if (settings.elevenLabsApiKey.isNotBlank()) TranscribeRow(story, id, local, block.str("mimeType") ?: "audio/mp4", block.str("transcript")) { res ->
			page.edit { it.updateBlock(id) { b -> b.with("transcript", res.text).with("words", res.wordsJson()).with("transcriptModel", res.model) } }
		}
		DebouncedField("$id-said", block.str("transcript") ?: "", "What is said in it", { v ->
			// The timings belong to the words as they were heard: fixed by hand, they no longer fit.
			page.edit { it.updateBlock(id) { b -> JsonObject(b - "words").with("transcript", v.ifBlank { null }) } }
		}, Modifier.fillMaxWidth(), singleLine = false, minLines = 4)
		if (block["words"] != null) Muted("Each word lights up as it’s spoken. If you fix them by hand, that stops until they’re written down again.")
	}
}

// ── What else can go in ──────────────────────────────────────────────────────

@Composable
fun WordsSheet(page: StoryPage) {
	val kinds = listOf(
		Triple("A paragraph", "Just keep going", { StoryDoc.textBlock("") }),
		Triple("A section", "A heading to start a new part", { StoryDoc.headingBlock() }),
		Triple("A quote", "One line, set large", { StoryDoc.pullBlock("") }),
		Triple("An aside", "Something by the way, in a box", { StoryDoc.asideBlock() }),
		Triple("Code", "Shown exactly as typed", { StoryDoc.codeBlock() }),
		Triple("A line across", "A breath between two parts", { StoryDoc.dividerBlock() })
	)
	DeskSheet("What goes here?", { page.over = null }) {
		Column {
			kinds.forEachIndexed { i, (name, what, make) ->
				if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
				Column(Modifier.fillMaxWidth().clickable { page.over = null; page.addWords(make()) }.padding(vertical = 11.dp)) {
					Text(name, style = MaterialTheme.typography.titleMedium)
					Text(what, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
				}
			}
		}
	}
}

// ── Details: when, where, tags, cover ────────────────────────────────────────

@Composable
fun DetailsSheet(page: StoryPage, story: LocalStory, settings: CaptureSettings) {
	val context = LocalContext.current
	val app = context.captureApp
	val doc = story.doc
	val id = story.localId
	var locating by remember { mutableStateOf(false) }
	var locationError by remember { mutableStateOf<String?>(null) }

	/** Where to get the place from: the phone's GPS, or (given [known]) a photo in the story. */
	fun place(known: Coords? = null) {
		app.scope.launch {
			locating = true
			locationError = null
			try {
				val coords = known ?: Location.current(context)
				val at = dateInstant(doc.str("date"))
				// Astronomy is pure math: kept with the coords right away.
				page.edit { it.withTyped("coords", coords).withTyped("astro", Astro.compute(coords, at)) }
				// The weather is the weather now: right for where you are standing, not for a photo from another day.
				val weather = async { if (known == null) Weather.fetch(app.api.http, coords) else null }
				val name = async { if ((doc.str("location") ?: "").isBlank()) Location.reverseGeocode(app.api.http, coords) else null }
				weather.await()?.let { w -> page.edit { it.withTyped("weather", w) } }
				name.await()?.let { n -> page.edit { d -> if ((d.str("location") ?: "").isBlank()) d.with("location", n) else d } }
			} catch (e: Exception) {
				locationError = e.message ?: "Couldn’t work out where you are"
			} finally {
				locating = false
			}
		}
	}
	val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
		if (granted) place() else locationError = "Your phone isn’t letting the app see where you are."
	}

	DeskSheet("Details", { page.over = null }) {
		DayField("When", doc.str("date") ?: "") { day -> page.edit { it.with("date", day) } }

		Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
			DebouncedField("$id-place", doc.str("location") ?: "", "Where", { v -> page.edit { it.with("location", v) } }, Modifier.fillMaxWidth(), placeholder = "Town, country, or vibe")
			val photoPlace = remember(doc) { if (doc["coords"] == null) doc.photoLocation() else null }
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				OutlinedButton(enabled = !locating, shape = RoundedCornerShape(6.dp), onClick = {
					val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
					if (granted) place() else locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
				}) {
					Icon(Icons.Filled.MyLocation, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
					Text(if (locating) "Looking…" else "Where I am")
				}
				if (photoPlace != null) OutlinedButton(enabled = !locating, shape = RoundedCornerShape(6.dp), onClick = { place(photoPlace) }) { Text("Where the photo was") }
			}
			locationError?.let { ErrorText(it) }
			doc.typed<Coords>("coords")?.let { co ->
				Row(verticalAlignment = Alignment.CenterVertically) {
					val acc = co.accuracy?.let { " ± ${it.roundToInt()} m" } ?: ""
					TextButton(contentPadding = PaddingValues(0.dp), onClick = {
						context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/?mlat=${co.lat}&mlon=${co.lon}#map=15/${co.lat}/${co.lon}")))
					}) { Muted("%.4f, %.4f%s".format(co.lat, co.lon, acc)) }
					Spacer(Modifier.weight(1f))
					TextButton(contentPadding = PaddingValues(0.dp), onClick = { page.edit { JsonObject(it - "coords" - "weather" - "astro") } }) { Text("Forget the spot") }
				}
			}
			val weather = doc.typed<WeatherSnapshot>("weather")
			val astro = doc.typed<AstroSnapshot>("astro")
			if (weather != null || astro != null) Muted(listOfNotNull(
				weather?.let { "${it.tempF}°F · ${it.conditions}" },
				astro?.let { "${it.moonPhaseLabel} (${(it.moonIllumination * 100).roundToInt()}%)" }
			).joinToString(" · "))
		}

		DebouncedField("$id-summary", doc.str("summary") ?: "", "One line for the front page", { v -> page.edit { it.with("summary", v) } }, Modifier.fillMaxWidth(), placeholder = "Why anyone should click", singleLine = false)
		Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
			Eyebrow("Tags")
			TagInput(tags = doc.strs("tags"), onChange = { tags -> page.edit { it.withStrings("tags", tags) } })
		}
		Cover(page, story, settings)
	}
}

/** The picture at the top of the story and on its card in lists. */
@Composable
private fun Cover(page: StoryPage, story: LocalStory, settings: CaptureSettings) {
	val context = LocalContext.current
	val app = context.captureApp
	val c = LocalCaptureColors.current
	val doc = story.doc
	var error by remember { mutableStateOf<String?>(null) }
	val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
		if (uri != null) app.scope.launch {
			error = null
			runCatching {
				val blobId = app.blobStore.importUri(uri)
				val id = newBlockId("photo")
				page.cover(PendingMedia.placeholderFor(id), PendingMedia(id, "photo", blobId, context.contentResolver.getType(uri) ?: "image/jpeg"))
			}.onFailure { error = it.message ?: "Couldn’t add that photo" }
		}
	}
	Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
		Eyebrow("Cover")
		val coverId = doc.str("coverImageId")?.takeIf { it.isNotBlank() }
		// Focal point: the part of the photo the crop keeps in view (0..1 each way, centre by default).
		val fx = (doc.obj("coverFocus")?.dbl("x") ?: 0.5).coerceIn(0.0, 1.0).toFloat()
		val fy = (doc.obj("coverFocus")?.dbl("y") ?: 0.5).coerceIn(0.0, 1.0).toFloat()
		var adjusting by remember(coverId) { mutableStateOf(false) }
		// The photo's own shape, learned when it loads, so a tap maps straight onto the picture.
		var aspect by remember(coverId) { mutableStateOf(3f / 2f) }
		if (coverId != null && adjusting) {
			AsyncImage(
				model = imageModel(story, coverId, settings.base, 720, app.blobStore),
				contentDescription = "The cover, whole. Tap the part that matters.",
				contentScale = ContentScale.FillBounds, colorFilter = imageFilter(),
				onSuccess = { st ->
					val sz = st.painter.intrinsicSize
					if (sz.width > 0f && sz.height > 0f) aspect = sz.width / sz.height
				},
				modifier = Modifier.fillMaxWidth().aspectRatio(aspect).clip(RoundedCornerShape(2.dp))
					.pointerInput(coverId) {
						detectTapGestures { at ->
							val x = (at.x / size.width).coerceIn(0f, 1f)
							val y = (at.y / size.height).coerceIn(0f, 1f)
							// Three decimals is plenty and keeps the document tidy.
							page.edit { it.with("coverFocus", JsonObject(mapOf("x" to JsonPrimitive((x * 1000).roundToInt() / 1000.0), "y" to JsonPrimitive((y * 1000).roundToInt() / 1000.0)))) }
						}
					}
					.drawWithContent {
						drawContent()
						val at = Offset(size.width * fx, size.height * fy)
						drawCircle(Color.Black, radius = 15.dp.toPx(), center = at, style = Stroke(4.dp.toPx()))
						drawCircle(Color.White, radius = 15.dp.toPx(), center = at, style = Stroke(2.dp.toPx()))
						drawCircle(Color.White, radius = 2.dp.toPx(), center = at)
					}
			)
			Muted("Tap the part that should stay in view when it’s cropped.")
		} else if (coverId != null) {
			AsyncImage(
				model = imageModel(story, coverId, settings.base, 720, app.blobStore),
				contentDescription = "The cover", contentScale = ContentScale.Crop, colorFilter = imageFilter(),
				alignment = BiasAlignment(fx * 2f - 1f, fy * 2f - 1f),
				modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(2.dp))
			)
		}
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
			OutlinedButton(shape = RoundedCornerShape(6.dp), onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (coverId == null) "Pick a cover" else "Change") }
			if (coverId != null) TextButton(onClick = { adjusting = !adjusting }) { Text(if (adjusting) "Done" else "What to keep in view") }
			if (coverId != null) TextButton(onClick = { page.cover(null) }) { Text("No cover", color = c.wax) }
		}
		val title = (doc.str("title") ?: "").trim()
		when {
			coverId != null && (title.isEmpty() || title.equals("Untitled", ignoreCase = true)) -> Muted("With no title this goes out as a note, and notes don’t show a cover.")
			coverId == null -> Muted("Or tap a photo in the story and make it the cover.")
		}
		error?.let { ErrorText(it) }
	}
}

/** Story `date` (yyyy-mm-dd) as an instant at local noon, for the picker and for astronomy. */
internal fun dateInstant(date: String?): Instant {
	val d = runCatching { LocalDate.parse(date ?: "") }.getOrNull() ?: LocalDate.now(ZoneId.systemDefault())
	return if (d == LocalDate.now(ZoneId.systemDefault())) Instant.now() else d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
}
