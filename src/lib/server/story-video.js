/**
 * Finding a story's video block for someone who asked for it: the clip
 * (/api/stories/:slug/video/:blockId) and its poster (…/poster) answer the
 * same question the same way, so it is written once, here.
 */

import { getStory } from './stories.js';
import { isCaptureRequest } from './auth-token.js';
import { canReadStory, isPrivate } from '../story-access.js';
import { PRIVATE_CACHE, viewerFor } from './viewer.js';

/** Diagnostic 404 — leaks the r2Key, but it's not secret on a personal site
 *  and it makes debugging migrated blocks tractable from the browser. */
export function notFound(/** @type {string} */ msg, /** @type {object} */ detail) {
	return new Response(JSON.stringify({ error: msg, ...detail }, null, 2), {
		status: 404,
		headers: { 'content-type': 'application/json' }
	});
}

/**
 * The story and its video block when this request may see them, or the 404
 * to send back. `cacheControl` is what the clip and its poster are served with.
 * @param {{ params: Record<string, string>, request: Request, locals: App.Locals, url: URL }} event
 * @returns {Promise<{ story: import('#lib/types.js').Story, block: import('#lib/types.js').VideoBlock, cacheControl: string } | Response>}
 */
export async function readableVideoBlock({ params, request, locals, url }) {
	const story = await getStory(params.slug);
	if (!story) return notFound('story_not_found', { slug: params.slug });
	// Mirror the story page's behaviour: drafts visible to admin, hidden
	// from the public. This is what was causing migrated videos to 404 on
	// stories that hadn't been flipped from draft → published yet.
	// Drafts: the admin, or the phone with its bearer token (it plays and transcribes its own clips).
	if (story.draft && !locals.isAdmin && !isCaptureRequest(request)) {
		return notFound('story_is_draft', {
			slug: params.slug,
			hint:
				'Story is still flagged as draft. Either flip "Draft" off in the ' +
				'admin editor for this story, or sign in as admin to preview.'
		});
	}
	// Private stories: invited members only. Same answer as a missing story.
	if (!isCaptureRequest(request) && !canReadStory(story, await viewerFor({ locals, request, url }))) {
		return notFound('story_not_found', { slug: params.slug });
	}

	const block = (story.blocks || []).find(
		(b) => b.id === params.blockId && b.type === 'video'
	);
	if (!block || block.type !== 'video') {
		return notFound('block_not_found', {
			slug: params.slug,
			blockId: params.blockId,
			blockTypesInStory: (story.blocks || []).map((b) => `${b.type}#${b.id}`)
		});
	}

	// A private story's media must never sit in a shared cache.
	const cacheControl = isPrivate(story) || story.draft ? PRIVATE_CACHE : 'public, max-age=86400';
	return { story, block, cacheControl };
}
