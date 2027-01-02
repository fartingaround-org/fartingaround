package org.fartingaround.app.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.fartingaround.app.captureApp
import org.fartingaround.app.data.CaptureSettings
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.Stamp
import org.fartingaround.app.model.StoryDoc
import org.fartingaround.app.model.SyncState
import org.fartingaround.app.model.blocks
import org.fartingaround.app.model.goesAlone
import org.fartingaround.app.model.isUntouched
import org.fartingaround.app.model.stamp
import org.fartingaround.app.model.str
import org.fartingaround.app.model.strs
import org.fartingaround.app.model.whereabouts
import org.fartingaround.app.model.with
import org.fartingaround.app.sync.SyncWorker
import org.fartingaround.app.ui.components.ErrorText
import org.fartingaround.app.ui.components.Muted
import org.fartingaround.app.ui.components.fmtDay
import org.fartingaround.app.ui.components.rememberOnline
import org.fartingaround.app.ui.components.rememberPoster
import org.fartingaround.app.ui.theme.BarsOnDesk
import org.fartingaround.app.ui.theme.LocalCaptureColors

/**
 * Write one story, a draft or a posted one. The page looks like the story: the
 * words and photos are where they will be read, and everything about it (when,
 * where, tags, cover) is behind one line. What you add lands where you are.
 *
 * There is nothing to save. Every change is kept on the phone as it is made,
 * and when a story is put down it is sent to the site quietly, so it can be
 * picked up on a laptop. One button, Post, decides who gets it and sends it,
 * now or when there is signal. A posted story never changes for its readers
 * until Update is pressed: until then the site keeps the changes beside it.
 */
@Composable
fun StoryEditorScreen(localId: String, onClose: () -> Unit, onPreview: () -> Unit = {}) {
	val context = LocalContext.current
	val app = context.captureApp
	val settings by app.settings.flow.collectAsStateWithLifecycle(initialValue = CaptureSettings())
	val story by remember(localId) { app.storyStore.stories.map { it[localId] } }.collectAsStateWithLifecycle(initialValue = null)
	var loaded by remember(localId) { mutableStateOf(false) }
	LaunchedEffect(localId) {
		app.storyStore.ensureLoaded()
		if (app.storyStore.get(localId) == null) onClose()
		loaded = true
	}
	val page = remember(localId) { StoryPage(app, localId) }

	/** Put down for now: a story nobody wrote in is put back, anything else goes to the site too. */
	fun putDown(leaving: Boolean) = app.scope.launch {
		val s = app.storyStore.get(localId) ?: return@launch
		if (leaving && s.slug == null && s.pending.isEmpty() && s.doc.isUntouched) app.storyStore.delete(localId)
		else if (!s.doc.isUntouched && app.settings.load().apiToken.isNotBlank()) SyncWorker.save(context.applicationContext, s)
	}
	LifecycleEventEffect(Lifecycle.Event.ON_STOP) { putDown(leaving = false) }

	val s = story
	if (!loaded || s == null) {
		Muted("Getting it out…", Modifier.padding(20.dp))
		return
	}
	BarsOnDesk()
	WritingPage(page, s, settings, rememberOnline(), onClose, onPreview)
	// After the page, so that its fields have handed over their last words by the time this runs.
	DisposableEffect(localId) { onDispose { page.letGo(); putDown(leaving = true) } }
}

@Composable
private fun WritingPage(page: StoryPage, s: LocalStory, settings: CaptureSettings, online: Boolean, onClose: () -> Unit, onPreview: () -> Unit) {
	val context = LocalContext.current
	val app = context.captureApp
	val c = LocalCaptureColors.current
	val doc = s.doc
	val post = rememberPoster()
	var confirmRemove by remember { mutableStateOf(false) }

	fun send(to: String, along: Boolean = false) {
		val again = !s.isDraft
		page.over = null
		if (to == s.stamp && !s.changed && !s.isDraft && s.postTo == null || to == Stamp.NONE && s.isDraft && s.postTo == null) return // nothing to do
		app.scope.launch {
			val alone = !along && s.goesAlone(to)
			app.storyStore.stampFor(s.localId, to.takeUnless { it == Stamp.NONE && s.isDraft }, alone)
			if (to == Stamp.NONE && s.isDraft) SyncWorker.unpost(context.applicationContext, s.localId)
			else { post(listOf(s.localId)); if (to != Stamp.NONE && !alone) page.over = StoryPage.Over.Posted(to, again) }
		}
	}

	when (val over = page.over) {
		is StoryPage.Over.Posted -> return PostedPage(
			s, over, online, settings.base,
			onDesk = onClose, onWrite = { page.over = null },
			// Not out yet: nothing was sent, so there is nothing to take back from anyone.
			onTakeBack = { send(Stamp.NONE) },
			onTryAgain = { post(listOf(s.localId)) }
		)
		is StoryPage.Over.Pile -> return PilePage(page, s, over.block, settings.base)
		StoryPage.Over.Arrange -> return ArrangePage(page, s, settings.base)
		else -> {}
	}

	// A paragraph that is not in the story until something is written in it, so there is always somewhere to go on.
	val blocks = doc.blocks
	var next by remember { mutableStateOf(StoryDoc.textBlock("")) }
	if (blocks.any { it.str("id") == next.str("id") }) LaunchedEffect(Unit) { next = StoryDoc.textBlock("") }
	val open = blocks.lastOrNull()?.str("type") != "text"
	val shown = if (open && blocks.none { it.str("id") == next.str("id") }) blocks + next else blocks

	BackHandler(onBack = onClose)
	Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
		// ── On the desk: back, where it is, Post ──
		CompositionLocalProvider(LocalContentColor provides c.onDesk) {
			Row(Modifier.fillMaxWidth().background(c.desk).padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
				IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to the desk") }
				val line = s.whereabouts(online)
				Text(line.text, style = MaterialTheme.typography.bodySmall, color = if (line.bad) c.stamp else c.onDeskSoft, maxLines = 2, overflow = TextOverflow.Ellipsis,
					modifier = Modifier.weight(1f).padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
				Menu(page, s, onPreview, onRemove = { confirmRemove = true })
				val going = s.postTo?.takeUnless { it == Stamp.NONE || s.stampOnly }
				Button(
					onClick = { page.over = if (going != null) StoryPage.Over.Posted(going, !s.isDraft) else StoryPage.Over.Post },
					enabled = s.conflict == null && !(s.slug == null && s.doc.isUntouched), shape = RoundedCornerShape(6.dp), contentPadding = PaddingValues(horizontal = 18.dp),
					colors = ButtonDefaults.buttonColors(disabledContainerColor = c.onDesk.copy(alpha = 0.12f), disabledContentColor = c.onDeskSoft)
				) { Text(if (going != null) "Waiting" else if (s.isDraft) "Post" else if (s.changed) "Update" else "Posted") }
			}
		}

		Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
			if (s.docSync == SyncState.ERROR && s.conflict == null) Column(Modifier.padding(horizontal = 20.dp)) {
				ErrorText(s.syncError ?: "It didn’t reach your site.")
				TextButton(onClick = { if (s.postTo == null) SyncWorker.save(context.applicationContext, s) else post(listOf(s.localId)) }, contentPadding = PaddingValues(0.dp)) { Text("Try again") }
			}
			s.conflict?.let { TwoVersions(s, it.str("updatedAt"), page, post) }

			PageWords("${s.localId}-title", doc.str("title") ?: "", MaterialTheme.typography.headlineLarge, "A title, if it wants one", { v -> page.edit { it.with("title", v.trim()) } }, Modifier.padding(horizontal = 20.dp), onFocus = { page.at = null })
			Facts(s) { page.over = StoryPage.Over.Details }

			shown.forEachIndexed { i, b ->
				val id = b.str("id") ?: return@forEachIndexed
				key(id) { PageBlock(page, s, b, settings.base, first = i == 0, last = i == blocks.lastIndex, real = b !== next) }
			}
			// Room to tap under the last thing and keep writing.
			Spacer(Modifier.fillMaxWidth().height(120.dp).clickable(interactionSource = null, indication = null) { page.wantsCursor = shown.lastOrNull()?.str("id") })
		}

		page.slip?.let { slip ->
			LaunchedEffect(slip) { delay(8_000); page.letGo(slip) }
			Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.onBackground).padding(start = 20.dp, end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
				Text(slip.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.background, modifier = Modifier.weight(1f))
				TextButton(onClick = page::undo) { Text("Undo", color = if (c.isDark) MaterialTheme.colorScheme.background else c.stamp) }
			}
		}
		CompositionLocalProvider(LocalContentColor provides c.onDesk) {
			Box(Modifier.fillMaxWidth().background(c.desk).padding(horizontal = 6.dp, vertical = 4.dp)) {
				CaptureBar(onCapture = page::add, onWords = { page.over = StoryPage.Over.Words })
			}
		}
	}

	when (val over = page.over) {
		StoryPage.Over.Post -> PostSheet(s, online, { page.over = null }, ::send, { page.over = StoryPage.Over.Photo(it) }, { page.over = StoryPage.Over.Details })
		StoryPage.Over.Details -> DetailsSheet(page, s, settings)
		StoryPage.Over.Words -> WordsSheet(page)
		is StoryPage.Over.Photo -> PhotoSheet(page, s, over.ref, settings)
		is StoryPage.Over.Voice -> VoiceSheet(page, s, over.block, settings)
		else -> {}
	}

	if (confirmRemove) AlertDialog(
		onDismissRequest = { confirmRemove = false },
		title = { Text("Take it off this phone?") },
		// The one thing here that can't be undone: with no copy on the site, it is gone.
		text = { Text(if (s.slug == null) "Your site doesn’t have this story, so it would be gone for good." else if (s.isDirty) "The copy on your site stays, without the changes made here since." else "The copy on your site stays.") },
		confirmButton = { TextButton(onClick = { confirmRemove = false; app.scope.launch { SyncWorker.unpost(context.applicationContext, s.localId); app.storyStore.delete(s.localId); onClose() } }) { Text("Take it off", color = c.wax) } },
		dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Keep it") } }
	)
}

/** When, where and the rest, on one line. Tapping it opens them all. */
@Composable
private fun Facts(s: LocalStory, onOpen: () -> Unit) {
	val doc = s.doc
	val tags = doc.strs("tags")
	val line = listOfNotNull(
		fmtDay(doc.str("date") ?: "").takeIf { it.isNotBlank() },
		doc.str("location")?.takeIf { it.isNotBlank() } ?: "Where?",
		when (tags.size) { 0 -> null; 1 -> "#${tags[0]}"; else -> "#${tags[0]} and ${tags.size - 1} more" }
	).joinToString(" · ")
	Text(line, style = MaterialTheme.typography.bodySmall, color = LocalCaptureColors.current.pencil, modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Details", onClick = onOpen).heightIn(min = 40.dp).padding(horizontal = 20.dp, vertical = 10.dp))
}

@Composable
private fun Menu(page: StoryPage, s: LocalStory, onPreview: () -> Unit, onRemove: () -> Unit) {
	var open by remember { mutableStateOf(false) }
	Box {
		IconButton({ open = true }) { Icon(Icons.Filled.MoreVert, "More") }
		DropdownMenu(open, { open = false }) {
			@Composable fun Entry(text: String, act: () -> Unit) = DropdownMenuItem({ Text(text, style = MaterialTheme.typography.bodyLarge) }, { open = false; act() })
			Entry("Read it back", onPreview)
			Entry("Details") { page.over = StoryPage.Over.Details }
			if (s.doc.blocks.size > 1) Entry("Arrange") { page.over = StoryPage.Over.Arrange }
			s.posted?.takeIf { s.changed && s.postTo == null }?.let { Entry("Put back what readers have") { page.putBack(it) } }
			Entry("Take it off this phone", onRemove)
		}
	}
}

/** A 409 from the site: the same story was saved there since this copy was made. */
@Composable
private fun TwoVersions(s: LocalStory, theirs: String?, page: StoryPage, post: (List<String>) -> Unit) {
	val context = LocalContext.current
	val app = context.captureApp
	val c = LocalCaptureColors.current
	var busy by remember { mutableStateOf(false) }
	fun choose(mine: Boolean) = app.scope.launch {
		busy = true
		runCatching { app.syncEngine.resolveConflict(s.localId, keepMine = mine) }.onSuccess { now ->
			if (mine) { if (now.postTo == null) SyncWorker.save(context.applicationContext, now) else post(listOf(s.localId)) }
		}
		busy = false
	}
	Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant).border(1.dp, c.wax, RoundedCornerShape(6.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Text("This story changed in two places", style = MaterialTheme.typography.titleMedium)
		Text("It was saved on your site ${theirs?.let { org.fartingaround.app.ui.components.fmtShort(it) } ?: "since"}, after this phone last had it. Which one do you want to keep?", style = MaterialTheme.typography.bodyMedium)
		if (s.pending.isNotEmpty()) Muted("Taking the site’s leaves out ${if (s.pending.size == 1) "one file" else "${s.pending.size} files"} that only this phone has.")
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			Button({ choose(true) }, enabled = !busy, shape = RoundedCornerShape(6.dp)) { Text("This phone’s") }
			OutlinedButton({ choose(false) }, enabled = !busy, shape = RoundedCornerShape(6.dp)) { Text("The site’s") }
		}
	}
}
