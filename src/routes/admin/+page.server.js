import { redirect } from '@sveltejs/kit';
import { blockId } from '#lib/blocks.js';
import { commentCounts } from '#lib/server/comments.js';
import { getDb } from '#lib/server/db.js';
import { listDrafts } from '#lib/server/drafts.js';
import { listStories, listWaiting, putStory, toSlug, uniqueSlug } from '#lib/server/stories.js';
import { isPrivate } from '#lib/story-access.js';
import { isNote, storyLabel } from '#lib/story-label.js';
import { matchesSearch, searchTerms } from '#lib/story-search.js';

/** The first few photos in a story, to know it by. @param {import('#lib/types.js').Story} s */
function firstPhotos(s) {
	/** @type {string[]} */
	const ids = [];
	for (const b of /** @type {any[]} */ (s.blocks ?? [])) {
		if (b.type === 'photo') ids.push(b.imageId);
		else if (b.type === 'dump') ids.push(...(b.photos ?? []).slice(0, 3).map((/** @type {any} */ p) => p.imageId));
		else if (b.type === 'diptych') ids.push(b.left?.imageId, b.right?.imageId);
		else if (b.type === 'gallery') ids.push(...(b.items ?? []).slice(0, 3).map((/** @type {any} */ g) => g.imageId));
		else if (b.type === 'video') ids.push(b.posterImageId);
		if (ids.length > 8) break;
	}
	return [...new Set(ids.filter(Boolean))].slice(0, 3);
}

/** @type {import('./$types').PageServerLoad} */
export const load = async ({ url }) => {
	const q = url.searchParams.get('q')?.trim() ?? '';
	const terms = searchTerms(q);
	const [all, counts, waiting] = await Promise.all([listStories(), commentCounts(await getDb()), listWaiting()]);
	const cards = all
		.filter((s) => matchesSearch(s, terms))
		.map((s) => ({
			slug: s.slug,
			label: storyLabel(s),
			titled: !isNote(s),
			date: s.date,
			location: s.location ?? '',
			cover: s.coverImageId ?? '',
			focus: s.coverFocus ?? null,
			photos: firstPhotos(s),
			draft: !!s.draft,
			kind: /** @type {'public' | 'private'} */ (isPrivate(s) ? 'private' : 'public'),
			comments: counts.get(s.slug) ?? 0,
			/** When changes that wait for Update were last saved. */
			waitingAt: waiting.get(s.slug) ?? '',
			updatedAt: s.updatedAt
		}));
	return {
		q,
		any: all.length > 0,
		// What was worked on last comes first; what is out keeps the site's own order.
		drafts: cards.filter((c) => c.draft).sort((a, b) => (a.updatedAt < b.updatedAt ? 1 : -1)),
		out: cards.filter((c) => !c.draft),
		// Old phone captures that were never turned into stories. The list has no
		// tab of its own any more, so it is only linked while something is waiting.
		oldDrafts: (await listDrafts().catch(() => [])).filter((d) => d.status === 'open').length
	};
};

/** @type {import('./$types').Actions} */
export const actions = {
	/** A new card, with whatever was typed in the box on it. */
	create: async ({ request }) => {
		const form = await request.formData();
		const words = String(form.get('words') || '').replace(/\r\n/g, '\n').trim();
		// The day where the author is, which the server can't know.
		const said = String(form.get('date') || '');
		const date = /^\d{4}-\d{2}-\d{2}$/.test(said) ? said : new Date().toISOString().slice(0, 10);

		// No title yet: it is addressed by its date, until it is first posted (lib/slug.js).
		const slug = await uniqueSlug(toSlug(date));
		const now = new Date().toISOString();
		await putStory({
			slug,
			title: '',
			date,
			location: '',
			summary: '',
			coverImageId: '',
			tags: [],
			blocks: words ? [{ type: 'text', id: blockId(), body: words }] : [],
			createdAt: now,
			updatedAt: now,
			draft: true
		});
		throw redirect(303, `/admin/${slug}`);
	}
};
