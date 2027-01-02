/**
 * Format an ISO date as "April 12, 2026".
 * @param {string} iso
 */
export function formatDate(iso) {
	if (!iso) return '';
	const d = new Date(iso);
	if (Number.isNaN(d.getTime())) return iso;
	return d.toLocaleDateString('en-US', {
		year: 'numeric',
		month: 'long',
		day: 'numeric',
		timeZone: 'UTC'
	});
}

/**
 * @param {string} iso
 */
export function formatDateShort(iso) {
	if (!iso) return '';
	const d = new Date(iso);
	if (Number.isNaN(d.getTime())) return iso;
	const m = d.toLocaleDateString('en-US', { month: 'short', timeZone: 'UTC' });
	return `${m} ${d.getUTCDate()} · ${d.getUTCFullYear()}`;
}

/**
 * @param {string} iso
 */
export function getYear(iso) {
	if (!iso) return 0;
	const d = new Date(iso);
	return Number.isNaN(d.getTime()) ? 0 : d.getUTCFullYear();
}

/**
 * How long ago something was, in words.
 * @param {string} iso @param {number} [now]
 */
export function ago(iso, now = Date.now()) {
	const mins = Math.round((now - Date.parse(iso)) / 60_000);
	if (!Number.isFinite(mins)) return '';
	if (mins < 1) return 'just now';
	if (mins < 60) return `${mins} ${mins === 1 ? 'minute' : 'minutes'} ago`;
	const hours = Math.round(mins / 60);
	if (hours < 24) return `${hours} ${hours === 1 ? 'hour' : 'hours'} ago`;
	const days = Math.round(hours / 24);
	return days === 1 ? 'yesterday' : days < 14 ? `${days} days ago` : `on ${formatDateShort(iso)}`;
}
