/**
 *   DELETE /admin/:slug/blank
 *
 * Puts back a card nobody wrote on, when its page is left. It looks for
 * itself: a story with anything on it, or that has ever been out, stays.
 */
import { isBlankCard } from '#lib/blank-card.js';
import { deleteStory, getStory } from '#lib/server/stories.js';

/** @type {import('./$types').RequestHandler} */
export const DELETE = async ({ params, locals }) => {
	if (!locals.isAdmin) return new Response('forbidden', { status: 403 });
	if (isBlankCard(await getStory(params.slug))) await deleteStory(params.slug);
	return new Response(null, { status: 204 });
};
