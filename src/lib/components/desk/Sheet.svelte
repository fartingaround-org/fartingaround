<script>
	/**
	 * A card pulled up over the desk: from the bottom edge on a phone, in the
	 * middle on anything wider. It is a real dialog, so the page behind it is
	 * out of reach, Escape closes it, and focus goes back where it was.
	 *
	 * Mount it to open it; it calls `onclose` when it should go away.
	 */
	import { onMount } from 'svelte';
	import Icon from './Icon.svelte';

	/**
	 * @type {{
	 *   title: string, big?: boolean, onclose: () => void,
	 *   children: import('svelte').Snippet, foot?: import('svelte').Snippet
	 * }}
	 * Mark the element that should have the focus first with `data-first`.
	 */
	let { title, big = false, onclose, children, foot } = $props();
	/** @type {HTMLDialogElement | undefined} */
	let dialog = $state();
	const id = $props.id();

	onMount(() => {
		const from = /** @type {HTMLElement | null} */ (document.activeElement);
		dialog?.showModal();
		const first = /** @type {HTMLElement | null | undefined} */ (dialog?.querySelector('[data-first]'));
		(first ?? dialog)?.focus({ preventScroll: true });
		return () => {
			if (from?.isConnected && from !== document.body) from.focus({ preventScroll: true });
		};
	});
</script>

<!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_noninteractive_element_interactions -->
<dialog
	bind:this={dialog}
	class="sheet"
	class:big
	aria-labelledby="{id}-title"
	tabindex="-1"
	oncancel={(e) => { if (e.target !== dialog) return; e.preventDefault(); onclose(); }}
	onpointerdown={(e) => { if (e.target === dialog) onclose(); }}
>
	<div class="card">
		<header>
			<h2 id="{id}-title">{title}</h2>
			<button type="button" class="d-icon" aria-label="Close" onclick={onclose}><Icon n="x" /></button>
		</header>
		<div class="in">{@render children()}</div>
		{#if foot}<footer>{@render foot()}</footer>{/if}
	</div>
</dialog>

<style>
	dialog:focus-visible { outline: none; }
	dialog {
		position: fixed; inset: auto 0 0 0; margin: 0 auto;
		width: 100%; max-width: 100%; max-height: 92dvh; padding: 0; border: 0;
		background: var(--color-paper); color: var(--color-ink);
		border-radius: 16px 16px 0 0; overflow: hidden; outline: 0;
		animation: rise 0.28s cubic-bezier(0.2, 0.8, 0.2, 1);
	}
	dialog::backdrop { background: rgba(10, 14, 22, 0.62); animation: fade 0.18s; }
	.card { display: flex; flex-direction: column; max-height: 92dvh; }
	header { flex: none; display: flex; align-items: center; gap: 10px; padding: 14px 8px 8px 20px; }
	h2 { flex: 1; margin: 0; font-family: var(--font-display); font-style: italic; font-weight: 500; font-size: 27px; line-height: 1.1; letter-spacing: -0.015em; }
	.in { overflow-y: auto; overscroll-behavior: contain; padding: 4px 20px 20px; flex: 1; min-height: 0; }
	footer {
		flex: none; display: flex; flex-wrap: wrap; gap: 10px; align-items: center;
		padding: 12px 20px calc(14px + env(safe-area-inset-bottom)); border-top: 1px solid var(--rule);
	}
	footer > :global(.d-btn.go) { flex: 1; }
	@media (min-width: 700px) {
		dialog { inset: 0; margin: auto; width: min(560px, calc(100vw - 40px)); height: fit-content; max-height: calc(100dvh - 40px); border-radius: 12px; }
		dialog.big { width: min(760px, calc(100vw - 40px)); }
		.card { max-height: calc(100dvh - 40px); }
	}
	@keyframes fade { from { opacity: 0; } }
	@keyframes rise { from { transform: translateY(40px); opacity: 0; } }
	@media (prefers-reduced-motion: reduce) { dialog, dialog::backdrop { animation: none; } }
</style>
