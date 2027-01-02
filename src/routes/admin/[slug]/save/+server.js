import { error, json } from '@sveltejs/kit';
import { getStoryAndWaiting, putStory, saveWaiting, stampStory, StoryConflict, StoryGone, uniqueSlug } from '#lib/server/stories.js';
import { addressOnPosting } from '#lib/slug.js';
import { changesNothing, mergeSave } from '#lib/story-save.js';

/**
 * Save from the web editor. `payload.baseUpdatedAt` is the version the editor
 * has; if the story has since been saved elsewhere (the phone), this answers
 * 409 with the server's newest instead of overwriting it. Omit
 * `baseUpdatedAt` (or send `force: true`) to overwrite regardless.
 *
 * There are three kinds:
 *
 *  - `payload.autosave` marks a save nobody pressed a button for. A draft's
 *    goes into the draft. A posted story's is kept beside it, and readers go
 *    on getting what they had. Without a base, or with an old one, it is
 *    refused; `force` doesn't apply to it.
 *  - `payload.stamp` ('public', 'private' or 'draft') changes who sees a posted
 *    story, or takes it back, and sends no words.
 *  - Anything else is Post or Update: what it carries is what readers get.
 *
 * The answer carries the story's version as `updatedAt`, and its `slug`: a
 * draft that began as a date moves to an address made from its title when it
 * is first posted (lib/slug.js).
 */
/** @type {import('./$types').RequestHandler} */
export const POST = async ({ request, params, locals }) => {
	if (!locals.isAdmin) throw error(401, 'Unauthorized');

	const payload = await request.json();
	const autosave = payload.autosave === true;
	const both = await getStoryAndWaiting(params.slug);
	if (!both) throw error(404, 'No such story');
	const existing = both.waiting ?? both.story;

	const ok = (/** @type {import('#lib/types.js').Story} */ s) => json({ ok: true, updatedAt: s.updatedAt, slug: s.slug });
	const conflict = (/** @type {StoryConflict} */ e) => json({ error: 'conflict', current: e.current, posted: e.posted }, { status: 409 });
	const base = typeof payload.baseUpdatedAt === 'string' ? payload.baseUpdatedAt : undefined;

	try {
		if (payload.stamp !== undefined) {
			if (!['public', 'private', 'draft'].includes(payload.stamp)) throw error(400, 'No such stamp');
			if (base === undefined) return conflict(new StoryConflict(both));
			const now = await stampStory(params.slug, payload.stamp, base);
			return ok(now.waiting ?? now.story);
		}

		const next = { ...mergeSave(existing, { ...payload, autosave }), slug: params.slug };
		if (autosave && !both.story.draft) {
			const now = await saveWaiting(params.slug, next, base ?? '');
			return ok(now.waiting ?? now.story);
		}
		if (!both.waiting && changesNothing(existing, next)) return ok(existing);
		// A story imported without an `updatedAt` has none to send back.
		if (autosave && base === undefined && existing.updatedAt) return conflict(new StoryConflict(both));

		// Posted for the first time, with a title it didn't have when it was started.
		const address = addressOnPosting(existing, next);
		return ok(
			await putStory(next, {
				mustExist: true,
				...(address ? { moveTo: await uniqueSlug(address) } : {}),
				...(base !== undefined && (autosave || !payload.force) ? { ifUpdatedAt: base } : {})
			})
		);
	} catch (e) {
		if (e instanceof StoryConflict) return conflict(e);
		if (e instanceof StoryGone) throw error(404, 'No such story');
		throw e;
	}
};
