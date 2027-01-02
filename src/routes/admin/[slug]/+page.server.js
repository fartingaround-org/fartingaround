import { error, redirect } from '@sveltejs/kit';
import { getDb } from '#lib/server/db.js';
import { countMembers } from '#lib/server/readers.js';
import { getStoryAndWaiting, deleteStory } from '#lib/server/stories.js';
import { deleteStoryMedia } from '#lib/server/story-media.js';
import { defaultVisibility, locationPrecision } from '#lib/server/settings.js';
import { transcriptionEnabled } from '#lib/server/transcribe.js';

/** @type {import('./$types').PageServerLoad} */
export const load = async ({ params }) => {
	const both = await getStoryAndWaiting(params.slug);
	if (!both) throw error(404, 'No such story');
	return {
		/** The newest version, which is the one to go on with. */
		story: both.waiting ?? both.story,
		/** What readers have, when that is something older. */
		posted: both.waiting ? both.story : null,
		defaultVisibility: await defaultVisibility(),
		precision: await locationPrecision(),
		members: await countMembers(await getDb()),
		canListen: transcriptionEnabled()
	};
};

/** @type {import('./$types').Actions} */
export const actions = {
	delete: async ({ params }) => {
		const both = await getStoryAndWaiting(params.slug);
		if (!both) throw redirect(303, '/admin');

		// Best-effort: every image, clip and full-res original the story referenced,
		// changes that were still waiting included.
		await deleteStoryMedia(both);

		await deleteStory(params.slug);
		throw redirect(303, '/admin');
	}
};
