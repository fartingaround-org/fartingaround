/**
 * The poster for a story's video block: one frame of the clip, as a JPEG.
 *
 *   GET /api/stories/:slug/video/:blockId/poster
 *
 * Feed readers and the phone app show it before the video plays, instead of
 * the player's stock placeholder. Made with ffmpeg the first time it is
 * asked for, then kept (src/lib/server/video-posters.js). Who may see it is
 * exactly who may see the video.
 */

import { serveObject } from '#lib/server/serve.js';
import { notFound, readableVideoBlock } from '#lib/server/story-video.js';
import { ensureVideoPoster } from '#lib/server/video-posters.js';

/** @type {import('./$types').RequestHandler} */
export async function GET(event) {
	const found = await readableVideoBlock(event);
	if (found instanceof Response) return found;
	const { block, cacheControl } = found;

	const key = block.r2Key ? await ensureVideoPoster(block.r2Key) : null;
	if (!key) return notFound('poster_unavailable', { slug: event.params.slug, blockId: event.params.blockId });
	return serveObject(event.request, key, { mime: 'image/jpeg', cacheControl });
}
