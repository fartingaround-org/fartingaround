/**
 * Public playback for a story's audio.
 *
 *   GET /api/stories/:slug/audio/:id
 *
 * `:id` is either an `audio` block's id or the `audio.id` of a photo inside a
 * `dump` block (a spoken caption). Stories are public, so the audio they
 * embed is too. Streams the stored object with the recorded MIME type (Range
 * supported, for scrubbing).
 *
 * (We don't proxy via the existing /api/drafts/.../media/... endpoint
 * because that one is admin/capture-token gated by design — drafts can
 * contain unpublished material. Story audio is already publishable, so
 * a separate, no-auth path is the right fit.)
 */

import { getStoryAndWaiting } from '#lib/server/stories.js';
import { serveObject } from '#lib/server/serve.js';
import { isCaptureRequest } from '#lib/server/auth-token.js';
import { canReadStory, isPrivate } from '#lib/story-access.js';
import { PRIVATE_CACHE, viewerFor } from '#lib/server/viewer.js';

function notFound(/** @type {string} */ msg, /** @type {object} */ detail) {
	return new Response(JSON.stringify({ error: msg, ...detail }, null, 2), {
		status: 404,
		headers: { 'content-type': 'application/json' }
	});
}

/** @param {import('#lib/types.js').Story} story @param {string} id @returns {{ key: string, mimeType?: string } | null} */
function clipIn(story, id) {
	for (const b of story.blocks || []) {
		if (b.type === 'audio' && b.id === id) return { key: b.r2Key, mimeType: b.mimeType };
		if (b.type === 'dump') {
			const clip = (b.photos || []).find((p) => p.audio?.id === id)?.audio;
			if (clip) return { key: clip.key, mimeType: clip.mimeType };
		}
	}
	return null;
}

/** @type {import('./$types').RequestHandler} */
export async function GET({ params, request, locals, url }) {
	const both = await getStoryAndWaiting(params.slug);
	const story = both?.story;
	if (!both || !story) return notFound('story_not_found', { slug: params.slug });
	// Drafts are for the admin, or the phone with its bearer token (it plays and
	// transcribes its own clips). To anyone else a draft gets the same answer as a
	// story that does not exist, so a guessed address cannot confirm there is one.
	const author = locals.isAdmin || isCaptureRequest(request);
	if (story.draft && !author) {
		return notFound('story_not_found', { slug: params.slug });
	}
	// Private stories: invited members only. Same answer as a missing story.
	if (!isCaptureRequest(request) && !canReadStory(story, await viewerFor({ locals, request, url }))) {
		return notFound('story_not_found', { slug: params.slug });
	}

	let found = clipIn(story, params.blockId);
	// A recording in changes that wait for Update is the author's alone.
	const unposted = !found && author && both.waiting ? clipIn(both.waiting, params.blockId) : null;
	found ??= unposted;
	if (!found) {
		return notFound('block_not_found', {
			slug: params.slug,
			blockId: params.blockId,
			blockTypesInStory: (story.blocks || []).map((b) => `${b.type}#${b.id}`)
		});
	}

	const res = await serveObject(request, found.key, {
		mime: found.mimeType || 'application/octet-stream',
		// A private story's media, or what isn't posted, must never sit in a shared cache.
		cacheControl: isPrivate(story) || story.draft || unposted ? PRIVATE_CACHE : 'public, max-age=86400'
	});
	if (res.status === 404) {
		return notFound('object_not_found', { slug: params.slug, blockId: params.blockId, key: found.key });
	}
	return res;
}
