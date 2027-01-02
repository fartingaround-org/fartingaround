<script>
	/** One photo: its caption, the words for someone who can't see it, and the rest of what can be said about it. */
	import Grow from '#lib/components/desk/Grow.svelte';
	import Sheet from '#lib/components/desk/Sheet.svelte';
	import LocationPicker from '#lib/components/admin/LocationPicker.svelte';
	import { imageUrl } from '#lib/image.js';
	import { ownFrame } from '#lib/client/media-files.js';
	import FilePick from './FilePick.svelte';
	import Words from './Words.svelte';
	import { useEditor } from './editor.svelte.js';

	/** @type {{ at: import('./editor.svelte.js').PhotoRef }} */
	let { at } = $props();
	const editor = useEditor();
	const block = $derived(editor.find(at.block));
	const p = $derived(editor.photo(at));
	const pile = $derived(typeof at.at === 'number' ? block?.photos : null);
	const i = $derived(typeof at.at === 'number' ? at.at : 0);
	const job = $derived(editor.uploads.job(p?.pending));
	const src = $derived(job ? job.preview : p?.imageId ? imageUrl(p.imageId, { w: 960, q: 82, fit: 'scale-down' }) : '');
	const isCover = $derived(!!p?.imageId && editor.story.coverImageId === p.imageId);
	let placing = $state(false);
	const inFile = $derived(Number.isFinite(p?.exif?.lat) && Number.isFinite(p?.exif?.lon) ? { lat: p.exif.lat, lon: p.exif.lon } : null);

	// The photo went away behind the sheet (taken out by an Undo).
	$effect(() => { if (!p) editor.close(); });

	/** @param {number} to */
	function turn(to) {
		placing = false;
		editor.open('photo', { at: { block: at.block, at: to } });
	}
	/** @param {number} to */
	function shift(to) {
		editor.movePhoto(at.block, i, to);
		turn(to);
	}
	function out() {
		editor.close();
		editor.removePhoto(at);
	}
	function takeVoiceOff() {
		const voice = p.audio;
		const id = p.imageId;
		delete p.audio;
		editor.undoableIn(at.block, 'Voice taken off', (now) => {
			const q = now.photos?.find((/** @type {any} */ x) => x.imageId === id);
			if (q && !q.audio) q.audio = voice;
		});
	}
	/** @param {string} iso */
	function when(iso) {
		const d = new Date(iso);
		return Number.isNaN(d.getTime()) ? '' : d.toLocaleString(undefined, { month: 'short', day: 'numeric', year: 'numeric', hour: 'numeric', minute: '2-digit' });
	}
	const FRAMES = [['2/3', 'Tall'], ['4/5', 'A little tall'], ['1/1', 'Square'], ['4/3', 'A little wide'], ['3/2', 'Wide'], ['16/9', 'Wider'], ['21/9', 'Cinema']];
	const own = $derived(ownFrame(p));
	const hasCaptionLine = $derived(at.at !== 'left' && at.at !== 'right');
</script>

{#snippet foot()}
	{#if pile}
		<button type="button" class="d-btn" disabled={i === 0} onclick={() => turn(i - 1)}>Previous</button>
		<button type="button" class="d-btn" disabled={i === pile.length - 1} onclick={() => turn(i + 1)}>Next</button>
	{/if}
	<button type="button" class="d-btn go" onclick={editor.close}>Done</button>
{/snippet}

{#if p}
	<Sheet title={pile ? `Photo ${i + 1} of ${pile.length}` : 'This photo'} onclose={editor.close} {foot}>
		{#if src}<img class="look" {src} alt={p.alt || ''} />{/if}
		{#if job?.state === 'failed'}
			<div class="d-nudge"><p>It didn’t go up. {job.error}</p><div class="d-acts">
				<button type="button" class="d-link" onclick={() => editor.uploads.retry(job.id)}>Try again</button>
				<button type="button" class="d-link" onclick={() => { const id = job.id; if (!p.imageId) editor.close(); editor.dropUpload(id); }}>Leave it out</button>
			</div></div>
		{/if}

		{#key `${at.block}:${at.at}`}
			<label class="d-field"><span>Caption</span><Grow value={p.caption ?? ''} placeholder="What people should know" oninput={(v) => (p.caption = v)} /></label>
			{#if pile}
				{#if p.audio}
					<Words recording={p.audio} key={p.audio.key ?? ''}>
						{#if p.audio.transcript && p.audio.transcript !== p.caption}<button type="button" class="d-link" onclick={() => (p.caption = p.audio.transcript)}>Use the words as the caption</button>{/if}
						<button type="button" class="d-link" onclick={takeVoiceOff}>Take the voice off</button>
					</Words>
				{:else}
					<button type="button" class="d-btn wide" onclick={() => editor.open('voice', { at })}>Say it instead</button>
				{/if}
			{/if}
			<label class="d-field"><span>For someone who can’t see it</span><Grow value={p.alt ?? ''} placeholder="A brown dog, ears flat in the wind" oninput={(v) => (p.alt = v)} /></label>
			{#if pile}
				<label class="d-field"><span>Start a new part of the pile here</span>
					<input value={p.section ?? ''} placeholder="The way back" oninput={(e) => (p.section = e.currentTarget.value || undefined)} />
					<small>Readers get a heading, and a link to jump to it.</small></label>
			{/if}
			{#if at.at === undefined}
				<div class="two">
					<label class="d-field"><span>Frame</span>
						<select value={p.aspect ?? '4/5'} onchange={(e) => (p.aspect = e.currentTarget.value)}>
							{#if own && !FRAMES.some(([f]) => f === own)}<option value={own}>Its own shape</option>{/if}
							{#if p.aspect && p.aspect !== own && !FRAMES.some(([f]) => f === p.aspect)}<option value={p.aspect}>As it is</option>{/if}
							{#each FRAMES as [f, name]}<option value={f}>{name}{own === f ? ', its own shape' : ''}</option>{/each}
						</select></label>
					<label class="d-field"><span>How big</span>
						<select value={p.size ?? 'inline'} onchange={(e) => (p.size = e.currentTarget.value)}>
							<option value="inline">As wide as the words</option><option value="wide">Wider</option><option value="full">Edge to edge</option>
						</select></label>
				</div>
			{:else if !pile}
				<label class="d-field"><span>Frame for both</span>
					<select value={block.aspect ?? '4/5'} onchange={(e) => (block.aspect = e.currentTarget.value)}>
						<option value="4/5">A little tall</option><option value="1/1">Square</option><option value="3/2">Wide</option>
					</select></label>
			{/if}
		{/key}

		<div class="d-acts">
			{#if isCover}<span class="d-fact line">This is the cover</span>
			{:else if p.imageId}<button type="button" class="d-link" onclick={() => { editor.story.coverImageId = p.imageId; editor.story.coverFocus = { x: 0.5, y: 0.5 }; }}>Make it the cover</button>{/if}
			{#if pile && i > 0}<button type="button" class="d-link" onclick={() => shift(i - 1)}>Move earlier</button>{/if}
			{#if pile && i < pile.length - 1}<button type="button" class="d-link" onclick={() => shift(i + 1)}>Move later</button>{/if}
			<FilePick class="d-link" accept="image/*" onfiles={(files) => editor.replacePhoto(at, files)}>Swap it for another</FilePick>
			<button type="button" class="d-link" onclick={out}>Take it out</button>
		</div>

		{#if p.takenAt || p.exif?.takenAt || inFile || pile}
			<div class="where">
				<p class="d-small">
					{#if p.takenAt || p.exif?.takenAt}Taken {when(p.takenAt || p.exif.takenAt)}.{/if}
					{#if pile && p.coords}It has a pin on the pile’s map.{:else if inFile}The file says where, and only you can see that.{/if}
				</p>
				{#if pile}
					<div class="d-acts">
						{#if p.coords}
							<button type="button" class="d-link" onclick={() => (p.coords = undefined)}>Take the pin off</button>
						{:else if inFile}
							<button type="button" class="d-link" onclick={() => { p.coords = { ...inFile }; if ((block.map ?? 'none') === 'none') block.map = 'pins'; }}>Show where it was taken</button>
						{/if}
						<button type="button" class="d-link" aria-expanded={placing} onclick={() => (placing = !placing)}>{placing ? 'Put the map away' : p.coords ? 'Move the pin' : 'Put a pin by hand'}</button>
					</div>
					{#if placing}
						{#key i}<LocationPicker value={p.coords} hint={inFile ?? pile.find((/** @type {any} */ x) => x.coords)?.coords} onChange={(c) => { p.coords = c; if (c && (block.map ?? 'none') === 'none') block.map = 'pins'; }} />{/key}
					{/if}
				{/if}
			</div>
		{/if}
	</Sheet>
{/if}

<style>
	.look { display: block; max-width: 100%; max-height: 270px; margin: 0 auto 6px; border-radius: 3px; }
	.two { display: grid; grid-template-columns: 1fr 1fr; gap: 0 14px; }
	.line { min-height: 44px; display: inline-flex; align-items: center; }
	.where { border-top: 1px solid var(--rule); margin-top: 8px; padding-top: 8px; }
	.where:not(:has(p:not(:empty))) { padding-top: 0; }
</style>
