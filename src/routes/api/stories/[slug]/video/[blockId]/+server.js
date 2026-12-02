/**
 * Public playback for a story's video block.
 *
 *   GET /api/stories/:slug/video/:blockId
 *
 * Stories are public, so the video they embed is too. Looks up the story
 * by slug, finds the video block by id, and streams the R2 object behind
 * its r2Key, honouring HTTP Range so browsers can seek.
 */

import { serveObject } from '#lib/server/serve.js';
import { notFound, readableVideoBlock } from '#lib/server/story-video.js';

/**
 * Parse an HTTP Range header into the shape R2's binding expects.
 * Supports `bytes=N-`, `bytes=N-M`, and `bytes=-N` (suffix).
 *
 * @param {string | null} header
 * @param {number} size  total object size
 * @returns {null | { offset: number, length: number, end: number }}
 */
function parseRange(header, size) {
	if (!header) return null;
	const match = /^bytes=(\d*)-(\d*)$/.exec(header.trim());
	if (!match) return null;
	const startStr = match[1];
	const endStr = match[2];

	let offset;
	let end;
	if (startStr === '') {
		// suffix range: last N bytes
		const n = parseInt(endStr, 10);
		if (!Number.isFinite(n) || n <= 0) return null;
		offset = Math.max(0, size - n);
		end = size - 1;
	} else {
		offset = parseInt(startStr, 10);
		end = endStr === '' ? size - 1 : parseInt(endStr, 10);
		if (!Number.isFinite(offset) || !Number.isFinite(end)) return null;
		if (offset > end || offset >= size) return null;
		end = Math.min(end, size - 1);
	}
	return { offset, end, length: end - offset + 1 };
}

/** @type {import('./$types').RequestHandler} */
export async function GET(event) {
	const found = await readableVideoBlock(event);
	if (found instanceof Response) return found;
	const { block, cacheControl } = found;

	// Streams from the object store with Range support (seeking in long clips).
	const res = await serveObject(event.request, block.r2Key, {
		mime: block.mimeType || 'video/mp4',
		cacheControl
	});
	if (res.status === 404) {
		return notFound('object_not_found', { slug: event.params.slug, blockId: event.params.blockId, r2Key: block.r2Key });
	}
	return res;
}
