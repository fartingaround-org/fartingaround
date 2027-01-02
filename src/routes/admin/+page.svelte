<script>
	import { onDestroy, untrack } from 'svelte';
	import { enhance } from '$app/forms';
	import { goto } from '$app/navigation';
	import { page } from '$app/state';
	import Grow from '#lib/components/desk/Grow.svelte';
	import Icon from '#lib/components/desk/Icon.svelte';
	import Stamp from '#lib/components/desk/Stamp.svelte';
	import { leaveStart } from '#lib/client/start.js';
	import { formatDateShort } from '#lib/format.js';
	import { imageUrl } from '#lib/image.js';
	import FilePick from '#lib/components/write/FilePick.svelte';

	/** @type {{ data: import('./$types').PageData }} */
	let { data } = $props();

	// ── Starting one ─────────────────────────────────────────────────────────
	let words = $state('');
	let over = $state(false);
	let starting = $state(false);
	let problem = $state('');
	/** @type {HTMLFormElement | undefined} */
	let form = $state();
	/** What goes along to the writing page. @type {import('#lib/client/start.js').Start} */
	let start = {};

	/** @param {import('#lib/client/start.js').Start} [along] */
	function begin(along = {}) {
		if (starting) return;
		start = along;
		form?.requestSubmit();
	}
	function today() {
		const d = new Date();
		return [d.getFullYear(), String(d.getMonth() + 1).padStart(2, '0'), String(d.getDate()).padStart(2, '0')].join('-');
	}
	const hasFiles = (/** @type {DragEvent} */ e) => !!e.dataTransfer?.types.includes('Files');

	// ── Finding one ──────────────────────────────────────────────────────────
	// What is looked for lives in the address, so it survives the trip into a story and back.
	const shows = /** @type {const} */ ([['all', 'All'], ['public', 'Everyone'], ['private', 'Members']]);
	const show = $derived(shows.find(([k]) => k === page.url.searchParams.get('show'))?.[0] ?? 'all');
	let q = $state(untrack(() => data.q));
	/** @type {ReturnType<typeof setTimeout> | undefined} */
	let soon;
	/** @param {string} to @param {string} find */
	const where = (to, find) => {
		const p = new URLSearchParams();
		if (to !== 'all') p.set('show', to);
		if (find.trim()) p.set('q', find.trim());
		return `/admin${String(p) && `?${p}`}`;
	};
	function look() {
		clearTimeout(soon);
		soon = setTimeout(() => goto(where(show, q), { replace: true, reset: false }), 200);
	}
	onDestroy(() => clearTimeout(soon));
	const out = $derived(show === 'all' ? data.out : data.out.filter((s) => s.kind === show));
	const PAGE = 30;
	let many = $state(PAGE);
	const nobody = $derived(!data.any);

	/** @param {string} iso */
	function ago(iso) {
		const mins = Math.round((Date.now() - Date.parse(iso)) / 60_000);
		if (!Number.isFinite(mins)) return '';
		if (mins < 1) return 'just now';
		if (mins < 60) return `${mins} ${mins === 1 ? 'minute' : 'minutes'} ago`;
		const hours = Math.round(mins / 60);
		if (hours < 24) return `${hours} ${hours === 1 ? 'hour' : 'hours'} ago`;
		const days = Math.round(hours / 24);
		return days === 1 ? 'yesterday' : days < 14 ? `${days} days ago` : `on ${formatDateShort(iso)}`;
	}
</script>

<svelte:head><title>Your desk · {page.data.site.name}</title></svelte:head>

<div class="desk">
	<h1 class="d-title">What’s the story?</h1>

	<form
		method="POST" action="?/create" bind:this={form} class="start" class:over aria-label="Start a story"
		use:enhance={({ formData }) => {
			starting = true;
			problem = '';
			formData.set('date', today());
			const along = start;
			start = {};
			return async ({ result }) => {
				if (result.type === 'redirect') {
					leaveStart(result.location.split('/').pop() ?? '', along);
					await goto(result.location);
				} else problem = 'The server can’t be reached, so there’s no card yet. What you typed is still here.';
				starting = false;
			};
		}}
		ondragover={(e) => { if (hasFiles(e)) { e.preventDefault(); over = true; } }}
		ondragleave={(e) => { if (!e.currentTarget.contains(/** @type {Node | null} */ (e.relatedTarget))) over = false; }}
		ondrop={(e) => { over = false; if (!hasFiles(e)) return; e.preventDefault(); const files = [...(e.dataTransfer?.files ?? [])]; if (files.length) begin({ files }); }}
	>
		<div class="msg">
			<Grow
				name="words" aria-label="Start writing" value={words} placeholder={over ? 'Let go, and it’s a story' : 'Start anywhere. A line, or a thing you saw.'}
				oninput={(v) => (words = v)}
				onkeydown={(e) => { if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) { e.preventDefault(); begin(); } }}
			/>
			<div>
				<button class="d-btn go" disabled={starting}>{words.trim() ? 'Keep going' : 'Take a blank card'}</button>
				{#if problem}<p class="d-small bad" role="alert">{problem}</p>{/if}
			</div>
		</div>
		<div class="to">
			<span class="spot"><Stamp kind="draft" w={58} quiet /></span>
			<FilePick class="line" accept="image/*" multiple onfiles={(files) => begin({ files })}><Icon n="photo" />Photos</FilePick>
			<button type="button" class="line" onclick={() => begin({ open: 'voice' })}><Icon n="voice" />Voice</button>
			<FilePick class="line" accept="video/*,.mp4,.m4v,.mov,.webm" onfiles={(files) => begin({ files })}><Icon n="film" />Film</FilePick>
		</div>
	</form>

	{#if page.data.newComments || data.oldDrafts}
		<div class="waiting">
			{#if page.data.newComments}<a href="/admin/comments"><Icon n="talk" />{page.data.newComments} new {page.data.newComments === 1 ? 'comment' : 'comments'}</a>{/if}
			{#if data.oldDrafts}<a href="/admin/drafts"><Icon n="warn" />{data.oldDrafts} old phone {data.oldDrafts === 1 ? 'draft' : 'drafts'} still waiting</a>{/if}
		</div>
	{/if}

	{#if nobody}
		<div class="first"><Stamp kind="public" w={92} quiet /><div><p>Nothing here yet, which is fine. The first one can be a photo of lunch.</p><a class="d-link" href="/admin/settings">Name your site and pick its stamp first</a></div></div>
	{/if}

	{#if data.drafts.length}
		<div class="sec"><h2>Still on your desk</h2></div>
		<ul class="loose">
			{#each data.drafts as s, i (s.slug)}
				<li><a class="sheetlet" style:--r="{[-0.9, 0.7, -0.4, 1][i % 4]}deg" href="/admin/{s.slug}">
					{#if s.photos.length}<span class="fan">{#each s.photos as id (id)}<img src={imageUrl(id, { w: 160, h: 190, fit: 'cover', q: 75 })} alt="" loading="lazy" />{/each}</span>{/if}
					<span class="t"><span class="ttl" class:note={!s.titled}>{s.label}</span><span class="d-fact">You left off {ago(s.updatedAt)}</span></span>
				</a></li>
			{/each}
		</ul>
	{/if}

	{#if data.out.length || data.q || show !== 'all'}
		<div class="sec">
			<h2>Out in the world</h2>
			<nav class="d-chips" aria-label="Show">
				{#each shows as [k, name]}<a class="d-chip" href={where(k, q)} aria-current={show === k ? 'true' : undefined} data-sveltekit-reset="off">{name}</a>{/each}
			</nav>
			<form class="find" role="search" action="/admin" onsubmit={(e) => { e.preventDefault(); look(); }}>
				<Icon n="find" s={20} />
				{#if show !== 'all'}<input type="hidden" name="show" value={show} />{/if}
				<input type="search" name="q" placeholder="Find a story" aria-label="Find a story" value={q} oninput={(e) => { q = e.currentTarget.value; look(); }} />
			</form>
		</div>
		<ul class="posted">
			{#each out.slice(0, many) as s (s.slug)}
				{@const pic = s.cover || s.photos[0]}
				<li><a class="card" href="/admin/{s.slug}">
					<span class="pic">{#if pic}<img src={imageUrl(pic, { w: 640, h: 427, fit: 'cover', q: 80, ...(s.cover && s.focus ? { gravity: s.focus } : {}) })} alt="" loading="lazy" />{:else}<span class="say">{s.label}</span>{/if}</span>
					<span class="st"><Stamp kind={s.kind} w={46} /></span>
					{#if s.titled || pic}<span class="ttl">{s.label}</span>{/if}
					<span class="d-fact">{formatDateShort(s.date)}{s.location ? ` · ${s.location}` : ''}{s.comments ? ` · ${s.comments} ${s.comments === 1 ? 'comment' : 'comments'}` : ''}</span>
				</a></li>
			{/each}
		</ul>
		{#if out.length > many}<p class="rest"><button type="button" class="d-chip" onclick={() => (many += PAGE)}>Show {Math.min(PAGE, out.length - many)} more</button></p>{/if}
		{#if !out.length}<p class="d-none" role="status">{data.q ? 'Nothing out there matches.' : 'Nothing with that stamp yet.'} <a href="/admin" onclick={() => (q = '')}>Show them all</a></p>{/if}
	{/if}
</div>

<style>
	.desk { padding-bottom: 40px; }
	h1 { font-size: clamp(38px, 6vw, 64px); letter-spacing: -0.025em; padding: clamp(10px, 2.6vw, 30px) 0 18px; }
	.start {
		display: grid; grid-template-columns: 1.35fr 1fr; background: var(--color-paper); border-radius: 5px;
		box-shadow: 0 22px 40px -22px rgba(0, 0, 0, 0.75); transition: transform 0.25s cubic-bezier(0.2, 0.8, 0.2, 1);
	}
	.start.over { transform: rotate(-0.6deg) scale(1.008); outline: 3px dashed #d9b96a; outline-offset: 6px; }
	.msg { padding: 24px 26px 20px; display: flex; flex-direction: column; gap: 14px; min-height: 252px; }
	.msg > div { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 16px; }
	.msg :global(textarea) { flex: 1; width: 100%; min-height: 96px; padding: 0; border: 0; outline: 0; background: transparent; font-size: 22px; line-height: 1.4; }
	.to { position: relative; margin: 22px 0; padding: 0 26px; border-left: 1.5px solid var(--rule); display: flex; flex-direction: column; justify-content: flex-end; }
	.spot { position: absolute; right: 24px; top: 0; color: var(--color-pencil); }
	.start :global(.line) {
		display: flex; align-items: center; gap: 13px; width: 100%; min-height: 50px; padding: 0; border: 0; border-bottom: 1.5px solid var(--rule);
		background: none; font-size: 19px; font-weight: 500; cursor: pointer; text-align: left;
	}
	.start :global(.line svg) { color: var(--color-wax); }
	.start :global(.line:hover) { border-color: var(--color-wax); color: var(--color-wax); }

	.waiting { display: flex; flex-wrap: wrap; gap: 0 26px; padding: 16px 2px 0; }
	.waiting a { display: flex; align-items: center; gap: 9px; min-height: 44px; color: var(--cream); text-decoration-color: var(--desk-line); text-underline-offset: 5px; }
	.waiting a:hover { text-decoration-color: #d9b96a; }
	.waiting :global(svg) { color: #d9b96a; }
	.first { display: grid; grid-template-columns: auto 1fr; gap: 20px; align-items: center; max-width: 660px; padding: 34px 4px 0; color: var(--cream); font-size: 19px; }
	.first .d-link { color: #d9b96a; }

	.sec { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 18px; padding: 34px 0 14px; color: var(--cream); }
	h2 { flex: 1 0 auto; font-weight: 500; font-size: 25px; letter-spacing: -0.01em; }
	.find { display: flex; align-items: center; gap: 8px; width: 210px; border-bottom: 1.5px solid var(--desk-line); }
	.find:focus-within { border-color: #d9b96a; }
	.find input { width: 100%; min-width: 0; min-height: 44px; padding: 0; border: 0; outline: 0; background: none; color: var(--cream); font-size: 17px; }
	.find input::placeholder { color: var(--cream-2); }

	ul { list-style: none; }
	.loose { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: 22px; }
	.sheetlet {
		display: flex; align-items: flex-start; gap: 14px; min-height: 126px; height: 100%; padding: 15px 16px; color: var(--color-ink); text-decoration: none;
		background: var(--color-paper); border-radius: 4px; box-shadow: 0 14px 26px -16px rgba(0, 0, 0, 0.7);
		transform: rotate(var(--r, 0deg)); transition: transform 0.25s cubic-bezier(0.2, 0.8, 0.2, 1);
	}
	.sheetlet:hover { transform: rotate(0) translateY(-3px); }
	.t { flex: 1; min-width: 0; align-self: stretch; display: flex; flex-direction: column; gap: 6px; }
	.t .d-fact { margin-top: auto; }
	.ttl { font-family: var(--font-display); font-style: italic; font-weight: 500; font-size: 21px; line-height: 1.18; letter-spacing: -0.01em; overflow-wrap: anywhere; }
	.ttl.note { font-style: normal; font-weight: 400; font-size: 18px; line-height: 1.35; color: var(--color-ink-soft); }
	.fan { position: relative; flex: none; width: 74px; height: 88px; }
	.fan img { position: absolute; inset: 0; width: 66px; height: 78px; object-fit: cover; border: 3px solid #fbf7ec; box-shadow: 0 2px 6px rgba(0, 0, 0, 0.35); background: var(--color-paper-deep); }
	.fan img:nth-child(1) { transform: rotate(-7deg); }
	.fan img:nth-child(2) { transform: rotate(3deg) translate(4px, 3px); }
	.fan img:nth-child(3) { transform: rotate(9deg) translate(8px, 7px); }

	.posted { display: grid; grid-template-columns: repeat(auto-fill, minmax(230px, 1fr)); gap: 30px 24px; padding-top: 6px; }
	.card { position: relative; display: flex; flex-direction: column; height: 100%; color: var(--cream); text-decoration: none; }
	.pic { position: relative; display: flex; aspect-ratio: 3/2; width: 100%; overflow: hidden; background: var(--color-paper); color: var(--color-ink); border-radius: 4px; box-shadow: 0 16px 28px -18px rgba(0, 0, 0, 0.8); transition: transform 0.25s cubic-bezier(0.2, 0.8, 0.2, 1); }
	.pic img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; }
	.say { padding: 16px 74px 14px 17px; font-size: 18px; line-height: 1.36; color: var(--color-ink-soft); }
	.card:hover .pic { transform: translateY(-4px); }
	.st { position: absolute; right: 10px; top: -9px; transform: rotate(3deg); filter: drop-shadow(0 3px 5px rgba(0, 0, 0, 0.4)); }
	.card .ttl { padding: 12px 0 3px; }
	.card .d-fact { color: var(--cream-2); }
	.pic + .st + .d-fact { padding-top: 12px; }
	.rest { padding-top: 26px; text-align: center; }
	.d-none a { color: #d9b96a; }

	@media (max-width: 699px) {
		.start { grid-template-columns: 1fr; }
		.msg { padding: 19px 20px 6px; min-height: 0; }
		.msg :global(textarea) { min-height: 118px; padding-right: 62px; }
		.to { position: static; margin: 0; padding: 0 20px 16px; border: 0; display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; }
		.start { position: relative; }
		.spot { right: 18px; top: 16px; }
		.start :global(.line) { flex-direction: column; justify-content: center; gap: 5px; min-height: 70px; border: 1.5px solid var(--rule); border-radius: 8px; font-size: 16px; }
		.posted { grid-template-columns: 1fr 1fr; gap: 26px 14px; }
		.card .ttl { font-size: 18px; }
		.say { padding: 12px 44px 10px 12px; font-size: 15px; }
		.find { width: 100%; }
	}
	@media (prefers-reduced-motion: reduce) { .start, .sheetlet, .pic { transition: none; } }
</style>
