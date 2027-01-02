<script module>
	/** One drawing per thing: 24 by 24, a single line. */
	const PATHS = {
		photo: 'M4 7h3.5L9 4.5h6L16.5 7H20v12.5H4zM12 16.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7z',
		voice: 'M12 3.5a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3zM5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3',
		film: 'M3.5 6.5h11v11h-11zM14.5 10.5l6-3.5v10l-6-3.5',
		words: 'M5 7V5h14v2M12 5v14M9 19h6',
		more: 'M12 5v14M5 12h14',
		order: 'M8 5v14M8 5L4.5 8.5M8 5l3.5 3.5M16 19V5M16 19l-3.5-3.5M16 19l3.5-3.5',
		back: 'M15 5l-7 7 7 7',
		x: 'M6 6l12 12M18 6L6 18',
		up: 'M12 19V5M6 11l6-6 6 6',
		down: 'M12 5v14M6 13l6 6 6-6',
		bin: 'M5 7h14M9.5 7V4.5h5V7M7 7l1 13h8l1-13',
		pin: 'M12 21s-6.5-5.8-6.5-10.5a6.5 6.5 0 0 1 13 0C18.5 15.2 12 21 12 21zM12 12.8a2.3 2.3 0 1 0 0-4.6 2.3 2.3 0 0 0 0 4.6z',
		date: 'M4 6h16v14H4zM4 10h16M8.5 3.5V8M15.5 3.5V8',
		cover: 'M4 5h16v14H4zM4 16l5-5 4 4 2.5-2.5L20 17',
		tag: 'M4 4h8l8 8-8 8-8-8zM8.5 8.5h.01',
		eye: 'M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z',
		desk: 'M3 9h18M5 9v11M19 9v11M9 9v4h6V9',
		talk: 'M4 5h16v11h-8l-4.5 4V16H4z',
		people: 'M9 11.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM2.5 20c.8-4 3.2-6 6.5-6s5.7 2 6.5 6M16 5a3.3 3.3 0 0 1 0 6.3M18 14.5c1.8.9 3 2.7 3.5 5.5',
		site: 'M4 20V9l8-5.5L20 9v11zM9.5 20v-6h5v6',
		quote: 'M5 13c0-4 1.5-6 4-7M5 13h4v5H5zM14 13c0-4 1.5-6 4-7M14 13h4v5h-4z',
		aside: 'M4 20l1-4.5L16.5 4 20 7.5 8.5 19zM14 6.5L17.5 10',
		head: 'M6 5v14M18 5v14M6 12h12',
		code: 'M8.5 7L3.5 12l5 5M15.5 7l5 5-5 5',
		mark: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM12 8v8M8 12h8',
		pair: 'M4 5h7v14H4zM13 5h7v14h-7z',
		play: 'M8 5l11 7-11 7z',
		stop: 'M7 7h10v10H7z',
		pause: 'M8 5v14M16 5v14',
		find: 'M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13zM15.5 15.5L20 20',
		grip: 'M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01',
		feed: 'M5 5a14 14 0 0 1 14 14M5 11a8 8 0 0 1 8 8M6 18.5h.01',
		warn: 'M12 4l9 16H3zM12 10v4.5M12 17.5h.01',
		tick: 'M5 12.5l4.5 4.5L19 7.5'
	};
	/** @typedef {keyof typeof PATHS} IconName */
</script>

<script>
	/** @type {{ n: IconName, s?: number }} */
	let { n, s = 22 } = $props();
</script>

<svg width={s} height={s} viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width={n === 'grip' ? 3 : 1.8} stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d={PATHS[n]} /></svg>

<style>
	svg { display: block; flex: none; }
</style>
