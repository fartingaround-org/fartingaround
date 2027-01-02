package org.fartingaround.app.ui.editor

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.fartingaround.app.capture.AudioRecorder
import org.fartingaround.app.captureApp
import org.fartingaround.app.data.MediaInfo
import org.fartingaround.app.ui.components.ErrorText
import org.fartingaround.app.ui.components.fmtDuration
import org.fartingaround.app.ui.theme.LocalCaptureColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/** Something just captured: bytes in the blob store plus what we know about them. The editor turns it into blocks. */
data class Captured(
	/** photo | audio | video */
	val kind: String,
	val blobId: String,
	val mimeType: String,
	val w: Int? = null,
	val h: Int? = null,
	/** Latitude and longitude from the photo's EXIF, when it has them. */
	val place: Pair<Double, Double>? = null,
	/** When the photo says it was taken. */
	val takenAt: String? = null,
	val durationMs: Long? = null
)

/**
 * The tools along the bottom of the writing page, photos first: take one,
 * pick some (film too), film, record your voice, or write. Each thing lands
 * where you are in the story.
 *
 * Photos and videos are taken by the *system camera app* (TakePicture /
 * CaptureVideo) writing into a FileProvider URI in our private storage. That
 * gives us the phone's full-resolution output and all its computational
 * photography, which a hand-rolled in-app camera would lose. Library picks use
 * the Android Photo Picker, which needs no storage permission.
 */
@Composable
fun CaptureBar(onCapture: suspend (Captured) -> Unit, onWords: () -> Unit) {
	val context = LocalContext.current
	val app = context.captureApp
	// The app's own: fifty photos being brought in still land if you go back to the desk meanwhile.
	val scope = app.scope
	var bringing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
	val c = LocalCaptureColors.current
	var error by remember { mutableStateOf<String?>(null) }

	// ── Audio ───────────────────────────────────────────────────────────────
	val recorder = remember { AudioRecorder(context) }
	var recording by remember { mutableStateOf(false) }
	var elapsedMs by remember { mutableLongStateOf(0L) }
	DisposableEffect(Unit) { onDispose { if (recorder.isRecording) recorder.cancel() } }
	LaunchedEffect(recording) {
		val started = System.currentTimeMillis()
		while (recording) {
			elapsedMs = System.currentTimeMillis() - started
			delay(250)
		}
	}

	fun startRecording() {
		try {
			recorder.start(); recording = true; error = null
		} catch (e: Exception) {
			error = "Couldn't start recording: ${e.message}"
		}
	}

	fun stopRecording() {
		recording = false
		scope.launch {
			try {
				val r = recorder.stop()
				val blobId = app.blobStore.adoptFile(r.file)
				onCapture(Captured("audio", blobId, r.mimeType, durationMs = r.durationMs))
			} catch (e: Exception) {
				error = "Recording failed: ${e.message}"
			}
		}
	}

	val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
		if (granted) startRecording() else error = "Microphone permission denied."
	}

	// ── Photo / video intake ────────────────────────────────────────────────
	suspend fun addPhotoFromUri(uri: Uri, mimeHint: String?) {
		val blobId = app.blobStore.importUri(uri)
		val file = app.blobStore.file(blobId)
		val dims = MediaInfo.imageDims(file)
		onCapture(Captured("photo", blobId, mimeHint ?: context.contentResolver.getType(uri) ?: "image/jpeg", w = dims?.w, h = dims?.h, place = MediaInfo.gps(file), takenAt = MediaInfo.takenAt(file)))
	}

	suspend fun addVideoFromUri(uri: Uri, mimeHint: String?) {
		val blobId = app.blobStore.importUri(uri)
		val file = app.blobStore.file(blobId)
		onCapture(Captured("video", blobId, mimeHint ?: context.contentResolver.getType(uri) ?: "video/mp4", durationMs = MediaInfo.durationMs(file)))
	}

	// The camera app may kill us while it's open; keep the pending output path
	// in saveable state so the result can still be matched up.
	var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }

	fun newCameraFile(ext: String): Pair<File, Uri> {
		val dir = File(context.filesDir, "camera").apply { mkdirs() }
		val f = File(dir, "${System.currentTimeMillis()}.$ext")
		return f to FileProvider.getUriForFile(context, context.packageName + ".files", f)
	}

	val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
		val path = pendingCameraPath ?: return@rememberLauncherForActivityResult
		pendingCameraPath = null
		val f = File(path)
		if (ok && f.isFile) scope.launch {
			val blobId = app.blobStore.adoptFile(f)
			val file = app.blobStore.file(blobId)
			val dims = MediaInfo.imageDims(file)
			onCapture(Captured("photo", blobId, "image/jpeg", w = dims?.w, h = dims?.h, place = MediaInfo.gps(file), takenAt = MediaInfo.takenAt(file)))
		} else f.delete()
	}

	val captureVideo = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { ok ->
		val path = pendingCameraPath ?: return@rememberLauncherForActivityResult
		pendingCameraPath = null
		val f = File(path)
		if (ok && f.isFile) scope.launch {
			val blobId = app.blobStore.adoptFile(f)
			onCapture(Captured("video", blobId, "video/mp4", durationMs = MediaInfo.durationMs(app.blobStore.file(blobId))))
		} else f.delete()
	}

	val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
		if (uris.isNotEmpty()) scope.launch {
			uris.forEachIndexed { i, u ->
				bringing = i + 1 to uris.size
				val film = (context.contentResolver.getType(u) ?: "").startsWith("video/")
				runCatching { if (film) addVideoFromUri(u, null) else addPhotoFromUri(u, null) }.onFailure { error = "One didn’t come across: ${it.message}" }
			}
			bringing = null
		}
	}

	// One row, docked at the bottom of the page: five things a thumb can reach
	// with the keyboard up. While recording it becomes Stop / Cancel.
	Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
		bringing?.takeIf { it.second > 1 }?.let { (n, of) -> Text("Bringing in $n of $of", style = MaterialTheme.typography.bodySmall, color = c.onDeskSoft, modifier = Modifier.padding(start = 8.dp, top = 4.dp)) }
		Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
			if (recording) {
				Button(
					onClick = { stopRecording() },
					colors = ButtonDefaults.buttonColors(containerColor = c.wax),
					modifier = Modifier.weight(1f)
				) { Text("■ Stop ${fmtDuration(elapsedMs)}") }
				OutlinedButton(onClick = { recorder.cancel(); recording = false }) { Text("Cancel") }
			} else {
				CaptureAction(Icons.Filled.PhotoCamera, "Photo", "Take a photo", Modifier.weight(1f)) {
					val (f, uri) = newCameraFile("jpg")
					pendingCameraPath = f.path
					takePicture.launch(uri)
				}
				CaptureAction(Icons.Filled.PhotoLibrary, "Pick", "Pick photos and film you already have", Modifier.weight(1f)) {
					pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
				}
				CaptureAction(Icons.Filled.Videocam, "Film", "Film something", Modifier.weight(1f)) {
					val (f, uri) = newCameraFile("mp4")
					pendingCameraPath = f.path
					captureVideo.launch(uri)
				}
				CaptureAction(Icons.Filled.Mic, "Voice", "Record your voice", Modifier.weight(1f)) {
					val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
					if (granted) startRecording() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
				}
				CaptureAction(Icons.Filled.Edit, "Words", "Write something here", Modifier.weight(1f), onWords)
			}
		}
		error?.let { ErrorText(it) }
	}
}

/** One capture action: a line icon over a short label, 52dp tall. */
@Composable
private fun CaptureAction(icon: ImageVector, label: String, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
	Column(
		modifier
			.clip(RoundedCornerShape(6.dp))
			.clickable(onClickLabel = description, role = Role.Button, onClick = onClick)
			.heightIn(min = 52.dp)
			.padding(vertical = 4.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.Center
	) {
		Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
		Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
	}
}
