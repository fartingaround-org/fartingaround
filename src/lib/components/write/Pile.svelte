<script>
	/** A pile of photos, laid out in rows as readers see it. Drag to sort, tap to caption. */
	import Icon from '#lib/components/desk/Icon.svelte';
	import FilePick from './FilePick.svelte';
	import Shot from './Shot.svelte';
	import { useEditor } from './editor.svelte.js';

	/** @type {{ block: any }} */
	let { block } = $props();
	const editor = useEditor();
	let from = $state(-1);
	let to = $state(-1);

	const shape = (/** @type {any} */ p) => (p.w && p.h ? Math.max(0.4, Math.min(3.2, p.w / p.h)) : 1.5);
	const timed = $derived(block.photos.filter((/** @type {any} */ p) => p.takenAt).length > 1);
	const placed = $derived(block.photos.filter((/** @type {any} */ p) => p.coords).length);

	function drop() {
		if (from >= 0 && to >= 0) editor.movePhoto(block.id, from, to > from ? to - 1 : to);
		from = to = -1;
	}
	/** By the time they were taken; the ones that don't say keep their order, at the end. */
	function byTime() {
		const before = [...block.photos];
		const order = before.map((p, i) => ({ p, i }));
		order.sort((a, b) => {
			if (a.p.takenAt && b.p.takenAt) return a.p.takenAt < b.p.takenAt ? -1 : a.p.takenAt > b.p.takenAt ? 1 : a.i - b.i;
			return a.p.takenAt ? -1 : b.p.takenAt ? 1 : a.i - b.i;
		});
		block.photos = order.map((x) => x.p);
		const was = new Map(before.map((p, i) => [p.pending || p.imageId, i]));
		editor.undoableIn(block.id, 'Sorted by the time they were taken', (now) => {
			const place = (/** @type {any} */ p) => was.get(p.pending || p.imageId) ?? before.length;
			now.photos = [...now.photos].sort((a, b) => place(a) - place(b));
		});
	}
</script>

<div class="pile" class:small={block.rowSize === 's'} class:large={block.rowSize === 'l'}>
	{#each block.photos as p, i}
		{#if p.section}<div class="part">{p.section}</div>{/if}
		<!-- svelte-ignore a11y_no_static_element_interactions -->
		<div
			class="ph" class:drag={from === i} class:drop={from >= 0 && to === i} class:dropend={from >= 0 && to === i + 1 && i === block.photos.length - 1}
			style:--a={shape(p).toFixed(3)}
			draggable="true"
			ondragstart={(e) => { from = i; if (e.dataTransfer) { e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', String(i)); } }}
			ondragover={(e) => {
				if (from < 0) return;
				e.preventDefault();
				e.stopPropagation();
				const r = e.currentTarget.getBoundingClientRect();
				to = e.clientX > r.left + r.width / 2 ? i + 1 : i;
			}}
			ondrop={(e) => { if (from < 0) return; e.preventDefault(); e.stopPropagation(); drop(); }}
			ondragend={() => (from = to = -1)}
		>
			<Shot photo={p} w={640} label={`Photo ${i + 1} of ${block.photos.length}${p.caption ? `: ${p.caption}` : ''}. Open to caption it`} onclick={() => editor.open('photo', { at: { block: block.id, at: i } })} />
		</div>
	{/each}
	<FilePick class="add" accept="image/*" multiple onfiles={(files) => editor.addPhotos(files, block.id)}><Icon n="more" />More</FilePick>
</div>
<div class="tools">
	<span class="d-fact">{block.photos.length} {block.photos.length === 1 ? 'photo' : 'photos'}. Drag to sort, tap to caption</span>
	{#if timed}<button type="button" class="d-link" onclick={byTime}>Sort by time taken</button>{/if}
	<button type="button" class="d-link" onclick={() => editor.open('pile', { block: block.id })}>{placed ? `Size and map (${placed} on it)` : 'Size and map'}</button>
</div>
<div class="cap"><input value={block.caption ?? ''} placeholder="A line about the lot of them" aria-label="Caption for the pile" oninput={(e) => (block.caption = e.currentTarget.value)} /></div>

<style>
	.pile { --rh: 170px; display: flex; flex-wrap: wrap; gap: 6px; }
	.pile.small { --rh: 120px; }
	.pile.large { --rh: 230px; }
	.ph { position: relative; height: var(--rh); flex: var(--a) 1 calc(var(--a) * var(--rh)); max-width: calc(var(--a) * var(--rh) * 1.7); }
	.ph.drag { opacity: 0.35; }
	.ph.drop::before, .ph.dropend::before { content: ''; position: absolute; left: -5px; top: 0; bottom: 0; width: 4px; background: var(--color-wax); border-radius: 2px; z-index: 3; }
	.ph.dropend::before { left: auto; right: -5px; }
	.part { flex: 1 0 100%; font-family: var(--font-display); font-style: italic; font-weight: 500; font-size: 23px; padding: 14px 0 4px; }
	.pile :global(.add) {
		flex: 0 0 92px; height: var(--rh); border: 1.5px dashed var(--rule); border-radius: 3px;
		display: grid; place-content: center; justify-items: center; gap: 4px; color: var(--color-pencil); font-size: 15px;
	}
	.pile :global(.add:hover) { border-color: var(--color-wax); color: var(--color-wax); }
	.tools { display: flex; flex-wrap: wrap; gap: 0 18px; align-items: center; font-size: 16px; }
	@media (max-width: 699px) { .pile { --rh: 120px; } .pile.small { --rh: 92px; } .pile.large { --rh: 170px; } }
</style>
