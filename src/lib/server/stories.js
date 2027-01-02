/**
 * Story repository. One row per story: the Story document as JSON plus the
 * columns we list and sort by. Works on SQLite or Postgres via db.js.
 *
 * A posted story can have a newer version beside it, waiting for the author
 * to press Update. It sits in its own column, and only getStoryAndWaiting()
 * brings it out: every other read here is what readers have. The rules are in
 * docs/models/waiting-changes.als, and tests/waiting-changes.test.js holds the
 * code to them.
 */

import { getDb, nowIso, parseDoc } from './db.js';
import { defaultVisibility } from './settings.js';
import { canReadStory, resolveVisibility } from '../story-access.js';
import { publicCoords, publicLocation } from '../location-privacy.js';
import { buildMediaIndex } from '../media-access.js';
import { storyLabel } from '../story-label.js';
import { sameWords } from '../story-save.js';
import { toSlug } from '../slug.js';

export { toSlug };

/**
 * Which files are public, derived from the stories (see lib/media-access.js).
 * Files used only by changes that wait for Update are in no story yet, so
 * they stay private. Kept in memory and rebuilt after any story is saved or
 * deleted through this module. A script that writes the database directly needs a restart.
 */
let storiesVersion = 0;
/** @type {{ version: number, index: import('../media-access.js').MediaIndex } | null} */
let mediaIndexCache = null;

export async function getMediaIndex() {
	if (mediaIndexCache && mediaIndexCache.version === storiesVersion) return mediaIndexCache.index;
	const version = storiesVersion;
	const index = buildMediaIndex(await listStories());
	if (version === storiesVersion) mediaIndexCache = { version, index };
	return index;
}

/**
 * Every story, newest-first by its own date; within a day, the one published
 * last comes first (not the one edited last, which would reshuffle a day
 * whenever a typo is fixed). Drafts, and stories from before publish times
 * were kept, go by when they were created.
 *
 * AUTHOR'S VIEW: drafts and private stories included. Only the admin and the
 * authoring API may use this. Anything a visitor can reach uses
 * listStoriesFor() instead.
 * @returns {Promise<import('#lib/types.js').Story[]>}
 */
/** @param {any} s */
const when = (s) => s.publishedAt || s.createdAt || '';

export async function listStories() {
	const db = await getDb();
	const rows = await db.all('SELECT doc FROM stories ORDER BY date DESC, updated_at DESC');
	/** @type {import('#lib/types.js').Story[]} */
	const stories = rows.map((r) => JSON.parse(r.doc));
	return stories.sort((a, b) => (a.date === b.date ? when(b).localeCompare(when(a)) : a.date < b.date ? 1 : -1));
}

/**
 * AUTHOR'S VIEW, like listStories(). Visitors' routes use getStoryFor().
 * @param {string} slug
 * @returns {Promise<import('#lib/types.js').Story | null>}
 */
export async function getStory(slug) {
	const db = await getDb();
	return parseDoc(await db.get('SELECT doc FROM stories WHERE slug = ?', [slug]));
}

/**
 * AUTHOR ONLY: a story as readers have it, and the changes waiting beside it.
 * `waiting` is a whole story whose `updatedAt` is when the changes were last
 * saved. The newest `updatedAt` of the two is the story's version: what an
 * editor sends back with its next save to show it has seen everything.
 * @typedef {{ story: import('#lib/types.js').Story, waiting: import('#lib/types.js').Story | null }} StoryAndWaiting
 * @param {string} slug
 * @returns {Promise<StoryAndWaiting | null>}
 */
export async function getStoryAndWaiting(slug) {
	return (await readRow(await getDb(), slug))?.both ?? null;
}

/** When the changes waiting beside each story were saved. @returns {Promise<Map<string, string>>} */
export async function listWaiting() {
	const rows = await (await getDb()).all('SELECT slug, waiting_at FROM stories WHERE waiting IS NOT NULL');
	return new Map(rows.map((r) => [String(r.slug), String(r.waiting_at)]));
}

/** What only posting decides. Waiting changes never carry their own. */
const NOT_WORDS = /** @type {const} */ (['slug', 'draft', 'visibility', 'createdAt', 'publishedAt']);

/**
 * Waiting words as the story they belong to has them.
 * @param {any} story @param {any} words @param {string} updatedAt
 */
function beside(story, words, updatedAt) {
	const waiting = { ...words, updatedAt };
	for (const k of NOT_WORDS) {
		if (story[k] === undefined) delete waiting[k];
		else waiting[k] = story[k];
	}
	return waiting;
}

/**
 * @param {import('./db.js').Db} db @param {string} slug
 * @returns {Promise<{ both: StoryAndWaiting, held: Held } | null>}
 */
async function readRow(db, slug) {
	const row = await db.get('SELECT doc, updated_at, waiting, waiting_at FROM stories WHERE slug = ?', [slug]);
	if (!row) return null;
	const story = JSON.parse(row.doc);
	const waiting = row.waiting ? beside(story, JSON.parse(row.waiting), String(row.waiting_at)) : null;
	return { both: { story, waiting }, held: { updatedAt: String(row.updated_at), waitingAt: row.waiting_at ?? '' } };
}

/** @param {StoryAndWaiting} both */
const newest = ({ story, waiting }) => waiting ?? story;

/** A time for the next version: now, and never the same as the one before. @param {StoryAndWaiting} [before] */
function nextVersion(before) {
	const last = before ? Date.parse(newest(before).updatedAt) : NaN;
	return Number.isFinite(last) && last >= Date.now() ? new Date(last + 1).toISOString() : nowIso();
}

/**
 * The stories this viewer may read, newest first. Pass the request's
 * `locals`; pass `{}` for "anyone at all" (feeds, public APIs).
 * @param {import('../story-access.js').Viewer} viewer
 */
export async function listStoriesFor(viewer) {
	return (await listStories()).filter((s) => canReadStory(s, viewer));
}

/**
 * One story if this viewer may read it, else null. A story that exists but
 * is not theirs to read looks exactly like one that does not exist.
 * @param {string} slug
 * @param {import('../story-access.js').Viewer} viewer
 */
export async function getStoryFor(slug, viewer) {
	const story = await getStory(slug);
	return story && canReadStory(story, viewer) ? story : null;
}

/**
 * Thrown when the caller's copy is stale. `current` is the newest version the
 * server has, waiting or not, so a client can show a keep-mine / take-theirs
 * choice. `posted` is what readers have, when that is something older.
 */
export class StoryConflict extends Error {
	/** @param {StoryAndWaiting} both */
	constructor(both) {
		const current = newest(both);
		super(`story ${current.slug} changed on the server (updatedAt ${current.updatedAt})`);
		this.name = 'StoryConflict';
		this.current = current;
		this.posted = both.waiting ? both.story : null;
	}
}

/** Thrown when the story was deleted while the caller was saving it. */
export class StoryGone extends Error {
	/** @param {string} slug */
	constructor(slug) {
		super(`story ${slug} no longer exists`);
		this.name = 'StoryGone';
	}
}

/**
 * The versions a row had when it was read. @typedef {{ updatedAt: string, waitingAt?: string }} Held
 */

/**
 * Write a story's row, and what waits beside it. With `held`, only if the row
 * still has those versions: the check and the write are one statement, so a
 * save landing from the phone in between is never written over. Without it,
 * only if there is no such story yet. Returns whether it wrote.
 * @param {import('./db.js').Db} db
 * @param {import('#lib/types.js').Story} story
 * @param {Held} [held]
 * @param {{ from?: string, waiting?: import('#lib/types.js').Story | null, waitingAt?: string }} [more]
 *   from: the address it has now, when this save moves it
 */
export async function writeStoryRow(db, story, held, { from = story.slug, waiting = null, waitingAt = '' } = {}) {
	const values = [story.date || '', story.draft ? 1 : 0, story.updatedAt, JSON.stringify(story), waiting ? JSON.stringify(waiting) : null, waiting ? waitingAt : null, story.slug];
	const { changes } = held
		? await db.run(
				`UPDATE stories SET date = ?, draft = ?, updated_at = ?, doc = ?, waiting = ?, waiting_at = ?, slug = ?
				 WHERE slug = ? AND updated_at = ? AND COALESCE(waiting_at, '') = ?`,
				[...values, from, held.updatedAt, held.waitingAt ?? '']
			)
		: await db.run(
				`INSERT INTO stories (date, draft, updated_at, doc, waiting, waiting_at, slug) VALUES (?, ?, ?, ?, ?, ?, ?)
				 ON CONFLICT (slug) DO NOTHING`,
				values
			);
	return changes > 0;
}

/**
 * Read a story, work out what it becomes, and write that, holding the row to
 * what was read. Every change to a stored story goes through here.
 *
 * With `ifUpdatedAt`, the version the caller's copy was based on, a story that
 * has moved on throws a StoryConflict and nothing is written. Without it, the
 * change is worked out again from whatever is there.
 * @param {string} slug
 * @param {string | undefined} ifUpdatedAt
 * @param {(both: StoryAndWaiting, now: string) => { story: import('#lib/types.js').Story, waiting: import('#lib/types.js').Story | null } | null} change
 *   null when there is nothing to write
 * @returns {Promise<StoryAndWaiting>}
 */
async function changeStory(slug, ifUpdatedAt, change) {
	const db = await getDb();
	for (;;) {
		const read = await readRow(db, slug);
		if (!read) throw new StoryGone(slug);
		const stale = ifUpdatedAt !== undefined && newest(read.both).updatedAt !== ifUpdatedAt;
		if (stale) throw new StoryConflict(read.both);
		const now = nextVersion(read.both);
		const next = change(read.both, now);
		if (!next) return read.both;
		if (await writeStoryRow(db, next.story, read.held, { from: slug, waiting: next.waiting, waitingAt: now })) {
			storiesVersion++;
			return { story: next.story, waiting: next.waiting && beside(next.story, next.waiting, now) };
		}
		// Saved by someone else in this very moment: look again.
	}
}

/**
 * Create a story, or write a whole new version of one: a draft's own content,
 * or what readers get. This is what Post and Update do. Changes that were
 * waiting are settled by it, so an editor sends the newest words.
 *
 * Pass `ifUpdatedAt` (the version the caller's copy was based on) to make the
 * write conditional: when the stored story has moved on, or has changes
 * waiting that the caller hasn't seen, a StoryConflict is thrown and nothing
 * is written.
 *
 * Pass `mustExist` when saving an open story: if it has been deleted
 * meanwhile, a StoryGone is thrown instead of bringing it back.
 *
 * Pass `moveTo`, a free address, to give an existing story that address in the
 * same write. Only for one nobody can have a link to yet (lib/slug.js).
 *
 * Pass `keepWaiting` from a tool that mends stories in bulk: it changes what
 * readers have and leaves the author's unposted words alone.
 *
 * @param {import('#lib/types.js').Story} story
 * @param {{ ifUpdatedAt?: string, mustExist?: boolean, moveTo?: string, keepWaiting?: boolean }} [opts]
 * @returns {Promise<import('#lib/types.js').Story>}
 */
export async function putStory(story, opts = {}) {
	const fallback = await defaultVisibility();
	/** @param {import('#lib/types.js').Story | null} existing @param {string} now */
	const made = (existing, now) => {
		const toSave = { ...story, createdAt: existing?.createdAt || now, updatedAt: now };
		// The moment it first stopped being a draft: what a reader calls "when it was
		// posted". Set once; later edits, or unpublishing and publishing again, keep it.
		const publishedAt = /** @type {any} */ (existing)?.publishedAt || (toSave.draft ? '' : now);
		if (publishedAt) /** @type {any} */ (toSave).publishedAt = publishedAt;
		else delete (/** @type {any} */ (toSave).publishedAt);
		// Visibility never changes by omission: an update that doesn't mention it
		// keeps what was stored, and a new story takes the owner's site default.
		const visibility = resolveVisibility(story.visibility, existing, existing ? 'public' : fallback);
		if (visibility) toSave.visibility = visibility;
		else delete toSave.visibility;
		if (existing && opts.moveTo) toSave.slug = opts.moveTo;
		return toSave;
	};
	for (;;) {
		try {
			const saved = await changeStory(story.slug, opts.ifUpdatedAt, ({ story: existing, waiting }, now) => {
				const next = made(existing, now);
				return { story: next, waiting: opts.keepWaiting && !next.draft ? waiting : null };
			});
			return saved.story;
		} catch (e) {
			if (!(e instanceof StoryGone) || opts.mustExist) throw e;
		}
		const fresh = made(null, nowIso());
		if (await writeStoryRow(await getDb(), fresh)) {
			storiesVersion++;
			return fresh;
		}
	}
}

/**
 * Keep changes to a posted story beside it. Readers go on getting what they
 * had. Changes that come back to what readers have leave nothing waiting.
 *
 * Saving what is already there is not a conflict, whatever it was based on:
 * that is the same save sent twice, because the answer to the first got lost.
 * @param {string} slug
 * @param {import('#lib/types.js').Story} next
 * @param {string} ifUpdatedAt
 */
export async function saveWaiting(slug, next, ifUpdatedAt) {
	const both = await getStoryAndWaiting(slug);
	if (!both) throw new StoryGone(slug);
	if (both.story.draft) throw new StoryConflict(both);
	if (sameWords(next, newest(both))) return both;
	return changeStory(slug, ifUpdatedAt, (now) => {
		if (now.story.draft) throw new StoryConflict(now);
		return { story: now.story, waiting: sameWords(next, now.story) ? null : next };
	});
}

/**
 * Change who sees a posted story, and nothing else: changes that wait go on
 * waiting. Taking it back ('draft') makes it a draft again, with the newest
 * words, because those are the ones the author would otherwise lose.
 * @param {string} slug
 * @param {'public' | 'private' | 'draft'} to
 * @param {string} ifUpdatedAt
 */
export async function stampStory(slug, to, ifUpdatedAt) {
	return changeStory(slug, ifUpdatedAt, (both, now) => {
		if (both.story.draft) throw new StoryConflict(both);
		if (to === 'draft') return { story: { ...newest(both), draft: true, updatedAt: now }, waiting: null };
		if (to === (both.story.visibility === 'private' ? 'private' : 'public')) return null;
		return { story: { ...both.story, visibility: to, updatedAt: now }, waiting: both.waiting };
	});
}

/** @param {string} slug */
export async function deleteStory(slug) {
	const db = await getDb();
	await db.run('DELETE FROM stories WHERE slug = ?', [slug]);
	storiesVersion++;
}

/**
 * Pick a slug that isn't taken: `base`, else `base-2`, `base-3`, …
 * @param {string} base
 */
export async function uniqueSlug(base) {
	let slug = base || 'story';
	if (!(await getStory(slug))) return slug;
	let i = 2;
	while (await getStory(`${slug}-${i}`)) i++;
	return `${slug}-${i}`;
}

/**
 * The list-view shape of a story: what an index, the admin list, or a phone
 * drafts screen needs, without the blocks.
 * @param {import('#lib/types.js').Story} s
 * @returns {import('#lib/types.js').StorySummary & { label: string, updatedAt: string, createdAt: string, blockCount: number }}
 */
export function summarizeStory(s) {
	return {
		slug: s.slug,
		title: s.title,
		// What to call it when the title is blank.
		label: storyLabel(s),
		date: s.date,
		location: s.location,
		summary: s.summary,
		coverImageId: s.coverImageId,
		tags: s.tags,
		draft: s.draft,
		visibility: s.visibility,
		createdAt: s.createdAt,
		updatedAt: s.updatedAt,
		blockCount: (s.blocks || []).length
	};
}

/**
 * The sky snapshot a visitor may be sent. The moon is the same for everyone,
 * but the minute the sun rose and set is a position: with locations hidden
 * those times stay with the author (blanked, not removed, so a reader that
 * expects the fields still finds them).
 * @param {import('#lib/types.js').AstroSnapshot} astro @param {unknown} precision
 * @returns {import('#lib/types.js').AstroSnapshot}
 */
function publicAstro(astro, precision) {
	if (precision !== 'hidden') return astro;
	const { astronomicalDawn: _dawn, astronomicalDusk: _dusk, ...rest } = astro;
	return { ...rest, sunrise: '', sunset: '' };
}

/**
 * The version of a story that visitors receive. Strips author-only data —
 * today that's the raw EXIF (GPS + time) kept on photo-dump photos, which
 * exists so a location can be applied from the editor later; a photo's
 * location is public only once `coords` has been set on it deliberately.
 *
 * It also decides how precisely the story's own `coords` go out: see
 * src/lib/location-privacy.js. Without a `precision` they are rounded to the
 * approximate area, so a caller that forgets to pass the site's setting (or
 * `.map(publicStory)`, which passes an index) can never publish the exact spot.
 *
 * Call this in every public load that ships a story's blocks to the client.
 *
 * @param {import('#lib/types.js').Story} story
 * @param {unknown} [precision]  the site's locationPrecision() setting
 * @returns {import('#lib/types.js').Story}
 */
export function publicStory(story, precision) {
	return {
		...story,
		...(story.astro ? { astro: publicAstro(story.astro, precision) } : {}),
		coords: publicCoords(story.coords, precision),
		// A place name passes through unless it is itself a precise position.
		location: publicLocation(story.location, precision),
		blocks: (story.blocks || []).map((b) => {
			// A single photo keeps what its file said too (for the editor's "use the
			// photo's location"); that is the author's, never a visitor's.
			if (b.type === 'photo' && 'exif' in b) {
				const { exif: _exif, ...rest } = /** @type {any} */ (b);
				return rest;
			}
			if (b.type !== 'dump') return b;
			return {
				...b,
				photos: (b.photos || []).map((p) => {
					const { exif: _exif, ...rest } = p;
					if (rest.audio) {
						// The object-store key is server-side detail; readers use audio.id.
						const { key: _key, ...audio } = rest.audio;
						rest.audio = /** @type {any} */ (audio);
					}
					return rest;
				})
			};
		})
	};
}
