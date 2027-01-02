<script>
	/** The drawing in the logo, let off once: dashes that end in stars and hoops. */
	const RAYS = /** @type {[number, number, boolean][]} */ ([
		[-88, 170, true], [-76, 130, false], [-66, 200, true], [-56, 160, false], [-46, 215, true],
		[-36, 150, false], [-26, 205, true], [-15, 160, false], [-5, 190, true]
	]);
	/** @param {number} x @param {number} y @param {number} r */
	const star = (x, y, r) =>
		Array.from({ length: 10 }, (_, i) => {
			const a = (Math.PI * i) / 5 - 1.4;
			const q = i % 2 ? r * 0.45 : r;
			return `${(x + q * Math.cos(a)).toFixed(1)},${(y + q * Math.sin(a)).toFixed(1)}`;
		}).join(' ');
	const rays = RAYS.map(([angle, length, ends]) => {
		const t = (angle * Math.PI) / 180;
		/** @param {number} r */
		const at = (r) => `${(20 + r * Math.cos(t)).toFixed(1)} ${(200 + r * Math.sin(t)).toFixed(1)}`;
		return { path: `M${at(24)}L${at(length - 14)}`, x: 20 + length * Math.cos(t), y: 200 + length * Math.sin(t), ends };
	});
</script>

<svg viewBox="0 0 250 220" fill="none" stroke="currentColor" stroke-width="3.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
	{#each rays as ray}
		<g>
			<path d={ray.path} stroke-dasharray="11 9" />
			{#if ray.ends}<polygon points={star(ray.x, ray.y, 13)} />{:else}<circle cx={ray.x} cy={ray.y} r="8" />{/if}
		</g>
	{/each}
</svg>

<style>
	svg { display: block; width: 100%; overflow: visible; }
	g { transform-origin: 20px 200px; animation: shoot 0.7s 0.9s cubic-bezier(0.2, 0.8, 0.2, 1) both; }
	g:nth-child(2n) { animation-delay: 1s; }
	g:nth-child(3n) { animation-delay: 1.1s; }
	@keyframes shoot { from { transform: scale(0); opacity: 0; } }
	@media (prefers-reduced-motion: reduce) { g { animation: none; } }
</style>
