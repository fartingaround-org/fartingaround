/** A story's address. Pure, shared by the server and the editor. */

/** @param {string} input */
export function toSlug(input) {
	return input
		.toLowerCase()
		.normalize('NFD')
		.replace(/[̀-ͯ]/g, '')
		.replace(/[^a-z0-9-]+/g, '-')
		.replace(/^-+|-+$/g, '')
		.slice(0, 80);
}

/** An address made from a date, because there was no title yet: 2026-11-19, 2026-11-19-2. */
const FROM_DATE = /^\d{4}-\d{2}-\d{2}(-\d+)?$/;

/**
 * Writing starts before there is a title, so a draft often gets its date for
 * an address. The first time it is posted, with a title by then, it moves to
 * an address made from that. Never after: once posted, people may have the
 * link, and a story that was ever out keeps its address for good.
 *
 * @param {{ slug: string, draft?: boolean, publishedAt?: string }} stored
 * @param {{ title?: string, draft?: boolean }} next
 * @returns {string} the address to move to (the caller makes sure it is free), or '' to stay
 */
export function addressOnPosting(stored, next) {
	if (!stored.draft || stored.publishedAt || next.draft || !FROM_DATE.test(stored.slug)) return '';
	const title = (next.title || '').trim();
	const slug = title.toLowerCase() === 'untitled' ? '' : toSlug(title);
	return slug && slug !== stored.slug ? slug : '';
}
