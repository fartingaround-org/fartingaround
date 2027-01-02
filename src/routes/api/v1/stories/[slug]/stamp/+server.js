/**
 * Who sees a posted story, for authoring clients.
 *
 *   PUT /api/v1/stories/:slug/stamp   { stamp: "public" | "private" | "draft" }
 *        → { story, waiting }
 *
 * Changes that and nothing else: words waiting for Update go on waiting.
 * "draft" takes the story back, and the draft has the newest words. Always
 * conditional, like ../waiting; 409 `conflict` when the story has moved on or
 * is a draft (posting one is PUT ../:slug, with its words).
 */
import { getStoryAndWaiting, stampStory } from '#lib/server/stories.js';
import { baseOf, fail, isAuthor, preflight, readJson, reply, whenSaving } from '#lib/server/api-v1.js';

/** @type {import('./$types').RequestHandler} */
export const OPTIONS = async ({ request }) => preflight(request);

/** @type {import('./$types').RequestHandler} */
export const PUT = async ({ request, locals, params }) => {
	if (!isAuthor(request, locals)) return fail(request, 401, 'unauthorized');
	const body = await readJson(request);
	const { stamp } = body;
	if (stamp !== 'public' && stamp !== 'private' && stamp !== 'draft') return fail(request, 400, 'bad_stamp', { want: ['public', 'private', 'draft'] });
	const both = await getStoryAndWaiting(params.slug);
	if (!both) return fail(request, 404, 'story_not_found', { slug: params.slug });
	const base = baseOf(request, body);
	if (base === undefined) return fail(request, 409, 'no_base', { hint: 'Send If-Match or baseUpdatedAt with the version your copy came from.', current: both.waiting ?? both.story });
	return whenSaving(request, params.slug, async () => reply(request, await stampStory(params.slug, stamp, base)));
};
