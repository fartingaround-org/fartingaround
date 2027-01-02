<script>
	/**
	 * The stamp on a story is who gets to see it: gold for everyone, pale blue
	 * for members, and only an outline while it has none (a draft). The picture
	 * is the site's own.
	 */
	import { page } from '$app/state';

	/**
	 * @type {{ kind: 'public' | 'private' | 'draft', w?: number, quiet?: boolean }}
	 *   quiet: the words beside it already say it, so screen readers skip it.
	 */
	let { kind, w = 64, quiet = false } = $props();
	const KINDS = {
		public: { paper: '#d9b96a', word: 'EVERYONE', say: 'everyone' },
		private: { paper: '#9fb4d6', word: 'MEMBERS', say: 'members' }
	};
	const id = $props.id();
	const h = $derived((w * 104) / 84);
	const picture = $derived(page.data.site?.picture || '/FartingAround.png');
	const label = $derived(kind === 'draft' ? 'No stamp yet: only you' : `Stamp: ${KINDS[kind].say}`);
</script>

<svg class:bare={kind === 'draft'} width={w} height={h} viewBox="0 0 84 104" role={quiet ? undefined : 'img'} aria-label={quiet ? undefined : label} aria-hidden={quiet ? 'true' : undefined}>
	{#if kind === 'draft'}
		<rect x="3" y="3" width="78" height="98" rx="2" fill="none" stroke="currentColor" stroke-width="2" stroke-dasharray="6 6" opacity=".6" />
	{:else}
		<defs>
			<!-- A rectangle with the perforations bitten out of its edge. -->
			<mask id="{id}-perf" maskUnits="userSpaceOnUse" x="0" y="0" width="84" height="104">
				<rect width="84" height="104" fill="#fff" />
				<rect width="84" height="104" fill="none" stroke="#000" stroke-width="6.4" stroke-linecap="round" stroke-dasharray="0 9.4" />
			</mask>
		</defs>
		<g mask="url(#{id}-perf)">
			<rect width="84" height="104" fill="#fbf7ec" />
			<rect x="8" y="8" width="68" height="88" fill={KINDS[kind].paper} />
			<image href={picture} x="14" y="11" width="56" height="67" preserveAspectRatio="xMidYMid meet" style="mix-blend-mode: multiply" />
			<text x="42" y="90" text-anchor="middle" font-family="JetBrains Mono, monospace" font-weight="600" font-size="9.5" letter-spacing=".8" fill="#1b1a16">{KINDS[kind].word}</text>
		</g>
	{/if}
</svg>

<style>
	svg { display: block; flex: none; }
</style>
