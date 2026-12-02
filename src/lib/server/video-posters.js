/**
 * Posters for video blocks that have none chosen: one frame of the clip,
 * made with ffmpeg the first time someone asks and stored next to the clip
 * (`<r2Key>.poster.jpg`), so it is made once per video and then served like
 * any other file. Existing videos get one too, with nothing to migrate.
 */

import { extractPosterFrame } from './video-frame.js';
import { headObject, objectPath } from './objects.js';
import { videoPosterKey } from '../video-poster.js';

/** At most this many ffmpeg runs at once, so a feed reader asking for every poster can't swamp a small server. */
const MAX_RUNNING = 2;
/** After a failure (no ffmpeg, a clip it can't read), wait this long before trying that clip again. */
const RETRY_AFTER_MS = 60 * 60 * 1000;

/** @type {Map<string, Promise<boolean>>} */
const inFlight = new Map();
/** @type {Map<string, number>} */
const failedAt = new Map();
/** @type {(() => void)[]} */
const waiting = [];
let running = 0;

/**
 * The object key of the poster for the clip at `r2Key`, making it first if
 * needed; null when the clip is missing or no frame could be made.
 * @param {string} r2Key
 * @returns {Promise<string | null>}
 */
export async function ensureVideoPoster(r2Key) {
	const key = videoPosterKey(r2Key);
	if (await headObject(key)) return key;
	if (!(await headObject(r2Key))) return null;
	const failed = failedAt.get(key);
	if (failed && Date.now() - failed < RETRY_AFTER_MS) return null;

	let job = inFlight.get(key);
	if (!job) {
		job = limited(() => extractPosterFrame(objectPath(r2Key), objectPath(key))).finally(() => inFlight.delete(key));
		inFlight.set(key, job);
	}
	if (await job) {
		failedAt.delete(key);
		return key;
	}
	if (!failed) console.warn(`video poster: no frame could be made from ${r2Key} (is ffmpeg installed?)`);
	failedAt.set(key, Date.now());
	return null;
}

/** @template T @param {() => Promise<T>} fn @returns {Promise<T>} */
async function limited(fn) {
	// A finishing run hands its slot straight to the next in line, so the count never overshoots.
	if (running < MAX_RUNNING) running++;
	else await new Promise((resolve) => waiting.push(() => resolve(undefined)));
	try {
		return await fn();
	} finally {
		const next = waiting.shift();
		if (next) next();
		else running--;
	}
}
