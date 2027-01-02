/** What people said: read it, answer it, hide it, show it again or delete it. */
import { fail } from '@sveltejs/kit';
import { dumpPhotoIds } from '#lib/blocks.js';
import { addComment, CommentError, commentsSeen, conversations, markCommentsSeen, moderateComment } from '#lib/server/comments.js';
import { getDb } from '#lib/server/db.js';
import { commentsMode } from '#lib/server/settings.js';
import { getStory, listStories } from '#lib/server/stories.js';
import { storyLabel } from '#lib/story-label.js';

const PAGE = 40;

/** @type {import('./$types').PageServerLoad} */
export const load = async ({ url }) => {
	const db = await getDb();
	const many = Math.min(400, Math.max(PAGE, Number(url.searchParams.get('many')) || PAGE));
	const [{ talks, more }, seen, mode, stories] = await Promise.all([conversations(db, many), commentsSeen(db), commentsMode(), listStories()]);
	const bySlug = new Map(stories.map((s) => [s.slug, s]));
	return {
		seen,
		more: more ? many + PAGE : 0,
		off: mode === 'off',
		talks: talks.map((t) => {
			const s = bySlug.get(t.storySlug);
			return {
				...t,
				story: s ? storyLabel(s) : t.storySlug,
				// A story back on the desk has no comments for anyone to answer in.
				out: !!s && !s.draft,
				photoId: t.photoId && s && dumpPhotoIds(s).has(t.photoId) ? t.photoId : null
			};
		})
	};
};

/** @param {FormData} f @param {() => Promise<unknown>} change */
async function attempt(f, change) {
	try {
		await change();
		return { done: true };
	} catch (e) {
		if (!(e instanceof CommentError)) throw e;
		const gone = e.code === 'not_found' || e.code === 'bad_parent';
		return fail(400, { id: String(f.get('id') || ''), error: gone ? 'That comment isn’t there any more.' : e.message });
	}
}

/** @param {'hide' | 'show' | 'delete'} what @returns {import('./$types').Action} */
const moderate = (what) => async ({ request }) => {
	const f = await request.formData();
	return attempt(f, async () => moderateComment(await getDb(), String(f.get('id') || ''), what));
};

/** @type {import('./$types').Actions} */
export const actions = {
	reply: async ({ request }) => {
		const f = await request.formData();
		const id = String(f.get('id') || '');
		const db = await getDb();
		const top = await db.get('SELECT story_slug FROM comments WHERE id = ?', [id]);
		const story = top ? await getStory(String(top.story_slug)) : null;
		// The same rules as on the story's own page.
		if (!story || story.draft || (await commentsMode()) === 'off') return fail(400, { id, error: 'There’s nowhere to answer this right now.' });
		return attempt(f, () => addComment(db, { storySlug: story.slug, author: { owner: true }, body: f.get('body'), parentId: id }));
	},
	hide: moderate('hide'),
	show: moderate('show'),
	delete: moderate('delete'),
	/** The list is on screen. Not done while loading it: a page can be fetched ahead, unseen. */
	seen: async ({ request }) => {
		const latest = String((await request.formData()).get('latest') || '');
		if (/^\d{4}-\d\d-\d\dT[\d:.]+Z$/.test(latest)) await markCommentsSeen(await getDb(), latest);
		return { done: true };
	}
};
