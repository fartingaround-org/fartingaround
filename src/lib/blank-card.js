/**
 * A card that was taken and never written on. Nothing is lost by putting it
 * back, so leaving the writing page does, instead of keeping a pile of empty
 * drafts. Anything at all on it (a place, a tag, a cover) makes it a draft.
 * @param {Partial<import('./types.js').Story> | null | undefined} story
 */
export function isBlankCard(story) {
	if (!story || !story.draft || story.publishedAt) return false;
	const said = [story.title, story.summary, story.location, story.coverImageId].some((v) => v?.trim());
	if (said || story.tags?.length || story.coords || story.weather || story.astro) return false;
	return (story.blocks ?? []).every((b) => b.type === 'text' && !b.body.trim());
}
