/**
 * Photos, recordings and films that are still on their way up.
 *
 * Something added to a story takes its place at once, with `pending` naming
 * the upload it is waiting for. What is saved never contains it: a story on
 * the server only ever points at files the server has. When the upload lands,
 * the real thing takes the same place, wherever it has been moved to.
 *
 * Pure functions, tested in tests/pending.test.js.
 *
 * @typedef {Record<string, unknown>} Landed  the fields a finished upload brings
 */

/** @param {any} x */
const waiting = (x) => typeof x?.pending === 'string';
/** Waiting, with nothing behind it yet. (A photo being replaced still has its old file.) @param {any} x */
const hollow = (x) => waiting(x) && !x.imageId && !x.r2Key;

/** @param {any} x */
function plain(x) {
	if (!waiting(x)) return x;
	const { pending: _pending, ...rest } = x;
	return rest;
}

/** @param {any} photo */
function plainPhoto(photo) {
	const p = plain(photo);
	if (!waiting(p.audio)) return p;
	const { audio, ...rest } = p;
	return audio.key ? { ...rest, audio: plain(audio) } : rest;
}

/**
 * The blocks as they can be saved: without anything that hasn't landed.
 * Blocks with nothing waiting come back as they are, not copied.
 * @param {any[]} blocks
 */
export function withoutPending(blocks) {
	const out = [];
	for (const b of blocks) {
		if (!someWaiting(b)) {
			out.push(b);
		} else if (b.type === 'dump') {
			const photos = (b.photos ?? []).filter((/** @type {any} */ p) => !hollow(p)).map(plainPhoto);
			if (photos.length) out.push({ ...b, photos });
		} else if (b.type === 'diptych') {
			// Half a pair is not a pair: it waits for both.
			if (!hollow(b.left) && !hollow(b.right)) out.push({ ...b, left: plain(b.left), right: plain(b.right) });
		} else if (!hollow(b)) {
			out.push(plain(b));
		}
	}
	return out;
}

/** @param {any} b */
function someWaiting(b) {
	return pendingIn(b).length > 0;
}

/** The uploads one block is waiting for. @param {any} b @returns {string[]} */
function pendingIn(b) {
	const ids = [];
	if (waiting(b)) ids.push(b.pending);
	if (b.type === 'dump') {
		for (const p of b.photos ?? []) {
			if (waiting(p)) ids.push(p.pending);
			if (waiting(p?.audio)) ids.push(p.audio.pending);
		}
	}
	if (b.type === 'diptych') for (const p of [b.left, b.right]) if (waiting(p)) ids.push(p.pending);
	return ids;
}

/** The uploads a story is waiting for. @param {any[]} blocks @returns {Set<string>} */
export function pendingIds(blocks) {
	return new Set(blocks.flatMap(pendingIn));
}

/**
 * The blocks with every upload that has landed put in place.
 * Anything typed on it meanwhile (a caption, a frame) stays.
 * @param {any[]} blocks
 * @param {Map<string, Landed>} landed
 */
export function land(blocks, landed) {
	if (!landed.size) return blocks;
	/** @param {any} x */
	const settle = (x) => {
		if (!waiting(x) || !landed.has(x.pending)) return x;
		return { ...plain(x), ...landed.get(x.pending) };
	};
	return blocks.map((b) => {
		if (!pendingIn(b).some((id) => landed.has(id))) return b;
		if (b.type === 'dump') {
			return {
				...b,
				photos: b.photos.map((/** @type {any} */ photo) => {
					const p = settle(photo);
					return waiting(p.audio) ? { ...p, audio: settle(p.audio) } : p;
				})
			};
		}
		if (b.type === 'diptych') return { ...b, left: settle(b.left), right: settle(b.right) };
		if (b.type === 'audio') {
			// On its own in a story, a recording's file goes by another name than it
			// does on a photo, and the block keeps the id it was given.
			const { id: _id, key, ...fields } = /** @type {any} */ (landed.get(b.pending));
			return { ...plain(b), ...fields, r2Key: key };
		}
		return settle(b);
	});
}

/**
 * Take an upload that won't be finished out of the story. What it was going
 * to replace stays.
 * @param {any[]} blocks @param {string} id
 */
export function giveUp(blocks, id) {
	/** @param {any} x */
	const mine = (x) => waiting(x) && x.pending === id;
	return blocks.flatMap((b) => {
		if (!pendingIn(b).includes(id)) return [b];
		if (b.type === 'dump') {
			const photos = b.photos.flatMap((/** @type {any} */ p) => {
				if (mine(p)) return p.imageId ? [plain(p)] : [];
				if (mine(p.audio)) return [plainPhoto(p)];
				return [p];
			});
			return photos.length ? [{ ...b, photos }] : [];
		}
		if (b.type === 'diptych') {
			const side = (/** @type {any} */ p) => (mine(p) ? plain(p) : p);
			return [{ ...b, left: side(b.left), right: side(b.right) }];
		}
		return hollow(b) ? [] : [plain(b)];
	});
}
