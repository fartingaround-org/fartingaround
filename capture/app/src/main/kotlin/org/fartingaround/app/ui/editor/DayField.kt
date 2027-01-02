@file:OptIn(ExperimentalMaterial3Api::class)

package org.fartingaround.app.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import org.fartingaround.app.ui.components.Eyebrow
import org.fartingaround.app.ui.components.fmtDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** The day it happened. A story keeps a day and no time, so that is all this asks for. */
@Composable
fun DayField(label: String, date: String, onChange: (String) -> Unit) {
	val day = runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now(ZoneId.systemDefault()) }
	var picking by remember { mutableStateOf(false) }
	Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
		Eyebrow(label)
		OutlinedButton(onClick = { picking = true }, shape = RoundedCornerShape(6.dp)) { Text(fmtDay(day.toString())) }
	}
	if (picking) {
		// The picker works in UTC-midnight millis for the chosen day.
		val state = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
		DatePickerDialog(
			onDismissRequest = { picking = false },
			confirmButton = {
				TextButton(onClick = {
					state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
					picking = false
				}) { Text("That day") }
			},
			dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } }
		) { DatePicker(state = state) }
	}
}
