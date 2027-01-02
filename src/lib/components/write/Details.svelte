<script>
	/** The back of the card: everything about the story that isn't the story. */
	import Grow from '#lib/components/desk/Grow.svelte';
	import LocationPicker from '#lib/components/admin/LocationPicker.svelte';
	import { photoLocation } from '#lib/blocks.js';
	import { imageUrl } from '#lib/image.js';
	import FilePick from './FilePick.svelte';
	import { useEditor } from './editor.svelte.js';

	/** @type {{ onthrow: () => void, lastDate: string }} */
	let { onthrow, lastDate } = $props();
	const editor = useEditor();
	const story = editor.story;
	const from = $derived(story.coords ? null : photoLocation(story));
	let placing = $state(false);
	const focus = $derived(story.coverFocus ?? { x: 0.5, y: 0.5 });
	const coverJob = $derived(editor.uploads.job(editor.coverJob));

	/** Every photo the cover could be, and the one it is. */
	const covers = $derived.by(() => {
		const ids = new Set();
		for (const b of /** @type {any[]} */ (story.blocks)) {
			if (b.type === 'photo') ids.add(b.imageId);
			else if (b.type === 'dump') for (const p of b.photos) ids.add(p.imageId);
			else if (b.type === 'diptych') ids.add(b.left?.imageId).add(b.right?.imageId);
			else if (b.type === 'gallery') for (const g of b.items ?? []) ids.add(g.imageId);
			else if (b.type === 'video') ids.add(b.posterImageId);
		}
		ids.add(story.coverImageId);
		return /** @type {string[]} */ ([...ids].filter(Boolean));
	});
	const WINDOW = 21 / 9;
	/** The cover's own shape, once it has loaded. */
	let shape = $state(WINDOW);
	/** How much of the picture the window shows, across and down. */
	const seen = $derived(shape > WINDOW ? { w: WINDOW / shape, h: 1 } : { w: 1, h: shape / WINDOW });
	/** @param {number} x @param {number} y */
	function keep(x, y) {
		const to = (/** @type {number} */ v) => Math.round(Math.max(0, Math.min(1, v)) * 100) / 100;
		story.coverFocus = { x: to(x), y: to(y) };
	}
	/** @param {string} id */
	function choose(id) {
		story.coverImageId = story.coverImageId === id ? '' : id;
		story.coverFocus = { x: 0.5, y: 0.5 };
	}
	/** @param {MouseEvent & { currentTarget: HTMLElement }} e */
	function aim(e) {
		if (!e.detail) return; // a press from the keyboard has no place
		const r = e.currentTarget.getBoundingClientRect();
		// What is under the pointer depends on how the picture is already cropped.
		const px = (e.clientX - r.left) / r.width;
		const py = (e.clientY - r.top) / r.height;
		keep((1 - seen.w) * focus.x + px * seen.w, (1 - seen.h) * focus.y + py * seen.h);
	}
	/** @param {KeyboardEvent} e */
	function nudge(e) {
		const by = /** @type {Record<string, [number, number]>} */ ({ ArrowLeft: [-0.05, 0], ArrowRight: [0.05, 0], ArrowUp: [0, -0.05], ArrowDown: [0, 0.05] })[e.key];
		if (!by) return;
		e.preventDefault();
		keep(focus.x + by[0], focus.y + by[1]);
	}

	// Tags are typed as one line; the story keeps a list. What is typed stays as
	// typed until something else changes the list.
	let typed = $state((story.tags ?? []).join(', '));
	const listed = (/** @type {string} */ v) => {
		const seen = new Set();
		return v.split(',').map((t) => t.trim()).filter((t) => t && !seen.has(t.toLowerCase()) && seen.add(t.toLowerCase()));
	};
	$effect(() => {
		const now = (story.tags ?? []).join(', ');
		if (listed(typed).join(', ') !== now) typed = now;
	});

	const spot = $derived(
		editor.precision === 'exact' ? 'on the exact spot' : editor.precision === 'hidden' ? '' : 'to about a kilometre'
	);
</script>

<label class="d-field"><span>Day</span><input type="date" value={story.date} oninput={(e) => (story.date = e.currentTarget.value)} onblur={() => { if (!story.date) story.date = lastDate; }} /></label>

<label class="d-field"><span>Place</span><input value={story.location ?? ''} placeholder="Town, lake, or vibe" oninput={(e) => (story.location = e.currentTarget.value)} />
	<small>
		{#if !story.coords}Just the name. It isn’t on your map.
		{:else if spot}On your map, {spot}.
		{:else}It knows the spot, but your site keeps spots hidden.{/if}
	</small></label>
<div class="d-acts">
	{#if from}<button type="button" class="d-link" onclick={() => editor.usePlace(from)}>Use where the photos were taken</button>{/if}
	<button type="button" class="d-link" aria-expanded={placing} onclick={() => (placing = !placing)}>{placing ? 'Put the map away' : story.coords ? 'Move it on the map' : 'Put it on the map'}</button>
	{#if story.coords}<button type="button" class="d-link" onclick={() => { const was = story.coords; story.coords = undefined; placing = false; editor.undoable('Off the map', () => (story.coords ??= was)); }}>Take it off the map</button>{/if}
</div>
{#if placing}<LocationPicker value={story.coords} hint={from ?? undefined} onChange={(c) => (story.coords = c)} />{/if}

<div class="d-field">
	<span>Cover</span>
	{#if story.coverImageId}
		<button type="button" class="aim" aria-label="Cover. Click what should stay in view when it’s cropped, or use the arrow keys" onclick={aim} onkeydown={nudge}>
			<img src={imageUrl(story.coverImageId, { w: 960, q: 80, fit: 'scale-down' })} alt="" style:object-position="{focus.x * 100}% {focus.y * 100}%" draggable="false" onload={(e) => { const img = /** @type {HTMLImageElement} */ (e.currentTarget); shape = img.naturalWidth / img.naturalHeight; }} />
			<!-- A point kept at 30% of the picture is at 30% of the window too. -->
			<i style:left="{focus.x * 100}%" style:top="{focus.y * 100}%"></i>
		</button>
		<small>Click what should stay in view when it’s cropped.</small>
	{/if}
	{#if coverJob}
		<small role="status">{coverJob.state === 'failed' ? `The cover didn’t go up. ${coverJob.error}` : `Going up, ${Math.round(coverJob.part * 100)}%`}</small>
	{/if}
	{#if covers.length}
		<div class="covers">{#each covers as id (id)}<button type="button" aria-pressed={story.coverImageId === id} aria-label={story.coverImageId === id ? 'The cover. Press to go without one' : 'Use this photo as the cover'} onclick={() => choose(id)}><img src={imageUrl(id, { w: 160, h: 120, fit: 'cover', q: 75 })} alt="" loading="lazy" /></button>{/each}</div>
	{:else}<small>Add a photo to the story and you can pick it here.</small>{/if}
	<FilePick class="d-link" accept="image/*" onfiles={(files) => editor.addCover(files[0])}>Use one that isn’t in the story</FilePick>
</div>

<label class="d-field"><span>One line for the front page</span><Grow value={story.summary ?? ''} placeholder="Why anyone should click" oninput={(v) => (story.summary = v)} /></label>
<label class="d-field"><span>Tags</span><input value={typed} placeholder="boats, pie" autocomplete="off" oninput={(e) => { typed = e.currentTarget.value; story.tags = listed(typed); }} /><small>With commas between them.</small></label>

<button type="button" class="d-link" onclick={onthrow}>Throw this story away</button>

<style>
	.aim { position: relative; display: block; width: 100%; aspect-ratio: 21/9; padding: 0; border: 0; overflow: hidden; border-radius: 4px; cursor: crosshair; }
	.aim img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; }
	.aim i { position: absolute; left: 50%; top: 50%; width: 26px; height: 26px; margin: -13px; border: 3px solid #fff; border-radius: 50%; box-shadow: 0 0 0 2px rgba(0, 0, 0, 0.55); }
	.covers { display: flex; gap: 7px; overflow-x: auto; scrollbar-width: thin; scrollbar-color: var(--color-pencil-soft) transparent; padding: 6px 4px 8px; }
	.covers button { flex: none; width: 76px; height: 58px; padding: 0; border: 0; border-radius: 3px; overflow: hidden; opacity: 0.75; cursor: pointer; }
	.covers img { width: 100%; height: 100%; object-fit: cover; }
	.covers button[aria-pressed='true'] { outline: 3px solid var(--color-wax); outline-offset: 1px; opacity: 1; }
</style>
