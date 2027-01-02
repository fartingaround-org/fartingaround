package org.fartingaround.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.fartingaround.app.data.CaptureSettings
import org.fartingaround.app.data.MediaInfo
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.PendingMedia
import org.fartingaround.app.model.StoryDoc
import org.fartingaround.app.model.newBlockId
import org.fartingaround.app.model.withShared
import org.fartingaround.app.model.with
import org.fartingaround.app.ui.drafts.SharePage
import org.fartingaround.app.ui.theme.CaptureTheme

/**
 * Share-sheet target. Receives ACTION_SEND / ACTION_SEND_MULTIPLE and asks
 * where it goes: a new story, or one already on the desk. With nothing on the
 * desk there is nothing to ask. Then it copies each shared item into the blob
 * store, puts it in the story (three or more photos make a pile) and opens
 * that story in MainActivity.
 */
class ShareActivity : ComponentActivity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		val uris: List<Uri> = when (intent.action) {
			Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
			Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: emptyList()
			else -> emptyList()
		}
		val text = intent.getStringExtra(Intent.EXTRA_TEXT)
		val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
		if (uris.isEmpty() && text.isNullOrBlank()) { finish(); return }

		val app = captureApp
		var drafts by mutableStateOf<List<LocalStory>>(emptyList())
		var bringing by mutableStateOf<Int?>(null)

		fun put(into: String?) {
			if (bringing != null) return
			bringing = 0
			lifecycleScope.launch {
				val got = bringIn(uris) { bringing = it }
				// Only now is there a story: backing out half way leaves no empty one behind.
				val id = into ?: app.storyStore.save(LocalStory.empty()).localId
				app.storyStore.update(id) { s ->
					s.copy(doc = s.doc.withShared(got.photos, got.blocks, text, subject), pending = s.pending + got.pending, docSync = org.fartingaround.app.model.SyncState.LOCAL, syncError = null)
				}
				startActivity(Intent(this@ShareActivity, MainActivity::class.java).apply {
					putExtra(MainActivity.EXTRA_DRAFT_ID, id)
					addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
				})
				finish()
			}
		}

		setContent {
			val settings by app.settings.flow.collectAsStateWithLifecycle(initialValue = CaptureSettings())
			CaptureTheme(settings.theme) { SharePage(drafts, bringing, uris.size, settings.base, onPick = ::put, onClose = ::finish) }
		}
		lifecycleScope.launch {
			app.storyStore.ensureLoaded()
			// One waiting to go out is as good as gone: adding to it now would be a race with the signal.
			drafts = app.storyStore.stories.value.values.filter { it.isDraft && it.postTo == null && it.conflict == null }.sortedByDescending { it.updatedAt }
			if (drafts.isEmpty()) put(null)
		}
	}

	private class Got(val photos: List<JsonObject>, val blocks: List<JsonObject>, val pending: List<PendingMedia>)

	/** Copy what was shared onto the phone. Anything that can't be read, or isn't a picture, film or sound, is left. */
	private suspend fun bringIn(uris: List<Uri>, onEach: (Int) -> Unit): Got {
		val blobs = captureApp.blobStore
		val photos = mutableListOf<JsonObject>()
		val blocks = mutableListOf<JsonObject>()
		val pending = mutableListOf<PendingMedia>()
		uris.forEachIndexed { i, uri ->
			onEach(i + 1)
			val mime = contentResolver.getType(uri) ?: "application/octet-stream"
			val kind = when { mime.startsWith("image/") -> "photo"; mime.startsWith("video/") -> "video"; mime.startsWith("audio/") -> "audio"; else -> return@forEachIndexed }
			val blobId = runCatching { blobs.importUri(uri) }.getOrNull() ?: return@forEachIndexed
			val file = blobs.file(blobId)
			val id = newBlockId(kind)
			val ref = PendingMedia.placeholderFor(id)
			if (kind == "photo") {
				val dims = MediaInfo.imageDims(file)
				photos += with(StoryDoc) { dumpPhoto(ref, dims?.w, dims?.h).takenAt(MediaInfo.gps(file)) }.with("takenAt", MediaInfo.takenAt(file))
				pending += PendingMedia(id, kind, blobId, mime)
			} else {
				val ms = MediaInfo.durationMs(file)
				blocks += if (kind == "video") StoryDoc.videoBlock(id, ref, mime, ms) else StoryDoc.audioBlock(id, ref, mime, ms)
				pending += PendingMedia(id, kind, blobId, mime, ms)
			}
		}
		return Got(photos, blocks, pending)
	}
}
