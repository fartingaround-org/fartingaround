<script>
	/** The old phone drafts keep their own look, on a sheet of paper on the desk. */
	let { children } = $props();
</script>

<div class="sheet">{@render children?.()}</div>

<style>
	.sheet { margin: 18px 0 60px; padding: 24px clamp(16px, 3vw, 32px) 32px; background: var(--color-paper); border-radius: 5px; box-shadow: 0 26px 50px -28px rgba(0, 0, 0, 0.8); }
</style>
