/**
 * What a story is started with on the desk, carried to its writing page.
 * Files can't travel in an address or a form that is followed by a redirect,
 * so they wait here, in this tab's memory, for the page that opens next.
 *
 * @typedef {{ files?: File[], open?: 'voice' | 'more' }} Start
 */

/** @type {{ slug: string, start: Start } | null} */
let waiting = null;

/** @param {string} slug @param {Start} start */
export function leaveStart(slug, start) {
	waiting = { slug, start };
}

/** Once only: coming back to the page later starts nothing. @param {string} slug @returns {Start | null} */
export function takeStart(slug) {
	const mine = waiting?.slug === slug ? waiting.start : null;
	waiting = null;
	return mine;
}
