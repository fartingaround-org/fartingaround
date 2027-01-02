package org.fartingaround.app.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.core.content.ContextCompat
import org.fartingaround.app.capture.AudioRecorder
import org.fartingaround.app.model.Typed
import org.fartingaround.app.ui.components.Eyebrow
import org.fartingaround.app.ui.components.fmtDuration
import org.fartingaround.app.ui.theme.LocalCaptureColors
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * Text that owns itself while you type and is saved after a short pause, or at
 * once when the field goes away. [key] starts it over when the thing being
 * edited changes (another block, another photo).
 */
@OptIn(FlowPreview::class)
@Composable
private fun rememberTyped(key: Any, value: String, onCommit: (String) -> Unit): MutableState<String> {
	val shown = rememberSaveable(key) { mutableStateOf(value) }
	val typed = remember(key) { Typed(value).also { it.text = shown.value } }
	val commit by rememberUpdatedState(onCommit)
	LaunchedEffect(key, value) { if (typed.arrived(value)) shown.value = value }
	LaunchedEffect(key) {
		snapshotFlow { shown.value }.onEach { typed.text = it }.debounce(400).collect { typed.toSave()?.let(commit) }
	}
	DisposableEffect(key) { onDispose { typed.text = shown.value; typed.toSave()?.let(commit) } }
	return shown
}

/** A labelled field, for the sheets. */
@Composable
fun DebouncedField(
	key: Any,
	value: String,
	label: String,
	onCommit: (String) -> Unit,
	modifier: Modifier = Modifier,
	placeholder: String? = null,
	singleLine: Boolean = true,
	minLines: Int = 1
) {
	var text by rememberTyped(key, value, onCommit)
	OutlinedTextField(
		value = text, onValueChange = { text = it },
		label = { Eyebrow(label) },
		placeholder = placeholder?.let { { Text(it) } },
		singleLine = singleLine, minLines = minLines,
		keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
		modifier = modifier
	)
}

/**
 * Words on the page itself: no box and no label, set the way they will be
 * read. [placeholder] is also what a screen reader calls the field.
 */
@Composable
fun PageWords(
	key: Any,
	value: String,
	style: TextStyle,
	placeholder: String,
	onCommit: (String) -> Unit,
	modifier: Modifier = Modifier,
	singleLine: Boolean = false,
	minLines: Int = 1,
	focus: FocusRequester? = null,
	onFocus: () -> Unit = {}
) {
	var text by rememberTyped(key, value, onCommit)
	val ink = MaterialTheme.colorScheme.onBackground
	val quiet = LocalCaptureColors.current.pencil
	BasicTextField(
		value = text, onValueChange = { text = if (singleLine) it.replace('\n', ' ') else it },
		textStyle = style.copy(color = ink),
		cursorBrush = SolidColor(LocalCaptureColors.current.wax),
		minLines = minLines,
		keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
		modifier = modifier.fillMaxWidth()
			.then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
			.onFocusChanged { if (it.isFocused) onFocus() }
			.semantics { contentDescription = placeholder },
		// Full width, or the lean of an italic last letter is cut off.
		decorationBox = { field -> Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) { if (text.isEmpty()) Text(placeholder, style = style, color = quiet); field() } }
	)
}

/**
 * Record-audio control: asks for the microphone, shows elapsed time while
 * recording, hands the finished clip back. Used by the capture bar and by a
 * dump photo's "record caption".
 */
@Composable
fun RecordButton(label: String, modifier: Modifier = Modifier, onRecorded: (AudioRecorder.Result) -> Unit, onError: (String) -> Unit) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val c = LocalCaptureColors.current
	val recorder = remember { AudioRecorder(context) }
	var recording by remember { mutableStateOf(false) }
	var elapsedMs by remember { mutableLongStateOf(0L) }
	DisposableEffect(Unit) { onDispose { if (recorder.isRecording) recorder.cancel() } }
	LaunchedEffect(recording) {
		val started = System.currentTimeMillis()
		while (recording) { elapsedMs = System.currentTimeMillis() - started; delay(250) }
	}
	fun start() {
		try { recorder.start(); recording = true } catch (e: Exception) { onError("Couldn't start recording: ${e.message}") }
	}
	val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
		if (granted) start() else onError("Microphone permission denied.")
	}
	if (recording) {
		Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			Button(
				onClick = {
					recording = false
					scope.launch { try { onRecorded(recorder.stop()) } catch (e: Exception) { onError("Recording failed: ${e.message}") } }
				},
				colors = ButtonDefaults.buttonColors(containerColor = c.wax),
				modifier = Modifier.weight(1f)
			) { Text("■ Stop ${fmtDuration(elapsedMs)}") }
			OutlinedButton(onClick = { recorder.cancel(); recording = false }) { Text("Cancel") }
		}
	} else {
		OutlinedButton(
			shape = RoundedCornerShape(6.dp),
			onClick = {
				val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
				if (granted) start() else mic.launch(Manifest.permission.RECORD_AUDIO)
			},
			modifier = modifier
		) { Text(label) }
	}
}
