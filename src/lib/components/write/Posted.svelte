<script>
	/** It's out: the stamp goes on, the postmark lands, and the logo's fireworks go off. */
	import { onMount } from 'svelte';
	import Fireworks from '#lib/components/desk/Fireworks.svelte';
	import Postmark from '#lib/components/desk/Postmark.svelte';
	import Stamp from '#lib/components/desk/Stamp.svelte';
	import { imageUrl } from '#lib/image.js';
	import { noteThumbId, storyLabel } from '#lib/story-label.js';

	/**
	 * @type {{
	 *   story: import('#lib/types.js').Story, to: 'public' | 'private', again: boolean, address: string,
	 *   left: number, failed: number, onretry: () => void, onback: () => void, onwrite: () => void
	 * }}
	 *   left: files it is still waiting for; while there are any it isn't out yet
	 */
	let { story, to, again, address, left, failed, onretry, onback, onwrite } = $props();
	const waiting = $derived(left > 0);
	const pic = $derived(noteThumbId(story));
	const label = $derived(storyLabel(story));
	const focus = $derived(story.coverImageId ? (story.coverFocus ?? { x: 0.5, y: 0.5 }) : { x: 0.5, y: 0.5 });
	let copied = $state('');
	/** @type {HTMLHeadingElement | undefined} */
	let head = $state();
	onMount(() => { scrollTo(0, 0); head?.focus({ preventScroll: true }); });

	async function copy() {
		const link = new URL(address, location.href).href;
		try {
			await navigator.clipboard.writeText(link);
			copied = 'Link copied.';
		} catch {
			copied = link; // no clipboard here: it can be selected by hand
		}
	}
</script>

<main class="done">
	<div class="mailed" class:plain={!pic}>
		<div class="face">
			{#if pic}<img src={imageUrl(pic, { w: 960, h: 640, fit: 'cover', q: 82, gravity: focus })} alt="" />{:else}<p>{label}</p>{/if}
		</div>
		<span class="st"><Stamp kind={to} w={84} /></span>
		{#if !waiting}
			<span class="pm"><Postmark w={92} date={story.date} /></span>
			<span class="fw"><Fireworks /></span>
		{/if}
	</div>
	<h1 tabindex="-1" bind:this={head}>{waiting ? 'Stamped, and in the bag.' : again ? 'The new one’s out.' : 'And it’s out.'}</h1>
	<p role="status">
		{#if failed}{failed === 1 ? 'One file' : `${failed} files`} didn’t go up, so it’s still here.
		{:else if waiting}{left === 1 ? 'One file is' : `${left} files are`} still going up. It posts itself the moment {left === 1 ? 'it lands' : 'they land'}. Keep this page open until then.
		{:else}“{label}” went to {to === 'public' ? 'everyone' : 'your members'}.{/if}
	</p>
	<div class="acts">
		{#if failed}<button type="button" class="d-btn main" onclick={onretry}>Try again</button>{/if}
		{#if waiting}
			<button type="button" class="d-btn" onclick={onwrite}>Back to writing</button>
		{:else}
			<a class="d-btn main" href={address}>See it</a>
			<button type="button" class="d-btn" onclick={copy}>Copy its link</button>
			<a class="d-btn" href="/admin">Back to the desk</a>
		{/if}
	</div>
	<button type="button" class="d-link" onclick={onback}>{waiting ? 'Don’t post it after all' : 'Hang on, take it back'}</button>
	<p class="d-fact" role="status">{copied}</p>
</main>

<style>
	.done { flex: 1; display: grid; align-content: center; justify-items: center; gap: 20px; padding: 24px 18px 50px; color: var(--cream); text-align: center; overflow: hidden; }
	h1 { font-family: var(--font-display); font-style: italic; font-weight: 500; font-size: clamp(38px, 7vw, 60px); line-height: 1; letter-spacing: -0.02em; outline: 0; }
	p { font-size: 18px; max-width: 32em; overflow-wrap: anywhere; }
	.mailed { position: relative; width: min(480px, 86vw); aspect-ratio: 3/2; margin: 172px 0 10px; transform: rotate(-2deg); }
	.face { position: absolute; inset: 0; background: var(--color-paper); color: var(--color-ink); border-radius: 5px; overflow: hidden; text-align: left; box-shadow: 0 34px 60px -26px #000; }
	.face img { width: 100%; height: 100%; object-fit: cover; }
	.face p { padding: 26px 130px 20px 26px; font-size: 21px; line-height: 1.4; }
	.st { position: absolute; right: 16px; top: 14px; animation: thunk 0.42s 0.12s cubic-bezier(0.2, 0.8, 0.2, 1) both; }
	.pm { position: absolute; right: 62px; top: 26px; color: #f5efe1; filter: drop-shadow(0 1px 2px rgba(0, 0, 0, 0.5)); animation: press 0.3s 0.62s cubic-bezier(0.2, 0.8, 0.2, 1) both; }
	.plain .pm { color: var(--color-ink-soft); filter: none; }
	.fw { position: absolute; right: -20px; bottom: calc(100% - 10px); width: min(250px, 60vw); color: #d9b96a; pointer-events: none; }
	.acts { display: flex; flex-wrap: wrap; justify-content: center; gap: 10px; }
	.done .d-btn { border-color: var(--desk-line); color: var(--cream); }
	.done .d-btn:hover { border-color: var(--cream); }
	.done .d-btn.main { background: var(--cream); color: var(--night); border-color: var(--cream); }
	.done .d-link, .done .d-fact { color: var(--cream-2); }
	@keyframes thunk { from { transform: scale(2.2) rotate(-12deg); opacity: 0; } }
	@keyframes press { from { transform: scale(1.5); opacity: 0; } }
	@media (prefers-reduced-motion: reduce) { .st, .pm { animation: none; } }
</style>
