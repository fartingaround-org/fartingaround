package org.fartingaround.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A sheet of paper that slides up over the page: a title, what it holds, and its one button kept in reach at the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeskSheet(title: String, onClose: () -> Unit, foot: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
	ModalBottomSheet(
		onDismissRequest = onClose,
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
		containerColor = MaterialTheme.colorScheme.background,
		contentColor = MaterialTheme.colorScheme.onBackground
	) {
		Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp)) {
			Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 14.dp).semantics { heading() })
			Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
			foot?.let { Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp), content = it) }
		}
	}
}
