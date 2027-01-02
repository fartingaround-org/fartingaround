/**
 * One story, for authoring clients.
 *
 *   GET    /api/v1/stories/:slug   → { story, waiting }   the author's copy
 *                                  (private EXIF and object keys included)
 *   PUT    /api/v1/stories/:slug   → { story, waiting }   create or replace
 *   DELETE /api/v1/stories/:slug   → 204         story + every file it referenced
 *
 * `story` is what readers get, or the draft itself. `waiting` is the newer
 * version of a posted story that waits for Update, or null (see ./waiting).
 *
 * PUT is conditional. Send the version your copy was based on, either as
 * `If-Match: "<updatedAt>"` or `baseUpdatedAt` in the body. A story's version
 * is the `updatedAt` of `waiting` if there is one, else of `story`. If the
 * server has moved on you get 409 `{ error: "conflict", current: <newest>,
 * posted: <what readers have, if older> }` and nothing is written — show
 * keep-mine / take-theirs, then either PUT again with the new base or GET and
 * merge. Replacing an existing story with no base at all is also a 409
 * (`no_base`), unless `?force=1`. Creating (slug not yet taken) needs none.
 *
 * A PUT of a posted story is Update: what it carries is what readers get, and
 * nothing is left waiting.
 *
 * `createdAt`/`updatedAt` in the body are ignored; the server owns them.
 */
import { getStoryAndWaiting, putStory, deleteStory } from '#lib/server/stories.js';
import { deleteStoryMedia } from '#lib/server/story-media.js';
import { normalizeStory } from '#lib/server/story-validate.js';
import { baseOf, corsHeaders, fail, isAuthor, isSlug, preflight, readJson, reply, whenSaving } from '#lib/server/api-v1.js';

/** @type {import('./$types').RequestHandler} */
export const OPTIONS = async ({ request }) => preflight(request);

/** @type {import('./$types').RequestHandler} */
export const GET = async ({ request, locals, params }) => {
	if (!isAuthor(request, locals)) return fail(request, 401, 'unauthorized');
	const both = await getStoryAndWaiting(params.slug);
	if (!both) return fail(request, 404, 'story_not_found', { slug: params.slug });
	return reply(request, both, 200, { etag: `"${both.story.updatedAt}"` });
};

/** @type {import('./$types').RequestHandler} */
export const PUT = async ({ request, locals, params, url }) => {
	if (!isAuthor(request, locals)) return fail(request, 401, 'unauthorized');
	if (!isSlug(params.slug)) return fail(request, 400, 'bad_slug', { slug: params.slug });
	const body = await readJson(request);

	const base = baseOf(request, body);
	const force = url.searchParams.get('force') === '1';

	const both = await getStoryAndWaiting(params.slug);
	const existing = both && (both.waiting ?? both.story);
	if (existing && base === undefined && !force) {
		return fail(request, 409, 'no_base', {
			hint: 'Send If-Match or baseUpdatedAt with the updatedAt your copy came from, or ?force=1 to overwrite.',
			current: existing
		});
	}

	const normalized = normalizeStory({ ...body, slug: params.slug }, existing ?? undefined);
	if ('error' in normalized) return fail(request, 400, normalized.error, normalized.detail);

	return whenSaving(request, params.slug, async () => {
		const story = await putStory(normalized.story, force ? {} : { ifUpdatedAt: base });
		return reply(request, { story, waiting: null }, existing ? 200 : 201, { etag: `"${story.updatedAt}"` });
	});
};

/** @type {import('./$types').RequestHandler} */
export const DELETE = async ({ request, locals, params }) => {
	if (!isAuthor(request, locals)) return fail(request, 401, 'unauthorized');
	const both = await getStoryAndWaiting(params.slug);
	if (!both) return fail(request, 404, 'story_not_found', { slug: params.slug });
	await deleteStoryMedia(both);
	await deleteStory(params.slug);
	return new Response(null, { status: 204, headers: corsHeaders(request) });
};
