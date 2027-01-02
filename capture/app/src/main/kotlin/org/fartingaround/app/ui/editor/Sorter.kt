package org.fartingaround.app.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntRect
import androidx.compose.ui.unit.toIntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.PhotoRef
import org.fartingaround.app.model.blocks
import org.fartingaround.app.model.label
import org.fartingaround.app.model.objs
import org.fartingaround.app.model.sortBlocks
import org.fartingaround.app.model.sortDump
import org.fartingaround.app.model.sortDumpByTime
import org.fartingaround.app.model.str
import org.fartingaround.app.model.withBlocks
import org.fartingaround.app.ui.components.Muted
import org.fartingaround.app.ui.theme.LocalCaptureColors

/** A pile with room to move things: hold a photo and take it where it goes. */
@Composable
fun PilePage(page: StoryPage, story: LocalStory, id: String, imgBase: String) {
	val photos = story.doc.blocks.firstOrNull { it.str("id") == id }?.objs("photos").orEmpty()
	LaunchedEffect(photos.isEmpty()) { if (photos.isEmpty()) page.over = null }
	SortPage("The pile, ${photos.size}", "Hold a photo, then take it where it goes. Tap one to caption it.", onDone = { page.over = null }, tools = {
		if (photos.count { it.str("takenAt") != null } > 1) TextButton(onClick = { page.reorder("Oldest first") { it.sortDumpByTime(id) } }) { Text("Oldest first") }
		TextButton(onClick = { page.reorder("Turned around") { it.sortDump(id, photos.indices.reversed().toList()) } }) { Text("Turn it around") }
	}) {
		Sorter(photos, 3, { it.str("imageId") ?: "" }, { order -> page.edit { it.sortDump(id, order) } }, { page.over = StoryPage.Over.Photo(PhotoRef(id, it)) }) { p ->
			Picture(story, p, imgBase, 360, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(2.dp)))
			if (!p.str("caption").isNullOrBlank()) Text("“ ”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.background, modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(2.dp)).background(LocalCaptureColors.current.postmark).padding(horizontal = 3.dp))
		}
	}
}

/** The whole story as a list, to put in order. */
@Composable
fun ArrangePage(page: StoryPage, story: LocalStory, imgBase: String) {
	val blocks = story.doc.blocks
	SortPage("Arrange", "Hold a part, then take it where it goes.", onDone = { page.over = null }) {
		Sorter(blocks, 1, { it.str("id") ?: "" }, { order -> val ids = order.mapNotNull { blocks.getOrNull(it)?.str("id") }; page.edit { it.sortBlocks(ids) } }, { page.at = blocks[it].str("id"); page.over = null }) { b ->
			Row(
				Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.background).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp)).padding(horizontal = 10.dp),
				horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
			) {
				val pic = if (b.str("type") == "photo") b else b.objs("photos").firstOrNull()
				if (pic != null) Picture(story, pic, imgBase, 160, Modifier.size(46.dp).clip(RoundedCornerShape(2.dp)))
				Column(Modifier.weight(1f)) {
					val n = b.objs("photos").size
					Muted(blockName(b.str("type")) + if (n > 0) ", $n photos" else "")
					// The block's own words, by the same rule a whole story is named.
					val words = b.str("body")?.takeIf { it.isNotBlank() } ?: b.str("caption") ?: b.str("transcript")
					if (words != null) Text(words.trim(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground)
				}
				Icon(Icons.Filled.DragHandle, null, tint = LocalCaptureColors.current.pencil)
			}
		}
	}
}

@Composable
private fun SortPage(title: String, how: String, onDone: () -> Unit, tools: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
	BackHandler(onBack = onDone)
	Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
		Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
			Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).semantics { heading() })
			Button(onDone, shape = RoundedCornerShape(6.dp)) { Text("Done") }
		}
		Muted(how, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
		if (tools != null) Row(Modifier.padding(horizontal = 8.dp)) { tools() }
		content()
	}
}

/**
 * Hold and drag to put things in order. The list follows the finger as it
 * goes, scrolls when it nears an edge, and is saved once, on letting go, as
 * the old positions in their new order. A screen reader gets "Move earlier"
 * and "Move later" on each thing instead.
 */
@Composable
private fun <T> Sorter(items: List<T>, columns: Int, name: (T) -> String, onOrder: (List<Int>) -> Unit, onTap: (Int) -> Unit, item: @Composable androidx.compose.foundation.layout.BoxScope.(T) -> Unit) {
	val names = items.map(name)
	// What is on the screen: old positions in the order being tried. Starts over whenever the story's own order changes.
	var order by remember(names) { mutableStateOf(items.indices.toList()) }
	var held by remember(names) { mutableIntStateOf(-1) }
	var finger by remember { mutableStateOf(Offset.Zero) }
	var pull by remember { mutableFloatStateOf(0f) }
	val grid = rememberLazyGridState()
	val haptic = LocalHapticFeedback.current

	fun under(at: Offset): Int? = grid.layoutInfo.visibleItemsInfo.firstOrNull { info ->
		info.size.toIntRect().contains(at.round() - info.offset)
	}?.index
	fun follow() {
		val to = under(finger) ?: return
		val from = order.indexOf(held)
		if (from < 0 || to == from) return
		order = order.toMutableList().apply { add(to, removeAt(from)) }
	}
	LaunchedEffect(held) { while (held >= 0) { withFrameNanos { }; if (pull != 0f) { grid.scrollBy(pull); follow() } } }

	LazyVerticalGrid(
		GridCells.Fixed(columns), state = grid,
		// While something is held, a finger going down is taking it there, not scrolling.
		userScrollEnabled = held < 0,
		contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
		horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
		modifier = Modifier.fillMaxSize().pointerInput(names) {
			val edge = 72.dp.toPx()
			detectDragGesturesAfterLongPress(
				onDragStart = { at ->
					// The grid's own padding is not part of where its items say they are.
					finger = at - Offset(16.dp.toPx(), 10.dp.toPx())
					under(finger)?.let { held = order[it]; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
				},
				onDrag = { change, by ->
					change.consume()
					if (held >= 0) {
						finger += by
						val y = change.position.y
						pull = when { y < edge -> (y - edge) / 6f; y > size.height - edge -> (y - (size.height - edge)) / 6f; else -> 0f }
						follow()
					}
				},
				onDragEnd = { pull = 0f; if (held >= 0 && order != items.indices.toList()) onOrder(order); held = -1 },
				onDragCancel = { pull = 0f; held = -1; order = items.indices.toList() }
			)
		}
	) {
		itemsIndexed(order, key = { _, i -> names[i] + "#" + i }) { at, i ->
			val up by animateFloatAsState(if (held == i) 1.06f else 1f)
			fun nudge(by: Int): Boolean { val to = at + by; if (to !in order.indices) return false; onOrder(order.toMutableList().apply { add(to, removeAt(at)) }); return true }
			Box(
				Modifier.animateItem().scale(up).then(if (held == i) Modifier.shadow(10.dp, RoundedCornerShape(4.dp)) else Modifier)
					.pointerInput(names) { detectTapGestures { onTap(i) } }
					.semantics(mergeDescendants = true) { customActions = listOf(CustomAccessibilityAction("Move earlier") { nudge(-1) }, CustomAccessibilityAction("Move later") { nudge(1) }) }
			) { item(items[i]) }
		}
	}
}
