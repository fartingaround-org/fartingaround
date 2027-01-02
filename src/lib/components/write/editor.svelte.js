/**
 * What the pieces of the writing page share: the story, where the next thing
 * lands, and every way of changing it. The page makes one; the pieces ask for
 * it with useEditor().
 *
 * Saving is not here (the page does that): these only change the story.
 */
import { getContext, setContext, tick } from 'svelte';
import { blockId } from '#lib/blocks.js';
import { giveUp, land, pendingIds } from '#lib/pending.js';
import { createUploads, photosFrom } from '#lib/client/uploads.svelte.js';
import { ownFrame } from '#lib/client/media-files.js';

const KEY = Symbol('editor');
/** @returns {Editor} */
export const useEditor = () => getContext(KEY);

/** @typedef {ReturnType<typeof createEditor>} Editor */
/** Which photo: the one of a photo block, a side of a pair, or one in a pile. @typedef {{ block: string, at?: number | 'left' | 'right' }} PhotoRef */
/** @typedef {{ name: string, props?: Record<string, any> } | null} OpenSheet */

/** @type {Record<string, () => Record<string, unknown>>} */
const BLANK = {
	text: () => ({ body: '' }),
	heading: () => ({ body: '' }),
	pull: () => ({ body: '' }),
	aside: () => ({ body: '', label: '' }),
	code: () => ({ body: '', caption: '' }),
	divider: () => ({ place: '', date: '' })
};
/** @param {string} type */
export const newBlock = (type) => ({ type, id: blockId(), ...BLANK[type]() });

export const NAMES = /** @type {Record<string, string>} */ ({
	text: 'Words', heading: 'Heading', pull: 'Pulled quote', aside: 'Scribble', code: 'Exactly as typed',
	divider: 'Somewhere else', photo: 'Photo', dump: 'Pile of photos', diptych: 'Two side by side',
	gallery: 'Astro gallery', audio: 'Voice', video: 'Film'
});

/**
 * @param {{
 *   story: import('#lib/types.js').Story,
 *   slug: () => string,
 *   offerUndo: (did: string, undo: () => void) => void,
 *   precision: import('#lib/location-privacy.js').LocationPrecision,
 *   canListen: boolean
 * }} page  `story` is the page's own reactive copy; canListen: the server can turn speech into words
 */
export function createEditor({ story, slug, offerUndo, precision, canListen }) {
	/** The block the author was last in. */
	let cur = $state('');
	/** A gap they picked instead, by its position; -1 for none. */
	let here = $state(-1);
	let sheet = $state.raw(/** @type {OpenSheet} */ (null));
	/** Finished uploads, kept so an Undo that brings a photo back brings the finished one. @type {Map<string, Record<string, unknown>>} */
	const landed = new Map();
	/** What this page can show a photo from while the server's copy loads. */
	const previews = $state(/** @type {Record<string, string>} */ ({}));
	/** The upload that is going to be the cover. */
	let coverJob = $state('');

	const uploads = createUploads({
		onMeasured(id, { w, h }) {
			eachPhoto((p) => { if (p.pending === id) { p.w = w; p.h = h; } });
		},
		onLanded(id, fields, kind) {
			const preview = uploads.job(id)?.preview;
			if (kind === 'photo' && preview) previews[String(fields.imageId)] = preview;
			if (id === coverJob) {
				story.coverImageId = String(fields.imageId);
				story.coverFocus = { x: 0.5, y: 0.5 };
				coverJob = '';
				return;
			}
			landed.set(id, fields);
			settle();
			// The words arrive by themselves, when the server can make them out.
			if (kind === 'audio' && canListen) listen(String(fields.key));
		}
	});

	function settle() {
		story.blocks = land(story.blocks, landed).map((b) => {
			// A photo that came without a frame gets its own shape.
			if (b.type !== 'photo' || !b.imageId || b.aspect) return b;
			const aspect = ownFrame(b);
			return aspect && justLanded(b) ? { ...b, aspect } : b;
		});
	}
	/** Only photos added here: an older one without a frame keeps the site's. @param {any} b */
	const justLanded = (b) => !!b.imageId && [...landed.values()].some((f) => f.imageId === b.imageId);

	/** @param {(photo: any) => void} f */
	function eachPhoto(f) {
		for (const b of /** @type {any[]} */ (story.blocks)) {
			if (b.type === 'photo') f(b);
			else if (b.type === 'dump') b.photos.forEach(f);
			else if (b.type === 'diptych') [b.left, b.right].forEach(f);
		}
	}

	/** @param {string} id @returns {any} */
	const find = (id) => story.blocks.find((b) => b.id === id);

	/** @param {PhotoRef} ref @returns {any} the photo itself: writing to it changes the story */
	function photo({ block, at }) {
		const b = find(block);
		if (!b) return undefined;
		if (at === undefined) return b.type === 'photo' ? b : undefined;
		return typeof at === 'number' ? b.photos?.[at] : b[at];
	}

	/** Take something back, then put in place whatever landed while it was gone. @param {string} did @param {() => void} undo */
	function undoable(did, undo) {
		offerUndo(did, () => {
			undo();
			settle();
		});
	}
	/** An Undo for something done to one block: `undo` gets it as it is by then. @param {string} id @param {string} did @param {(now: any) => void} undo */
	function undoableIn(id, did, undo) {
		undoable(did, () => {
			const now = find(id);
			if (now) undo(now);
		});
	}

	// ── Where things land ────────────────────────────────────────────────────

	/** After the block last in, or at a gap that was picked. */
	function spot() {
		if (here >= 0) return Math.min(here, story.blocks.length);
		const i = story.blocks.findIndex((b) => b.id === cur);
		return i < 0 ? story.blocks.length : i + 1;
	}

	/** @param {any[]} blocks @param {'write' | 'look'} [then] put the cursor in it, or just bring it into view */
	function insert(blocks, then = 'look') {
		let at = spot();
		const list = [...story.blocks];
		// An empty bit of text is a place to put something, not something to keep.
		const prev = /** @type {any} */ (list[at - 1]);
		if (prev?.type === 'text' && !prev.body.trim() && blocks[0].type !== 'text') list.splice(--at, 1);
		list.splice(at, 0, ...blocks);
		story.blocks = list;
		cur = blocks[blocks.length - 1].id;
		here = -1;
		show(blocks[0].id, then);
	}

	/** @param {string} id @param {'write' | 'look'} [how] */
	async function show(id, how = 'write') {
		await tick();
		const el = document.querySelector(`[data-block="${CSS.escape(id)}"]`);
		if (!el) return;
		if (how === 'write') {
			const into = /** @type {HTMLElement | null} */ (el.querySelector('textarea, input:not([type="file"])') ?? el.querySelector('button'));
			into?.focus({ preventScroll: true });
		}
		el.scrollIntoView({ block: 'nearest' });
	}

	/** @param {string} id */
	function remove(id) {
		const i = story.blocks.findIndex((b) => b.id === id);
		if (i < 0) return;
		const gone = story.blocks[i];
		story.blocks = story.blocks.filter((b) => b.id !== id);
		undoable('Taken out', () => {
			story.blocks = story.blocks.toSpliced(i, 0, gone);
		});
	}

	/** @param {number} from @param {number} to */
	function move(from, to) {
		if (from === to || to < 0 || from < 0 || to >= story.blocks.length) return;
		const list = [...story.blocks];
		const [b] = list.splice(from, 1);
		list.splice(to, 0, b);
		story.blocks = list;
	}

	// ── Photos ───────────────────────────────────────────────────────────────

	/** @param {File} file */
	function waiting(file) {
		return { imageId: '', pending: uploads.add(file, 'photo').id, caption: '', alt: '' };
	}

	/**
	 * One or two photos stand alone; three or more make a pile, as on the phone.
	 * @param {Iterable<File>} files @param {string} [into] a pile to add them to @returns {boolean} whether there were any
	 */
	function addPhotos(files, into) {
		const list = photosFrom(files);
		if (!list.length) return false;
		const pile = into ? find(into) : null;
		if (pile) pile.photos.push(...list.map(waiting));
		else if (list.length < 3) insert(list.map((f) => ({ type: 'photo', id: blockId(), size: 'inline', ...waiting(f) })));
		else insert([{ type: 'dump', id: blockId(), photos: list.map(waiting), caption: '', size: 'wide', rowSize: 'm', slideshowSeconds: 5 }]);
		return true;
	}

	/** @param {Iterable<File>} files two of them */
	function addPair(files) {
		const list = photosFrom(files).slice(0, 2);
		if (!list.length) return false;
		const [left, right] = [list[0], list[1]].map((f) => (f ? waiting(f) : { imageId: '' }));
		insert([{ type: 'diptych', id: blockId(), left, right, caption: '', aspect: '4/5' }]);
		return true;
	}

	/** Put another photo in this one's place; its caption stays. @param {PhotoRef} ref @param {Iterable<File>} files */
	function replacePhoto(ref, files) {
		const [file] = photosFrom(files);
		const p = photo(ref);
		if (!file || !p) return;
		p.pending = uploads.add(file, 'photo').id;
		// The new one brings its own shape and its own time and place.
		if (ref.at === undefined) p.aspect = undefined;
		p.exif = p.takenAt = p.coords = undefined;
	}

	/** @param {PhotoRef} ref */
	function removePhoto({ block, at }) {
		const b = find(block);
		if (!b) return;
		if (typeof at !== 'number' || b.photos.length === 1) {
			if (typeof at === 'string') {
				const gone = b[at];
				b[at] = { imageId: '' };
				undoableIn(block, 'Photo taken out', (now) => { now[at] = gone; });
			} else remove(block);
			return;
		}
		const [gone] = b.photos.splice(at, 1);
		undoableIn(block, 'Photo taken out', (now) => { now.photos.splice(at, 0, gone); });
	}

	/** @param {string} block @param {number} from @param {number} to */
	function movePhoto(block, from, to) {
		const photos = find(block)?.photos;
		if (!photos || from === to || to < 0 || to >= photos.length) return;
		const [p] = photos.splice(from, 1);
		photos.splice(to, 0, p);
	}

	/** @param {File} file */
	function addCover(file) {
		if (coverJob) uploads.forget(coverJob);
		coverJob = uploads.add(file, 'photo').id;
	}

	/**
	 * Put the story where its photos were taken. The name is looked up, and
	 * filled in only if the author hasn't given one.
	 * @param {{ lat: number, lon: number }} at
	 */
	async function usePlace(at) {
		story.coords = { ...at };
		if ((story.location || '').trim()) return;
		try {
			const res = await fetch(`/admin/api/reverse-geocode?lat=${at.lat}&lon=${at.lon}`);
			const name = res.ok ? (await res.json()).name : null;
			if (name && !(story.location || '').trim() && story.coords?.lat === at.lat) story.location = name;
		} catch { /* it's on the map; the name can be typed */ }
	}

	// ── Voice and film ───────────────────────────────────────────────────────

	/** @param {Blob} file @param {number} [durationMs] @param {string} [name] */
	function addVoice(file, durationMs, name) {
		insert([{ type: 'audio', id: blockId(), r2Key: '', mimeType: '', caption: '', pending: uploads.add(file, 'audio', { durationMs, name }).id }]);
	}
	/** Say what a photo is. @param {PhotoRef} ref @param {Blob} file @param {number} [durationMs] */
	function addVoiceTo(ref, file, durationMs) {
		const p = photo(ref);
		if (p) p.audio = { pending: uploads.add(file, 'audio', { durationMs }).id };
	}
	/** @param {File} file */
	function addFilm(file) {
		insert([{ type: 'video', id: blockId(), r2Key: '', mimeType: '', caption: '', size: 'wide', pending: uploads.add(file, 'video').id }]);
	}

	/** Recordings being turned into words: '' while it's under way, else what went wrong. */
	const listening = $state(/** @type {Record<string, string>} */ ({}));
	/** The recording itself, in a block or on a photo. @param {string} key @returns {any} */
	function recording(key) {
		for (const b of /** @type {any[]} */ (story.blocks)) {
			if (b.type === 'audio' && b.r2Key === key) return b;
			if (b.type === 'dump') for (const p of b.photos) if (p.audio?.key === key) return p.audio;
		}
		return undefined;
	}
	/** Turn a recording into words. @param {string} key */
	async function listen(key) {
		if (listening[key] === '') return;
		listening[key] = '';
		try {
			const res = await fetch('/admin/api/transcribe', {
				method: 'POST',
				headers: { 'content-type': 'application/json' },
				body: JSON.stringify({ key })
			});
			const said = await res.json().catch(() => null);
			if (!res.ok || !said) throw new Error(said?.message || `The words didn't come back (${res.status}).`);
			const r = recording(key);
			if (r) Object.assign(r, { transcript: said.transcript, words: said.words, transcriptModel: said.model });
			delete listening[key];
		} catch (e) {
			listening[key] = e instanceof TypeError ? "The server can't be reached." : e instanceof Error ? e.message : String(e);
		}
	}

	/** Stop trying to send something, and leave the story without it. @param {string} job */
	function dropUpload(job) {
		uploads.forget(job);
		if (job === coverJob) coverJob = '';
		else story.blocks = giveUp(story.blocks, job);
	}

	const editor = {
		story, uploads, previews, precision, canListen, listening, listen,
		get slug() { return slug(); },
		get cur() { return cur; },
		get here() { return here; },
		set here(v) { here = v; },
		get sheet() { return sheet; },
		get coverJob() { return coverJob; },
		get waiting() { return pendingIds(story.blocks); },
		/** The author is in this block now. @param {string} id */
		enter(id) { if (cur !== id || here >= 0) { cur = id; here = -1; } },
		/** @param {string} name @param {Record<string, any>} [props] */
		open(name, props) { sheet = { name, props }; },
		close() { sheet = null; },
		find, photo, undoable, undoableIn, insert, show, remove, move,
		addPhotos, addPair, replacePhoto, removePhoto, movePhoto, addCover, usePlace, addVoice, addVoiceTo, addFilm, dropUpload
	};
	setContext(KEY, editor);
	return editor;
}
