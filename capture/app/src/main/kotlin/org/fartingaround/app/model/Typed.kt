package org.fartingaround.app.model

/**
 * The words in a field and the words in the store, kept in step while both can
 * change: typing is saved after a pause, and something else (Undo, the site's
 * version winning, a voice note's words arriving) may write the same field.
 *
 * What is being typed always wins. Our own saves coming back are known for
 * what they are, so a late one never puts old words back under the cursor.
 */
class Typed(initial: String) {
	var text = initial
	private var agreed = initial
	private val sent = ArrayDeque<String>()

	/** What to save now, or null when there is nothing new. */
	fun toSave(): String? {
		if (text == agreed) return null
		agreed = text
		sent += text
		return text
	}

	/** The store now says [value]. True when the field should show it. */
	fun arrived(value: String): Boolean {
		val ours = sent.lastIndexOf(value)
		if (ours >= 0) { repeat(ours + 1) { sent.removeFirst() }; return false }
		if (value == agreed) return false
		val untouched = text == agreed
		agreed = value
		if (untouched) text = value
		return untouched
	}
}
