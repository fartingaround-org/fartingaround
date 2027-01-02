package org.fartingaround.app.ui.drafts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.fartingaround.app.captureApp
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.firstPhoto
import org.fartingaround.app.model.label
import org.fartingaround.app.model.mediaCounts
import org.fartingaround.app.model.str
import org.fartingaround.app.ui.components.DeskSheet
import org.fartingaround.app.ui.components.Eyebrow
import org.fartingaround.app.ui.components.Muted
import org.fartingaround.app.ui.components.fmtDay
import org.fartingaround.app.ui.editor.imageModel
import org.fartingaround.app.ui.theme.LocalCaptureColors
import org.fartingaround.app.ui.theme.imageFilter

/** Something was shared from another app: a new story, or one already started? [bringing] counts the files as they are copied. */
@Composable
fun SharePage(drafts: List<LocalStory>, bringing: Int?, files: Int, imgBase: String, onPick: (String?) -> Unit, onClose: () -> Unit) {
	if (bringing != null) {
		// A photo or two is quicker than a sheet could open.
		if (files > 2 || bringing == 0 && drafts.isNotEmpty()) DeskSheet("Putting it on your desk", {}) {
			if (files > 0) {
				Text("$bringing of $files", style = MaterialTheme.typography.bodyLarge)
				LinearProgressIndicator({ bringing.toFloat() / files }, Modifier.fillMaxWidth().padding(bottom = 20.dp))
			}
		}
		return
	}
	if (drafts.isEmpty()) return
	val blobs = LocalContext.current.captureApp.blobStore
	DeskSheet("Where does this go?", onClose) {
		Row(
			Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(role = Role.Button) { onPick(null) }.padding(horizontal = 14.dp, vertical = 16.dp),
			horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
		) {
			Icon(Icons.Filled.Add, null, Modifier.size(26.dp), tint = LocalCaptureColors.current.wax)
			Text("A new story", style = MaterialTheme.typography.titleMedium)
		}
		Eyebrow("Or one you’ve started")
		Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
			drafts.forEach { s ->
				val pic = s.doc.str("coverImageId")?.takeIf { it.isNotBlank() } ?: s.doc.firstPhoto()
				val n = s.doc.mediaCounts().photos
				Row(
					Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)).clickable(role = Role.Button) { onPick(s.localId) }.padding(10.dp),
					horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
				) {
					if (pic != null) AsyncImage(imageModel(s, pic, imgBase, 160, blobs), null, Modifier.size(46.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop, colorFilter = imageFilter())
					Column(Modifier.weight(1f)) {
						Text(s.doc.label, style = if (s.title.isNotBlank()) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
						Muted(fmtDay(s.doc.str("date") ?: "") + if (n > 0) " · $n ${if (n == 1) "photo" else "photos"}" else "")
					}
				}
			}
		}
	}
}
