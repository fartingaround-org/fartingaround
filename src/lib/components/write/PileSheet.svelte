<script>
	/** How a pile of photos is laid out, and its map. */
	import Sheet from '#lib/components/desk/Sheet.svelte';
	import { useEditor } from './editor.svelte.js';

	/** @type {{ block: string }} */
	let { block: id } = $props();
	const editor = useEditor();
	const block = $derived(editor.find(id));
	/** @param {any} p */
	const knows = (p) => Number.isFinite(p.exif?.lat) && Number.isFinite(p.exif?.lon);
	const can = $derived((block?.photos ?? []).filter((/** @type {any} */ p) => knows(p) && !p.coords).length);
	const placed = $derived((block?.photos ?? []).filter((/** @type {any} */ p) => p.coords).length);
	$effect(() => { if (!block) editor.close(); });

	function pinAll() {
		for (const p of block.photos) if (knows(p) && !p.coords) p.coords = { lat: p.exif.lat, lon: p.exif.lon };
		if ((block.map ?? 'none') === 'none') block.map = 'pins';
	}
	function unpinAll() {
		const had = new Map(block.photos.filter((/** @type {any} */ p) => p.coords).map((/** @type {any} */ p) => [p.imageId, p.coords]));
		for (const p of block.photos) p.coords = undefined;
		editor.undoableIn(id, `${had.size} ${had.size === 1 ? 'pin' : 'pins'} taken off`, (now) => {
			for (const p of now.photos) if (!p.coords && had.has(p.imageId)) p.coords = had.get(p.imageId);
		});
	}
</script>

{#snippet foot()}<button type="button" class="d-btn go" onclick={editor.close}>Done</button>{/snippet}

{#if block}
	<Sheet title="This pile" onclose={editor.close} {foot}>
		<label class="d-field"><span>How big are the photos?</span>
			<select value={block.rowSize ?? 'm'} onchange={(e) => (block.rowSize = e.currentTarget.value)}>
				<option value="s">Small, more to a row</option><option value="m">Middling</option><option value="l">Large</option>
			</select></label>
		<label class="d-field"><span>How wide is the pile?</span>
			<select value={block.size ?? 'wide'} onchange={(e) => (block.size = e.currentTarget.value)}>
				<option value="wide">Wide</option><option value="full">Edge to edge</option>
			</select></label>
		<label class="d-field"><span>In a slideshow, each one stays for</span>
			<select value={String(block.slideshowSeconds ?? 5)} onchange={(e) => (block.slideshowSeconds = Number(e.currentTarget.value))}>
				{#each [3, 5, 8, 12] as s}<option value={String(s)}>{s} seconds</option>{/each}
			</select></label>
		<label class="d-field"><span>A map under it</span>
			<select value={block.map ?? 'none'} onchange={(e) => (block.map = e.currentTarget.value)}>
				<option value="none">No map</option><option value="pins">A pin for each photo with a place</option><option value="path">Pins, joined in the order they were taken</option>
			</select>
			<small>{placed ? `${placed} of ${block.photos.length} photos ${placed === 1 ? 'has' : 'have'} a pin. Each pin is on the exact spot.` : 'No photo has a pin yet, so there is nothing to draw.'}</small></label>
		<div class="d-acts">
			{#if can}<button type="button" class="d-link" onclick={pinAll}>Use the places in {can} {can === 1 ? 'photo' : 'photos'}</button>{/if}
			{#if placed}<button type="button" class="d-link" onclick={unpinAll}>Take every pin off</button>{/if}
		</div>
	</Sheet>
{/if}
