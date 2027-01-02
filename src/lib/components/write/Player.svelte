<script>
	/** Plays a recording, lighting up each word as it is said when the words carry their times. */
	import Icon from '#lib/components/desk/Icon.svelte';
	import { clock } from '#lib/client/media-files.js';

	/** @type {{ src: string, recording: any }} */
	let { src, recording } = $props();
	/** @type {HTMLAudioElement | undefined} */
	let el = $state();
	let at = $state(0);
	let playing = $state(false);
	let length = $state(0);
	let broken = $state(false);
	const total = $derived(length || (recording.durationMs || 0) / 1000);
	const words = $derived(recording.words?.length ? recording.words : null);

	// The element only reports its place a few times a second, too coarse for single words.
	$effect(() => {
		if (!playing) return;
		let frame = requestAnimationFrame(function tick() {
			if (el) at = el.currentTime;
			frame = requestAnimationFrame(tick);
		});
		return () => cancelAnimationFrame(frame);
	});
</script>

<div class="play">
	<button type="button" aria-label={playing ? 'Pause' : 'Play the recording'} disabled={!src || broken} onclick={() => (playing ? el?.pause() : el?.play().catch(() => (broken = true)))}>
		<Icon n={playing ? 'pause' : 'play'} />
	</button>
	<input
		type="range" min="0" max={total || 1} step="0.05" value={at} aria-label="Where in the recording" aria-valuetext={clock(at * 1000)}
		style:--at="{total ? Math.min(100, (at / total) * 100) : 0}%"
		oninput={(e) => { at = Number(e.currentTarget.value); if (el) el.currentTime = at; }}
	/>
	<span class="d-fact">{at > 0 ? `${clock(at * 1000)} / ` : ''}{clock(total * 1000)}</span>
	<audio
		bind:this={el} {src} preload="metadata"
		onplay={() => (playing = true)} onpause={() => (playing = false)}
		onended={() => { playing = false; at = 0; }}
		onloadedmetadata={() => { if (el && Number.isFinite(el.duration)) length = el.duration; }}
		onerror={() => (broken = true)}
	></audio>
</div>
{#if broken}<p class="d-fact">This browser can’t play it here.</p>{/if}
{#if words}
	<p class="words" class:run={playing || at > 0}>{#each words as w}<span class:said={at >= w.e} class:now={at >= w.s && at < w.e}>{w.t}</span>{' '}{/each}</p>
{:else if recording.transcript}
	<p class="words">{recording.transcript}</p>
{/if}

<style>
	.play { display: flex; align-items: center; gap: 13px; }
	.play button { width: 50px; height: 50px; border: 0; border-radius: 50%; background: var(--color-ink); color: var(--color-paper); display: grid; place-items: center; flex: none; cursor: pointer; }
	.play button:hover:not(:disabled) { background: var(--color-wax); color: var(--on-wax); }
	.play button:disabled { opacity: 0.45; cursor: not-allowed; }
	input { flex: 1; min-width: 0; height: 30px; margin: 0; appearance: none; background: transparent; cursor: pointer; }
	input::-webkit-slider-runnable-track { height: 6px; border-radius: 3px; background: linear-gradient(to right, var(--color-wax) var(--at), var(--rule) var(--at)); }
	input::-moz-range-track { height: 6px; border-radius: 3px; background: linear-gradient(to right, var(--color-wax) var(--at), var(--rule) var(--at)); }
	input::-webkit-slider-thumb { appearance: none; width: 18px; height: 18px; margin-top: -6px; border-radius: 50%; background: var(--color-wax); }
	input::-moz-range-thumb { width: 18px; height: 18px; border: 0; border-radius: 50%; background: var(--color-wax); }
	input:focus-visible { outline: 3px solid var(--focus); outline-offset: 2px; border-radius: 4px; }
	.words { margin: 0; font-size: 18px; line-height: 1.62; color: var(--color-ink-soft); padding-top: 10px; white-space: pre-wrap; }
	.words.run span { color: var(--color-pencil); }
	.words.run span.said { color: var(--color-ink-soft); }
	.words.run span.now { color: var(--color-ink); -webkit-text-stroke: 0.6px currentColor; }
</style>
