<script>
	/** The mark that lands on a stamp when a story is posted: the site's name and the day. */
	import { page } from '$app/state';

	/** @type {{ date: string, w?: number }} date: yyyy-mm-dd */
	let { date, w = 120 } = $props();
	const id = $props.id();
	const name = $derived(String(page.data.site?.name ?? '').toUpperCase().slice(0, 22));
	const day = $derived.by(() => {
		const d = new Date(`${date}T12:00:00Z`);
		if (Number.isNaN(d.getTime())) return ['', ''];
		return [d.toLocaleDateString('en-US', { month: 'short', day: 'numeric', timeZone: 'UTC' }).toUpperCase(), String(d.getUTCFullYear())];
	});
</script>

<svg width={w * 1.75} height={w} viewBox="0 0 210 120" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
	<path id="{id}-arc" d="M20 60a40 40 0 1 1 80 0" stroke="none" />
	<circle cx="60" cy="60" r="54" />
	<circle cx="60" cy="60" r="33" />
	<text font-size="11" letter-spacing="1"><textPath href="#{id}-arc" startOffset="50%" text-anchor="middle">{name}</textPath></text>
	<text x="60" y="57" text-anchor="middle" font-size="12">{day[0]}</text>
	<text x="60" y="73" text-anchor="middle" font-size="12">{day[1]}</text>
	{#each [34, 48, 62, 76, 90] as y}<path d="M118 {y}q11-8 22 0t22 0 22 0 22 0" />{/each}
</svg>

<style>
	svg { display: block; }
	text { font-family: var(--font-mono); font-weight: 600; fill: currentColor; stroke: none; }
</style>
