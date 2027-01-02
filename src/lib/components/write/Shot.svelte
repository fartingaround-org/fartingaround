<script>
	/**
	 * A photo in the story, as a button: tap it to caption it. Until the file
	 * is up it is shown from this computer, with how far it has got.
	 */
	import Icon from '#lib/components/desk/Icon.svelte';
	import { imageUrl } from '#lib/image.js';
	import { useEditor } from './editor.svelte.js';

	/**
	 * @type {{ photo: any, aspect?: string, w?: number, onclick: () => void, label?: string }}
	 *   aspect: the frame it is cropped to, if any. w: how wide a copy to ask for.
	 */
	let { photo, aspect, w = 1200, onclick, label } = $props();
	const editor = useEditor();
	const job = $derived(editor.uploads.job(photo.pending));
	const local = $derived(job?.preview || editor.previews[photo.imageId] || '');
	const src = $derived(job ? job.preview : photo.imageId ? imageUrl(photo.imageId, { w, q: 82, ...(aspect ? { aspect } : {}) }) : '');
	/** A file this browser can't show (HEIC in Chrome). */
	let unseen = $state('');
	const cover = $derived(!!photo.imageId && editor.story.coverImageId === photo.imageId);
	const say = $derived(label ?? `${photo.caption || photo.alt || 'Photo'}. Open to caption it`);
</script>

<button type="button" class="shot" {onclick} aria-label={say} style:background-image={local && unseen !== local ? `url("${local}")` : null}>
	{#if src && unseen !== src}
		<img {src} alt="" draggable="false" decoding="async" onerror={() => (unseen = src)} />
	{:else}
		<span class="none"><Icon n="photo" s={30} />{#if !src}Choose a photo{/if}</span>
	{/if}
	{#if job?.state === 'failed'}
		<span class="up fail">Didn’t go up</span>
	{:else if job}
		<span class="up">
			{job.state === 'waiting' ? 'Waiting its turn' : 'Going up'}
			<span class="track"><span class="air" style:width="{Math.round(job.part * 100)}%"></span></span>
		</span>
	{/if}
	{#if cover}<span class="cover">Cover</span>{/if}
	{#if !job && (photo.audio || photo.caption || photo.coords)}
		<span class="marks">
			{#if photo.audio}<span><Icon n="voice" s={16} /></span>{/if}
			{#if photo.caption}<span><Icon n="words" s={16} /></span>{/if}
			{#if photo.coords}<span><Icon n="pin" s={16} /></span>{/if}
		</span>
	{/if}
</button>

<style>
	.shot {
		position: relative; display: block; width: 100%; height: 100%; padding: 0; border: 0; cursor: pointer;
		background: var(--color-paper-deep) center / cover; border-radius: 3px; overflow: hidden;
	}
	img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; }
	.none { position: absolute; inset: 0; display: grid; place-content: center; justify-items: center; gap: 6px; color: var(--color-pencil); font-size: 16px; }
	.up {
		position: absolute; inset: 0; padding: 9px; text-align: left;
		display: flex; flex-direction: column; justify-content: flex-end;
		background: rgba(20, 27, 39, 0.58); color: #fff; font: 600 14px/1.3 var(--font-mono);
	}
	.track { height: 6px; margin-top: 6px; background: rgba(255, 255, 255, 0.28); overflow: hidden; border-radius: 1px; }
	.track .air { display: block; height: 6px; }
	.fail { background: rgba(120, 25, 18, 0.82); }
	.marks { position: absolute; left: 6px; bottom: 6px; display: flex; gap: 4px; }
	.marks span { background: rgba(20, 27, 39, 0.78); color: #fff; border-radius: 4px; padding: 3px; display: grid; }
	.cover { position: absolute; left: 6px; top: 6px; background: #d9b96a; color: #1b1a16; font: 600 13px/1 var(--font-mono); padding: 5px 7px; border-radius: 3px; }
</style>
