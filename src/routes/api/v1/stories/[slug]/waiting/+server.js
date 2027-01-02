/**
 * Changes to a posted story that wait for Update, for authoring clients.
 *
 *   PUT /api/v1/stories/:slug/waiting   → { story, waiting }
 *        body: a Story, like PUT ../:slug
 *
 * Keeps the newest words beside the story, so they can be picked up on
 * another device. Readers go on getting `story`. There is one waiting version
 * and every device shares it, so this is always conditional: send the version
 * your copy was based on, as `If-Match` or `baseUpdatedAt`. 409 `conflict`
 * when the story has moved on, and also when it is a draft (a draft saves
 * with PUT ../:slug).
 *
 * `draft`, `visibility` and the slug in the body are ignored. Sending what
 * readers already have puts the story back: `waiting` comes back null.
 * To send the changes to readers, PUT ../:slug with them.
 */
import { getStoryAndWaiting, saveWaiting } from '#lib/server/stories.js';
import { normalizeStory } from '#lib/server/story-validate.js';
import { baseOf, fail, isAuthor, preflight, readJson, reply, whenSaving } from '#lib/server/api-v1.js';

/** @type {import('./$types').RequestHandler} */
export const OPTIONS = async ({ request }) => preflight(request);

/** @type {import('./$types').RequestHandler} */
export const PUT = async ({ request, locals, params }) => {
	if (!isAuthor(request, locals)) return fail(request, 401, 'unauthorized');
	const body = await readJson(request);
	const both = await getStoryAndWaiting(params.slug);
	if (!both) return fail(request, 404, 'story_not_found', { slug: params.slug });
	const existing = both.waiting ?? both.story;
	const base = baseOf(request, body);
	if (base === undefined) return fail(request, 409, 'no_base', { hint: 'Send If-Match or baseUpdatedAt with the version your copy came from.', current: existing });
	const normalized = normalizeStory({ ...body, slug: params.slug }, existing);
	if ('error' in normalized) return fail(request, 400, normalized.error, normalized.detail);
	return whenSaving(request, params.slug, async () => reply(request, await saveWaiting(params.slug, normalized.story, base)));
};
