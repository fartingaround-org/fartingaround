/**
 * What a save from the web editor is allowed to change. Pure functions, no
 * imports beyond the visibility rules: tested in tests/story-save.test.js.
 *
 * There are two kinds of save:
 *  - an ordinary one, when the author presses the button: it sends the
 *    story's content and who can see it;
 *  - an autosave, which nobody pressed. It can't post a story, take one back
 *    or change who sees it, whatever its payload says. A draft's goes into the
 *    draft; a posted story's is kept beside what readers have until Update is
 *    pressed (docs/models/waiting-changes.als). Half a sentence never goes live.
 */
import { withoutPending } from './pending.js';
import { visibilityOf } from './story-access.js';

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

/**
 * The part of a story that saves by itself: everything but who can see it, and nothing that is still on its way up. Also the body
 * the editor sends.
 * @param {import('./types.js').Story} story
 */
export function contentOf(story) {
	return {
		title: story.title,
		date: story.date,
		location: story.location || '',
		// null tells the server to clear; undefined would mean "don't touch".
		coords: story.coords || null,
		summary: story.summary || '',
		coverImageId: story.coverImageId || '',
		coverFocus: story.coverFocus || { x: 0.5, y: 0.5 },
		tags: story.tags || [],
		blocks: withoutPending(story.blocks ?? [])
	};
}

/**
 * The stored story with a save applied to it.
 * @param {import('./types.js').Story} existing
 * @param {any} payload
 * @returns {import('./types.js').Story}
 */
export function mergeSave(existing, payload) {
	const visibility = payload.autosave ? undefined : visibilityOf(payload.visibility);
	return {
		...existing,
		title: payload.title ?? existing.title,
		// A date box is empty for a moment while a date is being typed into it.
		date: DATE_RE.test(payload.date) ? payload.date : existing.date,
		location: payload.location ?? '',
		coords: normalizeCoords(payload.coords, existing.coords),
		summary: payload.summary ?? '',
		coverImageId: payload.coverImageId ?? '',
		coverFocus: normalizeFocus(payload.coverFocus),
		tags: Array.isArray(payload.tags) ? payload.tags : [],
		draft: payload.autosave ? !!existing.draft : !!payload.draft,
		// Unset in the payload → `existing.visibility` from the spread above stands.
		...(visibility ? { visibility } : {}),
		blocks: Array.isArray(payload.blocks) ? payload.blocks : []
	};
}

/**
 * True when a save would leave the story exactly as it is stored. That is
 * what a repeat looks like: the first try arrived, its answer got lost, and
 * the browser sent the same thing again. Not a conflict, nothing to write.
 * @param {import('./types.js').Story} existing
 * @param {import('./types.js').Story} next
 */
export function changesNothing(existing, next) {
	return JSON.stringify(existing) === JSON.stringify(next);
}

/**
 * Whether two versions are the same to the person who wrote them: the same
 * content, whoever can see it and whenever it was saved.
 * @param {import('./types.js').Story} a @param {import('./types.js').Story} b
 */
export function sameWords(a, b) {
	const words = (/** @type {import('./types.js').Story} */ s) => JSON.stringify([contentOf(s), s.weather ?? null, s.astro ?? null]);
	return words(a) === words(b);
}

/**
 * Reconcile the incoming `coords` payload with what's on the existing
 * story, validating the lat/lon shape and clamping into legal ranges.
 *   undefined    → not touched in this save
 *   null         → explicit clear
 *   { lat, lon } → set
 * @param {any} incoming
 * @param {any} existing
 */
function normalizeCoords(incoming, existing) {
	if (incoming === undefined) return existing;
	if (incoming === null) return undefined;
	if (typeof incoming !== 'object') return existing;
	const lat = Number(incoming.lat);
	const lon = Number(incoming.lon);
	if (!Number.isFinite(lat) || !Number.isFinite(lon)) return existing;
	if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return existing;
	return { lat, lon };
}

/**
 * @param {any} f
 * @returns {{x: number, y: number} | undefined}
 */
function normalizeFocus(f) {
	if (!f || typeof f !== 'object') return undefined;
	const x = Number(f.x);
	const y = Number(f.y);
	if (!Number.isFinite(x) || !Number.isFinite(y)) return undefined;
	return {
		x: Math.max(0, Math.min(1, x)),
		y: Math.max(0, Math.min(1, y))
	};
}
