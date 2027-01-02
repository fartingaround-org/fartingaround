package org.fartingaround.app.ui.editor

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.fartingaround.app.captureApp
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.PhotoRef
import org.fartingaround.app.model.Stamp
import org.fartingaround.app.model.firstPhoto
import org.fartingaround.app.model.goesAlone
import org.fartingaround.app.model.label
import org.fartingaround.app.model.obj
import org.fartingaround.app.model.postWord
import org.fartingaround.app.model.stamp
import org.fartingaround.app.model.str
import org.fartingaround.app.model.undescribed
import org.fartingaround.app.model.whereabouts
import org.fartingaround.app.ui.components.DeskSheet
import org.fartingaround.app.ui.components.Fireworks
import org.fartingaround.app.ui.components.Postmark
import org.fartingaround.app.ui.components.StampMark
import org.fartingaround.app.ui.theme.LocalCaptureColors
import org.fartingaround.app.ui.theme.imageFilter

/**
 * Who gets it? Choosing the stamp is choosing who sees the story, and the one
 * button sends it. [onPost] gets the stamp, and whether changes that wait for
 * Update go along with a new one.
 */
@Composable
fun PostSheet(story: LocalStory, online: Boolean, onClose: () -> Unit, onPost: (String, Boolean) -> Unit, onDescribe: (PhotoRef) -> Unit, onPlace: () -> Unit) {
	val was = !story.isDraft
	// A draft already meant for members keeps that. Otherwise everyone, as on the site.
	var to by rememberSaveable { mutableStateOf(if (was) story.stamp else if (story.isPrivate) Stamp.MEMBERS else Stamp.EVERYONE) }
	val rows = listOf(
		Triple(Stamp.EVERYONE, "Everyone", "Anyone with the address, plus your home page and feeds"),
		Triple(Stamp.MEMBERS, "Members", "The people you’ve let in, signed in"),
		if (was) Triple(Stamp.NONE, "Take it back", "Off the site. It goes back on your desk")
		else Triple(Stamp.NONE, "Just me for now", "It stays on your desk")
	)
	DeskSheet(
		if (was) "Who gets it now?" else "Who gets this one?", onClose,
		foot = {
			Button(onClick = { onPost(to, false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(6.dp)) {
				Text(story.postWord(to, online), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
			}
		}
	) {
		Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
			rows.forEach { (kind, name, what) ->
				val on = to == kind
				Row(
					Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
						.background(if (on) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background)
						.border(if (on) 2.dp else 1.dp, if (on) LocalCaptureColors.current.postmark else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
						.selectable(on, role = Role.RadioButton) { to = kind }.padding(10.dp),
					horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
				) {
					StampMark(kind, 50.dp)
					Column {
						Text(name, style = MaterialTheme.typography.titleMedium)
						Text(what, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
					}
				}
			}
		}
		if (to == Stamp.NONE && story.changed) Fact(Icons.Filled.Edit, "The draft keeps your newest words, not the ones readers had.")
		if (to != Stamp.NONE) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
			val alone = story.goesAlone(to)
			if (alone) Fact(Icons.Filled.Edit, "Only who sees it changes. What you’ve written since you posted still waits for Update.", "Send that too") { onPost(to, true) }
			val sends = story.changed || story.isDraft || to != story.stamp
			if (!online && sends) Fact(Icons.Filled.Warning, "You have no signal, so this happens by itself when you do. You can put your phone away.")
			else if (story.pending.isNotEmpty() && !alone) Fact(Icons.Filled.Info, (if (story.pending.size == 1) "One file goes" else "${story.pending.size} files go") + " up with it. You can put your phone away.")
			if (!was && story.title.isBlank()) Fact(Icons.Filled.Edit, "No title, so it goes out as a short note. That’s allowed.")
			if (story.doc.obj("coords") != null) Fact(Icons.Filled.Place, "It knows where it happened" + (story.doc.str("location")?.takeIf { it.isNotBlank() }?.let { ", $it" } ?: "") + ". Your site decides how closely its map shows that.", "Change", onPlace)
			val silent = story.doc.undescribed()
			if (silent.isNotEmpty()) Fact(
				Icons.Filled.Visibility, (if (silent.size == 1) "One photo has" else "${silent.size} photos have") + " no words for someone who can’t see ${if (silent.size == 1) "it" else "them"}.", "Add some"
			) { onDescribe(silent.first()) }
			if (to == Stamp.EVERYONE && story.stamp != Stamp.EVERYONE) Fact(Icons.Filled.Info, "You can take it back later, but copies people have already loaded can linger for a while.")
		}
	}
}

@Composable
private fun Fact(icon: ImageVector, text: String, act: String? = null, onAct: () -> Unit = {}) {
	Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
		Icon(icon, null, Modifier.padding(top = 1.dp).size(18.dp), tint = LocalCaptureColors.current.pencil)
		Column(Modifier.weight(1f)) {
			Text(text, style = MaterialTheme.typography.bodyMedium)
			if (act != null) TextButton(onClick = onAct, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(act) }
		}
	}
}

/**
 * Posted: the stamp is on, and once the site really has it the postmark lands
 * and the fireworks go off. Waiting for signal, it says so and keeps its offer
 * to change your mind.
 */
@Composable
fun PostedPage(story: LocalStory, over: StoryPage.Over.Posted, online: Boolean, imgBase: String, onDesk: () -> Unit, onWrite: () -> Unit, onTakeBack: () -> Unit, onTryAgain: () -> Unit) {
	val c = LocalCaptureColors.current
	val context = LocalContext.current
	val blobs = context.captureApp.blobStore
	val out = story.postTo == null && story.stamp == over.to
	val line = story.whereabouts(online)
	val address = story.slug?.let { "$imgBase/stories/$it" }
	val label = story.doc.label
	BackHandler(onBack = onDesk)

	val stick = remember { Animatable(1.9f) }
	LaunchedEffect(Unit) { stick.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }

	Box(Modifier.fillMaxSize().background(c.desk)) {
		if (out) Fireworks(Modifier.height(320.dp))
		Column(
			Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 48.dp),
			horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)
		) {
			// The story as a postcard.
			Box(Modifier.rotate(-1.5f).width(300.dp).height(200.dp).background(MaterialTheme.colorScheme.background)) {
				val pic = story.doc.str("coverImageId")?.takeIf { it.isNotBlank() } ?: story.doc.firstPhoto()
				if (pic != null) AsyncImage(imageModel(story, pic, imgBase, 720, blobs), null, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Crop, colorFilter = imageFilter())
				else Text(label, style = MaterialTheme.typography.headlineSmall, maxLines = 4, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 20.dp, end = 96.dp))
				StampMark(over.to, 66.dp, Modifier.align(Alignment.TopEnd).offset((-12).dp, 12.dp).rotate(3f).scale(stick.value))
				if (out) Postmark(story.doc.str("date") ?: "", 74.dp, if (pic != null) c.onDesk else c.postmark, Modifier.align(Alignment.TopEnd).offset((-34).dp, 42.dp))
			}
			Text(
				if (line.bad) "It didn’t go out." else if (!out) "Stamped, and in the bag." else if (over.again) "The new one’s out." else "And it’s out.",
				style = MaterialTheme.typography.headlineLarge, color = c.onDesk, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }
			)
			Text(
				when {
					line.bad -> story.syncError ?: line.text
					out -> "“$label” went to ${if (over.to == Stamp.EVERYONE) "everyone" else "your members"}."
					!online -> "There’s no signal here, so it will post itself when there is. You can put your phone away."
					story.syncError != null -> "Your site isn’t answering. It keeps trying by itself, and you can put your phone away."
					else -> line.text + ". You can put your phone away."
				},
				style = MaterialTheme.typography.bodyLarge, color = c.onDeskSoft, textAlign = TextAlign.Center
			)
			Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
				if (out && address != null) {
					Button({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) }, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(6.dp)) { Text("See it") }
					DeskButton("Send someone its link") {
						context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, address), null))
					}
				}
				if (line.bad || (!out && online && story.syncError != null)) Button(onTryAgain, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(6.dp)) { Text("Try now") }
				DeskButton("Back to the desk", onDesk)
				if (!out) DeskButton("Back to writing", onWrite)
			}
			TextButton(onClick = onTakeBack, colors = ButtonDefaults.textButtonColors(contentColor = c.onDeskSoft)) {
				Text(if (out) "Hang on, take it back" else "Don’t post it after all")
			}
		}
	}
}

/** A quiet button on the blue. */
@Composable
fun DeskButton(text: String, onClick: () -> Unit) {
	val c = LocalCaptureColors.current
	OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(6.dp), border = androidx.compose.foundation.BorderStroke(1.dp, c.onDeskSoft.copy(alpha = 0.5f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = c.onDesk)) { Text(text) }
}
