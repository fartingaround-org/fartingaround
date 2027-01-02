<script>
	/** A film in the story. */
	import { imageUrl } from '#lib/image.js';
	import { useEditor } from './editor.svelte.js';

	/** @type {{ block: any }} */
	let { block } = $props();
	const editor = useEditor();
	const job = $derived(editor.uploads.job(block.pending));
	const src = $derived(job ? job.preview : block.r2Key ? `/admin/api/media/${block.r2Key}` : undefined);
	const poster = $derived(block.posterImageId ? imageUrl(block.posterImageId, { w: 1200, q: 80 }) : undefined);
	let shape = $state('');
	let broken = $state('');
</script>

<div class="film" style:aspect-ratio={block.aspect || shape || '16/9'}>
	<!-- svelte-ignore a11y_media_has_caption -->
	<video
		{src} {poster} controls playsinline preload="metadata" aria-label={block.caption || 'Film'}
		onloadedmetadata={(e) => { const v = e.currentTarget; if (v.videoWidth) shape = `${v.videoWidth}/${v.videoHeight}`; }}
		onerror={() => (broken = src ?? '')}
	></video>
</div>
{#if job}
	<div class="sent" role="status">
		{#if job.state === 'failed'}
			<span class="d-fact bad">It didn’t go up. {job.error}</span>
			<button type="button" class="d-link" onclick={() => editor.uploads.retry(job.id)}>Try again</button>
		{:else}
			<span class="d-fact">{job.state === 'waiting' ? 'Waiting its turn' : `Going up, ${Math.round(job.part * 100)}%`}</span>
			<span class="track"><span class="air" style:width="{job.part * 100}%"></span></span>
		{/if}
	</div>
{:else if broken && broken === src}
	<p class="d-fact">This browser can’t play it. Readers on a phone or Mac most likely can.</p>
{/if}
<div class="cap"><input aria-label="Caption" value={block.caption ?? ''} placeholder="Caption" oninput={(e) => (block.caption = e.currentTarget.value)} /></div>

<style>
	.film { max-height: 80vh; max-width: 100%; margin: 0 auto; background: var(--color-paper-deep); border-radius: 3px; overflow: hidden; }
	video { display: block; width: 100%; height: 100%; object-fit: contain; }
	.sent { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 14px; padding-top: 8px; }
	.track { flex: 1 1 120px; height: 6px; background: var(--color-paper-deep); overflow: hidden; }
	.track .air { display: block; height: 6px; }
	p { margin: 8px 0 0; }
</style>
