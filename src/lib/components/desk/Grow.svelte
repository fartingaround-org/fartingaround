<script>
	/** A text box that is always as tall as its words. */
	/**
	 * @type {{ value: string, oninput?: (value: string) => void } & Omit<import('svelte/elements').HTMLTextareaAttributes, 'value' | 'oninput'>}
	 */
	let { value, oninput, ...rest } = $props();
	/** @type {HTMLTextAreaElement | undefined} */
	let box = $state();

	function fit() {
		if (!box || globalThis.CSS?.supports?.('field-sizing', 'content')) return;
		box.style.height = 'auto';
		box.style.height = `${box.scrollHeight}px`;
	}
	$effect(() => {
		void value;
		fit();
	});
	// A narrower column, or the web font arriving, wraps the words differently.
	$effect(() => {
		if (!box) return;
		document.fonts?.ready.then(fit);
		let width = 0;
		const watch = new ResizeObserver(([entry]) => {
			if (!entry || entry.contentRect.width === width) return;
			width = entry.contentRect.width;
			fit();
		});
		watch.observe(box);
		return () => watch.disconnect();
	});
	export function focus() {
		box?.focus();
	}
</script>

<textarea rows="1" {...rest} {value} bind:this={box} oninput={(e) => oninput?.(e.currentTarget.value)}></textarea>

<style>
	textarea { resize: none; overflow: hidden; field-sizing: content; }
</style>
