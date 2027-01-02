<script>
	/** A recording in the story. */
	import Words from './Words.svelte';
	/** @type {{ block: any }} */
	let { block } = $props();
</script>

<Words recording={block} key={block.r2Key} />
<div class="cap"><input aria-label="Caption" value={block.caption ?? ''} placeholder="Caption" oninput={(e) => (block.caption = e.currentTarget.value)} /></div>
