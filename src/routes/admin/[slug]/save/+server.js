import { error, json } from '@sveltejs/kit';
import { getStory, putStory, StoryConflict, StoryGone, uniqueSlug } from '#lib/server/stories.js';
import { addressOnPosting } from '#lib/slug.js';
import { changesNothing, mergeSave } from '#lib/story-save.js';

/**
 * Save from the web editor. `payload.baseUpdatedAt` is the `updatedAt` the
 * editor loaded; if the story has since been saved elsewhere (the phone),
 * this answers 409 with the server's copy instead of overwriting it. Omit
 * `baseUpdatedAt` (or send `force: true`) to overwrite regardless.
 *
 * `payload.autosave` marks a save nobody pressed a button for. It only ever
 * updates a draft and leaves it a draft (see lib/story-save.js): a story that
 * has been posted meanwhile answers 409, and so does a missing or out-of-date
 * base. `force` doesn't apply to it.
 *
 * The answer carries the story's `slug`: a draft that began as a date moves
 * to an address made from its title when it is first posted (lib/slug.js).
 */
/** @type {import('./$types').RequestHandler} */
export const POST = async ({ request, params, locals }) => {
	if (!locals.isAdmin) throw error(401, 'Unauthorized');

	const payload = await request.json();
	const autosave = payload.autosave === true;
	const existing = await getStory(params.slug);
	if (!existing) throw error(404, 'No such story');

	const conflict = (/** @type {import('#lib/types.js').Story} */ current) =>
		json({ error: 'conflict', current }, { status: 409 });
	if (autosave && !existing.draft) return conflict(existing);

	const next = { ...mergeSave(existing, { ...payload, autosave }), slug: params.slug };
	if (changesNothing(existing, next)) return json({ ok: true, updatedAt: existing.updatedAt, slug: existing.slug });

	const base = typeof payload.baseUpdatedAt === 'string' ? payload.baseUpdatedAt : undefined;
	// A story imported without an `updatedAt` has none to send back.
	if (autosave && base === undefined && existing.updatedAt) return conflict(existing);

	// Posted for the first time, with a title it didn't have when it was started.
	const address = addressOnPosting(existing, next);
	try {
		const saved = await putStory(next, {
			mustExist: true,
			...(address ? { moveTo: await uniqueSlug(address) } : {}),
			...(base !== undefined && (autosave || !payload.force) ? { ifUpdatedAt: base } : {})
		});
		return json({ ok: true, updatedAt: saved.updatedAt, slug: saved.slug });
	} catch (e) {
		if (e instanceof StoryConflict) return conflict(e.current);
		if (e instanceof StoryGone) throw error(404, 'No such story');
		throw e;
	}
};
