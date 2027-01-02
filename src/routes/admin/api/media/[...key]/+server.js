/**
 * Plays a recording or film to the author while it is being put in a story.
 *
 *   GET /admin/api/media/<key>
 *
 * Readers get theirs from /api/stories/:slug/…, which only knows what the
 * saved story has in it. The editor needs to play what isn't saved yet. Like
 * everything under /admin it answers the owner only.
 */
import { serveObject } from '#lib/server/serve.js';
import { PRIVATE_CACHE } from '#lib/server/viewer.js';

/** @type {import('./$types').RequestHandler} */
export const GET = async ({ request, params, locals }) => {
	if (!locals.isAdmin) return new Response('forbidden', { status: 403 });
	const key = params.key || '';
	if (!/^(audio|video|drafts)\//.test(key)) return new Response('not found', { status: 404 });
	try {
		return await serveObject(request, key, { cacheControl: PRIVATE_CACHE });
	} catch {
		return new Response('not found', { status: 404 }); // not a key at all
	}
};
export const HEAD = GET;
