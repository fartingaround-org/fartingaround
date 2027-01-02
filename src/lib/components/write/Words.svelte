<script>
	/** A recording and its words: play it, fix what was heard wrong, or ask for the words. */
	import { tick } from 'svelte';
	import Grow from '#lib/components/desk/Grow.svelte';
	import Player from './Player.svelte';
	import { useEditor } from './editor.svelte.js';

	/** @type {{ recording: any, key: string, children?: import('svelte').Snippet }} recording: an audio block, or the voice on a photo */
	let { recording, key, children } = $props();
	const editor = useEditor();
	let fixing = $state(false);
	const job = $derived(editor.uploads.job(recording.pending));
	const src = $derived(job ? job.preview : key ? `/admin/api/media/${key}` : '');
	const hearing = $derived(editor.listening[key]);
	const canListen = $derived(editor.canListen && !job && /^audio\//.test(key));

	/** @type {HTMLElement | undefined} */
	let box = $state();
	async function turn() {
		fixing = !fixing;
		await tick();
		if (fixing) box?.querySelector('textarea')?.focus();
	}
	/** Fixed by hand, the words no longer match their times, so they stop lighting up. @param {string} v */
	function fix(v) {
		recording.transcript = v;
		if (recording.words) delete recording.words;
	}
</script>

<div class="voice" bind:this={box}>
	{#if fixing}
		<label class="d-field"><span>What’s said in it</span><Grow value={recording.transcript ?? ''} placeholder="Type it out" oninput={fix} /></label>
	{:else}
		<Player {src} {recording} />
	{/if}
	{#if job?.state === 'failed'}
		<p class="d-fact bad">It didn’t go up. {job.error}</p>
	{:else if job}
		<p class="d-fact" role="status">{job.state === 'waiting' ? 'Waiting its turn' : `Going up, ${Math.round(job.part * 100)}%`}</p>
	{:else if hearing === ''}
		<p class="d-fact" role="status">Getting the words…</p>
	{:else if hearing}
		<p class="d-fact bad">{hearing}</p>
	{/if}
	<div class="d-acts">
		{#if job?.state === 'failed'}<button type="button" class="d-link" onclick={() => editor.uploads.retry(job.id)}>Try again</button>{/if}
		<button type="button" class="d-link" onclick={turn}>{fixing ? 'That’s what it says' : recording.transcript ? 'Fix the words' : 'Type the words'}</button>
		{#if canListen && hearing !== '' && !fixing}
			<button type="button" class="d-link" onclick={() => editor.listen(key)}>{recording.transcript ? 'Listen to it again' : 'Get the words'}</button>
		{/if}
		{@render children?.()}
	</div>
</div>

<style>
	.voice { background: var(--color-paper-deep); border-radius: 6px; padding: 14px 16px 6px; }
	.voice :global(.d-field textarea) { background: var(--color-paper); }
	p { margin: 8px 0 0; }
</style>
