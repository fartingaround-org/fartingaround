<script>
	/** Say it: record from this computer's microphone, or pick a recording that already exists. */
	import { onDestroy, onMount } from 'svelte';
	import Icon from '#lib/components/desk/Icon.svelte';
	import Sheet from '#lib/components/desk/Sheet.svelte';
	import { clock } from '#lib/client/media-files.js';
	import FilePick from './FilePick.svelte';
	import { useEditor } from './editor.svelte.js';

	/** @type {{ at?: import('./editor.svelte.js').PhotoRef }} the photo it is about, if it is about one */
	let { at } = $props();
	const editor = useEditor();

	/** @type {'asking' | 'recording' | 'stopping' | 'no'} */
	let stage = $state('asking');
	let why = $state('');
	let ms = $state(0);
	const BARS = 54;
	/** How loud it has been, newest last. @type {number[]} */
	let loud = $state(Array(BARS).fill(0));

	/** @type {MediaStream | undefined} */ let mic;
	/** @type {MediaRecorder | undefined} */ let recorder;
	/** @type {AudioContext | undefined} */ let sound;
	/** @type {ReturnType<typeof setInterval> | undefined} */ let ticking;
	let gone = false;
	let keep = false;

	// MP4 first: every phone and browser plays it. Older Chrome and Firefox only make WebM or Ogg.
	const KINDS = ['audio/mp4', 'audio/webm;codecs=opus', 'audio/webm', 'audio/ogg;codecs=opus'];

	onMount(async () => {
		if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
			stage = 'no';
			why = 'This browser can’t record here. A recording you already have works too.';
			return;
		}
		try {
			mic = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } });
		} catch (e) {
			stage = 'no';
			const name = e instanceof DOMException ? e.name : '';
			why =
				name === 'NotAllowedError' ? 'The browser isn’t letting this page use the microphone. Allow it in the address bar, then open this again.'
				: name === 'NotFoundError' ? 'There’s no microphone here. A recording you already have works too.'
				: 'The microphone can’t be used right now. Another app may have it.';
			return;
		}
		if (gone) return letGo();
		start();
	});
	onDestroy(() => { gone = true; if (recorder?.state === 'recording') recorder.stop(); letGo(); });

	function letGo() {
		clearInterval(ticking);
		mic?.getTracks().forEach((t) => t.stop());
		if (sound && sound.state !== 'closed') sound.close();
		mic = undefined;
	}

	function start() {
		if (!mic) return;
		const mimeType = KINDS.find((k) => MediaRecorder.isTypeSupported(k));
		recorder = new MediaRecorder(mic, mimeType ? { mimeType } : undefined);
		/** @type {Blob[]} */
		const pieces = [];
		recorder.ondataavailable = (e) => { if (e.data.size) pieces.push(e.data); };
		const began = performance.now();
		recorder.onstop = () => {
			const length = Math.round(performance.now() - began);
			const type = recorder?.mimeType || mimeType || 'audio/webm';
			letGo();
			if (gone || !keep) return;
			use(new Blob(pieces, { type }), length);
		};
		recorder.onerror = () => { stage = 'no'; why = 'The recording stopped by itself.'; letGo(); };
		recorder.start(1000);
		stage = 'recording';

		sound = new AudioContext();
		const ear = sound.createAnalyser();
		ear.fftSize = 512;
		sound.createMediaStreamSource(mic).connect(ear);
		const now = new Uint8Array(ear.fftSize);
		ticking = setInterval(() => {
			ms = performance.now() - began;
			ear.getByteTimeDomainData(now);
			let sum = 0;
			for (const v of now) sum += (v - 128) ** 2;
			loud = [...loud.slice(1), Math.min(1, Math.sqrt(sum / now.length) / 38)];
		}, 90);
	}
	function finish() {
		keep = true;
		stage = 'stopping';
		recorder?.stop();
	}
	/** @param {Blob} blob @param {number} [length] */
	function use(blob, length) {
		if (at) {
			editor.addVoiceTo(at, blob, length);
			editor.open('photo', { at });
		} else {
			editor.close();
			editor.addVoice(blob, length);
		}
	}
	/** Closing the sheet doesn't throw a recording away; only "Never mind" does. */
	const put = () => (stage === 'recording' && ms > 2000 ? finish() : stage === 'stopping' ? undefined : back());
	const back = () => (at ? editor.open('photo', { at }) : editor.close());
</script>

{#snippet foot()}
	<button type="button" class="d-btn" onclick={back}>Never mind</button>
	{#if stage === 'no'}
		<FilePick class="d-btn go" accept="audio/*,.m4a,.mp3,.ogg,.opus,.wav,.webm" onfiles={(files) => use(files[0])}>Pick a recording</FilePick>
	{:else}
		<button type="button" class="d-btn go" data-first disabled={stage !== 'recording'} onclick={finish}><Icon n="stop" /> Stop and keep it</button>
	{/if}
{/snippet}

<Sheet title={at ? 'Say what this is' : stage === 'recording' ? 'Go on, I’m listening' : 'Say it'} onclose={put} {foot}>
	{#if stage === 'no'}
		<p role="alert">{why}</p>
	{:else}
		<div class="rec">
			<span class="clock" role="timer">{clock(ms)}</span>
			<span class="loud" aria-hidden="true">{#each loud as l}<i style:height="{6 + 94 * l}%"></i>{/each}</span>
			<p class="d-small" role="status">
				{stage === 'asking' ? 'Your browser is asking whether this page may use the microphone.'
				: editor.canListen ? 'The words arrive by themselves a little after you stop, and you can fix them.'
				: 'It goes in the story as your voice. You can type the words under it after.'}
			</p>
		</div>
		<FilePick class="d-link" accept="audio/*,.m4a,.mp3,.ogg,.opus,.wav,.webm" onfiles={(files) => use(files[0])}>Use a recording I already have</FilePick>
	{/if}
</Sheet>

<style>
	.rec { text-align: center; display: grid; gap: 16px; justify-items: center; padding: 8px 0 4px; }
	.clock { font: 400 40px/1 var(--font-mono); font-variant-numeric: tabular-nums; }
	.loud { width: 100%; height: 76px; display: flex; align-items: center; gap: 2px; }
	.loud i { flex: 1; min-width: 2px; background: var(--color-wax); border-radius: 1px; }
</style>
