<script>
	import { page } from '$app/state';
	import StoryBlocks from '#lib/components/StoryBlocks.svelte';
	import StoryHead from '#lib/components/StoryHead.svelte';
	import Comments from '#lib/components/Comments.svelte';
	import { imageUrl } from '#lib/image.js';
	import { isNote, noteThumbId, storyLabel } from '#lib/story-label.js';

	/**
	 * @type {{
	 *   data: {
	 *     story: import('#lib/types.js').Story, private: boolean,
	 *     newer: { slug: string, title: string } | null, older: { slug: string, title: string } | null,
	 *     comments: import('#lib/server/comments.js').PublicComment[],
	 *     commenting: { enabled: boolean, as: string | null }
	 *   },
	 *   form?: any
	 * }}
	 */
	let { data, form } = $props();
	const story = $derived(data.story);
	// No title: a note. No headline and no cover backdrop, just the date line and the content.
	const note = $derived(isNote(story));
	const label = $derived(storyLabel(story));
	const shareImage = $derived(noteThumbId(story));

	// Captions of the photo-dump photos, for the comment list to show beside a photo's comments.
	const dumpPhotos = $derived.by(() => {
		/** @type {Map<string, { caption?: string, alt?: string }>} */
		const m = new Map();
		for (const b of story.blocks || []) {
			if (b.type !== 'dump') continue;
			for (const p of b.photos || []) if (p?.imageId) m.set(p.imageId, { caption: p.caption, alt: p.alt });
		}
		return m;
	});
</script>

<svelte:head>
	<title>{label} — {page.data.site.name}</title>
	{#if data.private}<meta name="robots" content="noindex, noarchive" />{/if}
	{#if story.summary && !data.private}<meta name="description" content={story.summary} />{/if}
	{#if shareImage && !data.private}
		<meta property="og:image" content={imageUrl(shareImage, { w: 1200, h: 630, fit: 'cover' })} />
	{/if}
</svelte:head>

<article class="story">
	<StoryHead {story} private={data.private} />

	<StoryBlocks blocks={story.blocks} {note} />

	{#if story.tags?.length}
		<ul class="story-tags" aria-label="Tags">
			{#each story.tags as tag}
				<li><a href={`/stories?tag=${encodeURIComponent(tag)}`}>{tag}</a></li>
			{/each}
		</ul>
	{/if}

	<Comments comments={data.comments} commenting={data.commenting} {form} photos={dumpPhotos} />

	<footer class="story-footer">
		{#if data.newer || data.older}
			<nav class="neighbours" aria-label="More stories">
				{#if data.older}
					<a class="neighbour older" href={`/stories/${data.older.slug}`}>
						<span class="dir">← Earlier</span>
						<span class="display neighbour-title">{data.older.title}</span>
					</a>
				{/if}
				{#if data.newer}
					<a class="neighbour newer" href={`/stories/${data.newer.slug}`}>
						<span class="dir">Later →</span>
						<span class="display neighbour-title">{data.newer.title}</span>
					</a>
				{/if}
			</nav>
		{/if}
		<a href="/stories" class="back-link">← back to the logbook</a>
	</footer>
</article>

<style>
	.story { padding: 2rem 1.5rem 4rem; }
	.story-tags {
		list-style: none; padding: 0; margin: 3rem auto 0; max-width: 38rem;
		display: flex; flex-wrap: wrap; gap: 0.5rem;
	}
	.story-tags a {
		display: inline-flex; align-items: center; min-height: 2rem; padding: 0 0.7rem;
		font-family: var(--font-mono); font-size: 0.68rem; letter-spacing: 0.1em; text-transform: uppercase;
		color: var(--color-pencil); text-decoration: none;
		border: 1px solid var(--color-pencil-soft); border-radius: 999px;
	}
	.story-tags a:hover { color: var(--color-ink); border-color: var(--color-ink); }
	.story-footer {
		max-width: 38rem;
		margin: 5rem auto 0;
		padding-top: 2rem;
		border-top: 1px dashed var(--color-pencil-soft);
		text-align: center;
	}
	.back-link {
		font-family: var(--font-mono);
		font-size: 0.8rem;
		letter-spacing: 0.12em;
		text-transform: uppercase;
		text-decoration: none;
		color: var(--color-pencil);
	}
	.back-link:hover { color: var(--color-wax); }

	/* Earlier on the left, later on the right, wherever only one exists. */
	.neighbours { display: grid; grid-template-columns: 1fr 1fr; gap: 1.5rem; margin-bottom: 2.5rem; text-align: left; }
	.neighbour { display: grid; gap: 0.35rem; text-decoration: none; color: inherit; }
	.neighbour.older { grid-column: 1; }
	.neighbour.newer { grid-column: 2; text-align: right; }
	.dir {
		font-family: var(--font-mono); font-size: 0.68rem; letter-spacing: 0.14em; text-transform: uppercase;
		color: var(--color-pencil);
	}
	.neighbour-title { font-size: 1.25rem; line-height: 1.2; color: var(--color-ink); }
	.neighbour:hover .dir, .neighbour:hover .neighbour-title { color: var(--color-wax); }

	/* ── Phones: the cover runs edge to edge ─────────────────────────────── */
	@media (max-width: 640px) {
		.story { padding: 0 1.25rem 3rem; }
		.back-link { display: inline-block; padding: 0.7rem 0.2rem; }
		.neighbours { gap: 1rem; }
		.neighbour-title { font-size: 1.05rem; }
		.story-tags a { min-height: 2.75rem; }
	}
</style>
