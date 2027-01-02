<script>
	/** The story as a short list, to put it in order: drag a row, or use the arrows. */
	import Icon from '#lib/components/desk/Icon.svelte';
	import { imageUrl } from '#lib/image.js';
	import { NAMES, useEditor } from './editor.svelte.js';

	const editor = useEditor();
	const ROW = 76; // a row and the space under it
	/** @type {{ i: number, y: number, dy: number, to: number } | null} */
	let held = $state(null);
	const ICONS = /** @type {Record<string, import('#lib/components/desk/Icon.svelte').IconName>} */ ({
		audio: 'voice', video: 'film', heading: 'head', pull: 'quote', aside: 'aside', code: 'code', divider: 'mark', photo: 'photo', dump: 'photo', diptych: 'pair', gallery: 'photo'
	});

	/** @param {PointerEvent & { currentTarget: HTMLElement }} e @param {number} i */
	function lift(e, i) {
		e.preventDefault();
		e.currentTarget.setPointerCapture?.(e.pointerId);
		held = { i, y: e.clientY + scrollY, dy: 0, to: i };
	}
	/** @param {PointerEvent} e */
	function carry(e) {
		if (!held) return;
		const dy = e.clientY + scrollY - held.y;
		held = { ...held, dy, to: Math.max(0, Math.min(editor.story.blocks.length - 1, held.i + Math.round(dy / ROW))) };
		// A long story is taller than the screen: near an edge, bring more of it in.
		if (e.clientY < 110) scrollBy(0, -12);
		else if (e.clientY > innerHeight - 60) scrollBy(0, 12);
	}
	function put() {
		if (held) editor.move(held.i, held.to);
		held = null;
	}
	/** @param {any} b */
	function picture(b) {
		const p = b.type === 'photo' ? b : b.type === 'dump' ? b.photos[0] : b.type === 'diptych' ? b.left : b.type === 'video' ? { imageId: b.posterImageId } : null;
		if (!p) return '';
		return editor.uploads.job(p.pending)?.preview || (p.imageId ? imageUrl(p.imageId, { w: 120, h: 120, fit: 'cover', q: 75 }) : '');
	}
	/** @param {any} b */
	function say(b) {
		if (b.type === 'dump') return `${b.photos.length} ${b.photos.length === 1 ? 'photo' : 'photos'}${b.caption ? `. ${b.caption}` : ''}`;
		return b.body || b.transcript || b.caption || b.alt || [b.place, b.date].filter(Boolean).join(', ') || ({ photo: 'No caption', diptych: 'No caption', divider: 'A break between two places' }[/** @type {string} */ (b.type)] ?? 'Nothing in it yet');
	}
	/** @param {number} i */
	function shifted(i) {
		if (!held) return '';
		if (held.i === i) return `translateY(${held.dy}px)`;
		if (i > held.i && i <= held.to) return `translateY(${-ROW}px)`;
		if (i < held.i && i >= held.to) return `translateY(${ROW}px)`;
		return '';
	}
</script>

<ol aria-label="Order of the story">
	{#each editor.story.blocks as b, i (b.id)}
		{@const pic = picture(b)}
		{@const name = NAMES[b.type] ?? b.type}
		<li class:held={held?.i === i} class:still={!held} style:transform={shifted(i)}>
			<!-- svelte-ignore a11y_no_static_element_interactions -->
			<span class="grip" onpointerdown={(e) => lift(e, i)} onpointermove={carry} onpointerup={put} onpointercancel={() => (held = null)}><Icon n="grip" /></span>
			<span class="thumb">{#if pic}<img src={pic} alt="" draggable="false" />{:else}<Icon n={ICONS[b.type] ?? 'words'} />{/if}</span>
			<span class="what"><b>{name}</b><span class="d-fact">{say(b)}</span></span>
			<button type="button" class="d-icon" disabled={i === 0} aria-label={`Move ${name} up`} onclick={() => editor.move(i, i - 1)}><Icon n="up" s={20} /></button>
			<button type="button" class="d-icon" disabled={i === editor.story.blocks.length - 1} aria-label={`Move ${name} down`} onclick={() => editor.move(i, i + 1)}><Icon n="down" s={20} /></button>
		</li>
	{/each}
</ol>

<style>
	ol { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: minmax(0, 1fr); gap: 8px; position: relative; }
	li {
		display: flex; align-items: center; gap: 10px; height: 68px; padding-right: 6px;
		background: var(--color-paper-deep); border-radius: 7px; user-select: none; -webkit-user-select: none;
		transition: transform 0.18s cubic-bezier(0.2, 0.8, 0.2, 1);
	}
	/* Dropped, the list is already in its new order: nothing should slide back. */
	li.still { transition: none; }
	li.held { background: #d9b96a; color: #1b1a16; --color-pencil: #3c382e; --color-ink-soft: #1b1a16; position: relative; z-index: 3; box-shadow: 0 14px 26px -12px rgba(0, 0, 0, 0.6); transition: none; }
	.grip { width: 44px; height: 68px; flex: none; display: grid; place-items: center; cursor: grab; color: var(--color-pencil); touch-action: none; }
	.held .grip { cursor: grabbing; }
	.thumb { width: 52px; height: 52px; flex: none; border-radius: 3px; overflow: hidden; background: var(--color-paper); display: grid; place-items: center; color: var(--color-wax); }
	.thumb img { width: 100%; height: 100%; object-fit: cover; }
	.what { flex: 1; min-width: 0; overflow: hidden; }
	.what > * { display: block; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
	@media (prefers-reduced-motion: reduce) { li { transition: none; } }
</style>
