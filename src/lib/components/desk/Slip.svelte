<script module>
	/**
	 * A slip at the bottom of the page that says what just happened, with one
	 * thing to press: nearly always Undo.
	 */
	const STAYS_MS = 20_000;
	export function createSlip() {
		let now = $state.raw(/** @type {{ say: string, act?: () => void, label: string } | null} */ (null));
		/** @type {ReturnType<typeof setTimeout> | undefined} */
		let timer;
		const soonGone = () => { clearTimeout(timer); timer = setTimeout(() => (now = null), STAYS_MS); };
		return {
			get now() { return now; },
			/** @param {string} say @param {() => void} [act] @param {string} [label] */
			show(say, act, label = 'Undo') { now = { say, act, label }; soonGone(); },
			hold: () => clearTimeout(timer),
			soonGone,
			close() { clearTimeout(timer); now = null; }
		};
	}
</script>

<script>
	import { onDestroy } from 'svelte';
	import Icon from './Icon.svelte';
	/** @type {{ slip: ReturnType<typeof createSlip>, raised?: boolean }} raised: there is a toolbar along the bottom */
	let { slip, raised = false } = $props();
	onDestroy(() => slip.close());
	function press() {
		const act = slip.now?.act; // closing forgets it
		slip.close();
		act?.();
	}
</script>

<!-- The region is always here, so what appears in it is announced. -->
<div class="region" class:raised role="status">
	{#if slip.now}
		{@const { say, act, label } = slip.now}
		<!-- svelte-ignore a11y_no_static_element_interactions -->
		<div class="slip" onpointerenter={slip.hold} onpointerleave={slip.soonGone} onfocusin={slip.hold} onfocusout={slip.soonGone}>
			<span>{say}</span>
			{#if act}<button type="button" class="act" onclick={press}>{label}</button>{/if}
			<button type="button" class="x" aria-label="Dismiss" onclick={slip.close}><Icon n="x" s={18} /></button>
		</div>
	{/if}
</div>

<style>
	.region { position: fixed; left: 0; right: 0; bottom: calc(22px + env(safe-area-inset-bottom)); z-index: 30; display: flex; justify-content: center; pointer-events: none; }
	.region.raised { bottom: calc(92px + env(safe-area-inset-bottom)); }
	.slip {
		pointer-events: auto; display: flex; align-items: center; gap: 6px; min-height: 52px; max-width: calc(100% - 28px); padding: 4px 6px 4px 18px;
		background: #111722; color: #f5efe1; border-radius: 9px; box-shadow: 0 16px 34px -10px rgba(0, 0, 0, 0.8); animation: in 0.2s;
	}
	button { min-height: 44px; border: 0; background: none; cursor: pointer; color: inherit; }
	.act { padding: 0 13px; font-weight: 600; color: #d9b96a; text-decoration: underline; text-underline-offset: 4px; }
	.x { width: 40px; display: grid; place-items: center; opacity: 0.75; }
	.x:hover { opacity: 1; }
	@keyframes in { from { opacity: 0; transform: translateY(8px); } }
	@media (max-width: 699px) { .slip { width: calc(100% - 28px); } .slip span { flex: 1; } }
	@media (prefers-reduced-motion: reduce) { .slip { animation: none; } }
</style>
