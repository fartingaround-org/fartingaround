<script>
	/** One piece of the story, looking like it will when it's read, and written in place. */
	import Grow from '#lib/components/desk/Grow.svelte';
	import Icon from '#lib/components/desk/Icon.svelte';
	import { imageUrl, r2DerivativeUrl } from '#lib/image.js';
	import FilePick from './FilePick.svelte';
	import Film from './Film.svelte';
	import Pile from './Pile.svelte';
	import Shot from './Shot.svelte';
	import Voice from './Voice.svelte';
	import { NAMES, useEditor } from './editor.svelte.js';

	/** @type {{ block: any, index: number, total: number }} */
	let { block, index, total } = $props();
	const editor = useEditor();

	/** @param {number} by */
	function nudge(by) {
		editor.move(index, index + by);
		editor.show(block.id);
	}
	/** @param {KeyboardEvent} e */
	function onkeydown(e) {
		if (e.altKey && (e.key === 'ArrowUp' || e.key === 'ArrowDown')) {
			e.preventDefault();
			nudge(e.key === 'ArrowUp' ? -1 : 1);
		} else if (block.type === 'text' && !block.body && e.key === '/') {
			e.preventDefault();
			editor.open('more');
		} else if (block.type === 'text' && !block.body && e.key === 'Backspace' && total > 1) {
			// Nothing in it: backspace steps out of it, as it would between paragraphs.
			e.preventDefault();
			const before = editor.story.blocks[index - 1];
			editor.story.blocks = editor.story.blocks.filter((b) => b.id !== block.id);
			if (before) editor.show(before.id);
		}
	}
	/** @param {any} item a retired astro gallery's photo */
	function galleryThumb(item) {
		if (item?.imageId) return imageUrl(item.imageId, { w: 240, h: 240, fit: 'cover', q: 75 });
		if (item?.r2?.base && item.r2.widths?.length) return r2DerivativeUrl(item.r2, Math.min(...item.r2.widths));
		return '';
	}
	const SIDES = /** @type {('left' | 'right')[]} */ (['left', 'right']);
	const opening = $derived(index === 0);
</script>

<!-- svelte-ignore a11y_no_noninteractive_element_interactions -->
<div
	class="block {block.type}" class:col={!['photo', 'dump', 'diptych', 'video', 'gallery'].includes(block.type) || (block.type === 'photo' && (block.size ?? 'inline') === 'inline')}
	class:full={block.size === 'full'}
	data-block={block.id} role="group" aria-label={NAMES[block.type] ?? block.type}
	onfocusin={() => editor.enter(block.id)}
	{onkeydown}
>
	{#if block.type === 'text'}
		<Grow aria-label="Words" value={block.body} placeholder={opening ? 'Start anywhere' : 'And then'} oninput={(v) => (block.body = v)} />
	{:else if block.type === 'heading'}
		<input aria-label="Heading" value={block.body ?? ''} placeholder="A new part" oninput={(e) => (block.body = e.currentTarget.value)} />
	{:else if block.type === 'pull'}
		<Grow aria-label="Pulled quote" value={block.body} placeholder="The line worth making big" oninput={(v) => (block.body = v)} />
	{:else if block.type === 'aside'}
		{#if block.label}<input class="label" aria-label="Label" value={block.label} oninput={(e) => (block.label = e.currentTarget.value)} />{/if}
		<Grow aria-label="Scribble" value={block.body} placeholder="Psst" oninput={(v) => (block.body = v)} />
	{:else if block.type === 'code'}
		<div class="typed"><Grow aria-label="Shown exactly as typed" wrap="off" spellcheck="false" autocapitalize="off" autocomplete="off" value={block.body ?? ''} placeholder="Shown exactly as you type it" oninput={(v) => (block.body = v)} /></div>
		<div class="cap"><input aria-label="Note under it" value={block.caption ?? ''} placeholder="A note under it, if it needs one" oninput={(e) => (block.caption = e.currentTarget.value)} /></div>
	{:else if block.type === 'divider'}
		<Icon n="mark" s={54} />
		<input aria-label="Place" value={block.place ?? ''} placeholder="Where now?" oninput={(e) => (block.place = e.currentTarget.value)} />
		<input aria-label="Date" value={block.date ?? ''} placeholder="When?" oninput={(e) => (block.date = e.currentTarget.value)} />
	{:else if block.type === 'photo'}
		{@const frame = block.aspect || (block.pending && block.w && block.h ? `${block.w}/${block.h}` : '4/5')}
		{#if block.imageId || block.pending}
			<div class="frame" style:aspect-ratio={frame}>
				<Shot photo={block} aspect={block.pending ? undefined : frame} onclick={() => editor.open('photo', { at: { block: block.id } })} />
			</div>
		{:else}
			<FilePick class="blank" accept="image/*" onfiles={(files) => editor.replacePhoto({ block: block.id }, files)}><Icon n="photo" s={30} />Choose a photo</FilePick>
		{/if}
		<div class="cap"><input aria-label="Caption" value={block.caption ?? ''} placeholder="Caption" oninput={(e) => (block.caption = e.currentTarget.value)} /></div>
	{:else if block.type === 'dump'}
		<Pile {block} />
	{:else if block.type === 'diptych'}
		<div class="pair">
			{#each SIDES as side}
				{@const p = block[side]}
				<div style:aspect-ratio={block.aspect || '4/5'}>
					{#if p?.imageId || p?.pending}
						<Shot photo={p} w={800} aspect={p.pending ? undefined : block.aspect || '4/5'} label={`${side === 'left' ? 'Left' : 'Right'} photo. Open to caption it`} onclick={() => editor.open('photo', { at: { block: block.id, at: side } })} />
					{:else}
						<FilePick class="blank" accept="image/*" onfiles={(files) => editor.replacePhoto({ block: block.id, at: side }, files)}><Icon n="photo" s={30} />Choose a photo</FilePick>
					{/if}
				</div>
			{/each}
		</div>
		<div class="cap"><input aria-label="Caption" value={block.caption ?? ''} placeholder="Caption" oninput={(e) => (block.caption = e.currentTarget.value)} /></div>
	{:else if block.type === 'audio'}
		<Voice {block} />
	{:else if block.type === 'video'}
		<Film {block} />
	{:else if block.type === 'gallery'}
		<div class="retired">
			{#each (block.items ?? []).slice(0, 6) as item}
				{@const thumb = galleryThumb(item)}
				{#if thumb}<img src={thumb} alt={item.alt ?? ''} loading="lazy" />{/if}
			{/each}
			<p class="d-fact">{(block.items ?? []).length} astro photos{block.caption ? `, “${block.caption}”` : ''}. They still show on the story. You can move this or take it out, but not change it.</p>
		</div>
	{:else}
		<p class="d-fact">Something this page doesn’t know how to show ({block.type}). It stays as it is.</p>
	{/if}

	<div class="ctl">
		<button type="button" class="d-icon" disabled={index === 0} aria-label="Move up" title="Move up (Alt and up arrow)" onclick={() => nudge(-1)}><Icon n="up" s={18} /></button>
		<button type="button" class="d-icon" disabled={index === total - 1} aria-label="Move down" title="Move down (Alt and down arrow)" onclick={() => nudge(1)}><Icon n="down" s={18} /></button>
		<button type="button" class="d-icon" aria-label="Take it out" title="Take it out" onclick={() => editor.remove(block.id)}><Icon n="bin" s={18} /></button>
	</div>
</div>

<style>
	.block { position: relative; border-radius: 5px; }
	.block :global(:is(input, textarea)) { width: 100%; display: block; border: 0; padding: 0; background: transparent; outline: 0; }
	.ctl {
		position: absolute; right: -6px; top: -40px; z-index: 4; display: flex; opacity: 0; pointer-events: none;
		background: var(--color-paper); border: 1.5px solid var(--rule); border-radius: 8px; transition: opacity 0.12s;
	}
	.block:focus-within > .ctl, .block:hover > .ctl { opacity: 1; pointer-events: auto; }
	/* A finger has no hover: only the block being worked on shows them. */
	@media (hover: none) { .block:hover:not(:focus-within) > .ctl { opacity: 0; pointer-events: none; } }
	.ctl .d-icon { width: 40px; height: 40px; }

	.text :global(textarea) { font-size: 1.075rem; line-height: 1.7; color: var(--color-ink-soft); }
	.heading { border-top: 1px solid var(--rule); padding-top: 14px; }
	.heading input { font-family: var(--font-display); font-style: italic; font-weight: 500; font-size: 1.7rem; line-height: 1.15; letter-spacing: -0.01em; min-height: 44px; }
	.pull :global(textarea) { font-family: var(--font-display); font-style: italic; font-size: clamp(1.5rem, 3.4vw, 2.1rem); line-height: 1.2; text-align: center; }
	.aside { border-block: 1.5px dashed var(--rule); padding: 13px 4px; max-width: 26rem; }
	.aside :global(textarea) { font: 600 1.35rem/1.35 var(--font-hand); color: var(--color-wax); }
	.aside .label { font: 400 14px/1.4 var(--font-mono); color: var(--color-pencil); padding-bottom: 6px; }
	.typed { background: var(--color-paper-deep); padding: 13px 15px; border-radius: 5px; }
	.typed :global(textarea) { font: 400 0.85rem/1.6 var(--font-mono); white-space: pre; overflow-x: auto; }
	.divider { display: grid; grid-template-columns: 62px 1fr 1fr; gap: 14px; align-items: center; color: var(--color-pencil); }
	.divider input { border-bottom: 1.5px solid var(--rule); min-height: 44px; color: var(--color-ink); }
	.frame { position: relative; }
	.block :global(.blank) {
		display: grid; place-content: center; justify-items: center; gap: 6px; width: 100%; height: 100%; min-height: 180px;
		border: 1.5px dashed var(--rule); border-radius: 3px; color: var(--color-pencil); font-size: 16px;
	}
	.pair { display: grid; grid-template-columns: 1fr 1fr; gap: 6px; }
	.pair > div { position: relative; }
	.block :global(.cap) { font: 400 15px/1.45 var(--font-mono); color: var(--color-pencil); padding: 9px 2px 0; }
	.block :global(.cap input) { min-height: 34px; font: inherit; }
	.retired { display: flex; flex-wrap: wrap; gap: 6px; }
	.retired img { width: 72px; height: 72px; object-fit: cover; border-radius: 3px; }
	.retired p { flex: 1 0 100%; margin: 4px 0 0; }
</style>
