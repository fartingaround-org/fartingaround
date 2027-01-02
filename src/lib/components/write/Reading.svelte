<script>
	/** The whole story as readers will get it: header, cover, every piece, tags. */
	import StoryBlocks from '#lib/components/StoryBlocks.svelte';
	import StoryHead from '#lib/components/StoryHead.svelte';
	import { publicCoords, publicLocation } from '#lib/location-privacy.js';
	import { isNote } from '#lib/story-label.js';

	/** @type {{ story: import('#lib/types.js').Story, slug: string, precision: string }} */
	let { story, slug, precision } = $props();
	// What the server does before a story goes out (publicStory): places only as precisely as the site allows.
	const shown = $derived({ ...story, draft: false, coords: publicCoords(story.coords, precision), location: publicLocation(story.location, precision) });
</script>

<div class="as-read">
	<article>
		<StoryHead story={shown} />
		<StoryBlocks blocks={story.blocks} note={isNote(story)} {slug} media="/admin/api/media" />
		{#if story.tags?.length}<p class="tags">{story.tags.join(' · ')}</p>{/if}
	</article>
</div>

<style>
	.as-read { flex: 1; }
	article { padding: 2rem 1.5rem 5rem; overflow-x: clip; }
	.tags { max-width: 38rem; margin: 3rem auto 0; font-family: var(--font-mono); font-size: 0.72rem; letter-spacing: 0.1em; text-transform: uppercase; color: var(--color-pencil); }
	@media (max-width: 640px) { article { padding: 0 1.25rem 4rem; } }
</style>
