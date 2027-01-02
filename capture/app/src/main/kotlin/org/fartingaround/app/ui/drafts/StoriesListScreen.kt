package org.fartingaround.app.ui.drafts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import org.fartingaround.app.captureApp
import org.fartingaround.app.data.CaptureSettings
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.Stamp
import org.fartingaround.app.model.SyncState
import org.fartingaround.app.model.firstPhoto
import org.fartingaround.app.model.isUntouched
import org.fartingaround.app.model.label
import org.fartingaround.app.model.mediaCounts
import org.fartingaround.app.model.stamp
import org.fartingaround.app.model.str
import org.fartingaround.app.model.whereabouts
import org.fartingaround.app.sync.SyncWorker
import org.fartingaround.app.ui.components.StampMark
import org.fartingaround.app.ui.components.fmtDay
import org.fartingaround.app.ui.components.rememberOnline
import org.fartingaround.app.ui.components.rememberPoster
import org.fartingaround.app.ui.editor.imageModel
import org.fartingaround.app.ui.theme.LocalCaptureColors
import org.fartingaround.app.ui.theme.imageFilter

/** The desk: what you are still working on first, then what is out. */
@Composable
fun StoriesListScreen(onOpen: (String) -> Unit) {
	val context = LocalContext.current
	val app = context.captureApp
	val scope = rememberCoroutineScope()
	val c = LocalCaptureColors.current
	val online = rememberOnline()
	val settings by app.settings.flow.collectAsStateWithLifecycle(initialValue = CaptureSettings())
	val stories by remember { app.storyStore.sorted() }.collectAsStateWithLifecycle(initialValue = emptyList())
	val post = rememberPoster()
	var pulling by remember { mutableStateOf(false) }
	var pullError by remember { mutableStateOf<String?>(null) }

	fun pull(includePublished: Boolean, quiet: Boolean = false) {
		scope.launch {
			pulling = true; if (!quiet) pullError = null
			try { app.syncEngine.pullDrafts(includePublished) } catch (e: Exception) { if (!quiet) pullError = e.message ?: "Couldn’t reach your site" }
			pulling = false
		}
	}

	// Drafts started on the site should just be here: refresh quietly every time
	// the desk opens, when a token is configured. The same goes the other way,
	// for anything that was put down with no signal.
	LaunchedEffect(Unit) {
		app.storyStore.ensureLoaded()
		if (app.settings.load().apiToken.isNotBlank()) {
			app.storyStore.stories.value.values.filter { !it.doc.isUntouched && it.docSync != SyncState.ERROR }.forEach { SyncWorker.save(context.applicationContext, it) }
			pull(includePublished = false, quiet = true)
		}
	}

	// One waiting to go out is still a draft, and comes first: it is the one being thought about.
	val drafts = stories.filter { it.isDraft }.sortedByDescending { it.postTo != null }
	val out = stories.filterNot { it.isDraft }
	fun retry(s: LocalStory) { if (s.postTo == null) SyncWorker.save(context.applicationContext, s) else post(listOf(s.localId)) }

	LazyColumn(
		Modifier.fillMaxSize().background(c.desk),
		verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 40.dp)
	) {
		item {
			Row(
				Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.background)
					.clickable(role = Role.Button) { scope.launch { onOpen(app.storyStore.save(LocalStory.empty()).localId) } }.padding(horizontal = 18.dp, vertical = 20.dp),
				verticalAlignment = Alignment.CenterVertically
			) {
				Column(Modifier.weight(1f)) {
					Text("Start something", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
					Text("A photo, a few words, your voice", style = MaterialTheme.typography.bodyMedium, color = c.pencil)
				}
				Icon(Icons.Filled.Add, null, Modifier.size(28.dp), tint = c.wax)
			}
		}
		pullError?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.stamp) } }
		if (drafts.isNotEmpty()) {
			item { Heading("Still on your desk") }
			items(drafts, key = { it.localId }) { s -> StoryCard(s, settings.base, online, { onOpen(s.localId) }) { retry(s) } }
		}
		if (out.isNotEmpty()) {
			item { Heading("Out in the world") }
			items(out, key = { it.localId }) { s -> StoryCard(s, settings.base, online, { onOpen(s.localId) }) { retry(s) } }
		}
		if (stories.isEmpty()) item {
			Text("A clean desk. Share photos here from any app, or start above.", style = MaterialTheme.typography.bodyLarge, color = c.onDeskSoft, modifier = Modifier.padding(top = 18.dp))
		}
		item {
			// Drafts come down by themselves; this also brings the posted ones, to change them here.
			TextButton(enabled = !pulling, onClick = { pull(includePublished = true) }, colors = ButtonDefaults.textButtonColors(contentColor = c.onDesk, disabledContentColor = c.onDeskSoft)) {
				Text(if (pulling) "Looking on your site…" else "Bring down what’s posted")
			}
		}
	}
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = LocalCaptureColors.current.onDesk, modifier = Modifier.padding(top = 14.dp).semantics { heading() })

/** One story on the desk: a picture of it, what it is called, where it is, and the stamp that says who sees it. */
@Composable
private fun StoryCard(s: LocalStory, imgBase: String, online: Boolean, onOpen: () -> Unit, onRetry: () -> Unit) {
	val c = LocalCaptureColors.current
	val blobs = LocalContext.current.captureApp.blobStore
	val counts = s.doc.mediaCounts()
	val line = s.whereabouts(online)
	// Out and settled says nothing but its stamp. Anything else is worth a line.
	val settled = !s.isDraft && !s.isDirty && !s.changed
	val pic = s.doc.str("coverImageId")?.takeIf { it.isNotBlank() } ?: s.doc.firstPhoto()

	Row(
		Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.background).clickable(onClick = onOpen).padding(12.dp),
		horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
	) {
		if (pic != null) AsyncImage(imageModel(s, pic, imgBase, 240, blobs), null, Modifier.size(64.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop, colorFilter = imageFilter())
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
			// No title: called by a caption or its first line, set quieter than a title.
			Text(s.doc.label, style = if (s.title.isNotBlank()) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
			// Media counts sit in the text as small line icons, so they take the
			// text's colour (and astro's red) instead of being colour emoji.
			val meta = buildAnnotatedString {
				append(fmtDay(s.doc.str("date") ?: ""))
				s.doc.str("location")?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
				if (counts.photos > 1) { append(" · "); appendInlineContent("photo", "photos"); append(" ${counts.photos}") }
				if (counts.audio > 0) { append(" · "); appendInlineContent("audio", "recordings"); append(" ${counts.audio}") }
				if (counts.video > 0) { append(" · "); appendInlineContent("video", "videos"); append(" ${counts.video}") }
			}
			Text(meta, inlineContent = metaIcons(c.pencil), style = MaterialTheme.typography.bodySmall, color = c.pencil)
			if (!settled) Text(line.text, style = MaterialTheme.typography.bodySmall, color = if (line.bad) c.wax else MaterialTheme.colorScheme.onSurfaceVariant)
			if (s.docSync == SyncState.ERROR && s.conflict == null) TextButton(onClick = onRetry, contentPadding = PaddingValues(0.dp)) { Text("Try again") }
		}
		StampMark(s.postTo ?: s.stamp, 40.dp, said = when (s.postTo ?: s.stamp) { Stamp.EVERYONE -> "For everyone"; Stamp.MEMBERS -> "For members"; else -> "No stamp yet: only you" })
	}
}

/** The inline icons the meta line refers to by id. */
private fun metaIcons(tint: Color): Map<String, InlineTextContent> {
	fun icon(image: ImageVector) = InlineTextContent(Placeholder(14.sp, 14.sp, PlaceholderVerticalAlign.TextCenter)) {
		Icon(image, contentDescription = null, tint = tint, modifier = Modifier.fillMaxSize())
	}
	return mapOf("photo" to icon(Icons.Filled.PhotoCamera), "audio" to icon(Icons.Filled.Mic), "video" to icon(Icons.Filled.Videocam))
}
