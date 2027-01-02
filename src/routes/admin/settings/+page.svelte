<script>
	import { onDestroy, untrack } from 'svelte';
	import { refreshAll } from '$app/navigation';
	import { page } from '$app/state';
	import { act } from '#lib/client/act.js';
	import Grow from '#lib/components/desk/Grow.svelte';
	import Postmark from '#lib/components/desk/Postmark.svelte';
	import Stamp from '#lib/components/desk/Stamp.svelte';
	import FilePick from '#lib/components/write/FilePick.svelte';

	/** @type {{ data: import('./$types').PageData }} */
	let { data } = $props();

	// What is in each box. A box left at the site's own default shows empty,
	// with the default as its hint. Taken once: from then on the boxes lead.
	const box = $state(
		untrack(() => {
			const { site, siteDefaults: was, host } = data;
			const own = (/** @type {string} */ v, /** @type {string} */ fallback) => (v === fallback ? '' : v);
			return /** @type {Record<string, string>} */ ({
				name: own(site.name, host),
				tagline: site.tagline,
				homeEyebrow: site.homeEyebrow,
				homeHeadline: own(site.homeHeadline.join('\n'), was.homeHeadline),
				homeIntro: own(site.homeIntro, was.homeIntro),
				aboutHeadline: own(site.aboutHeadline, was.aboutHeadline),
				about: site.about,
				ownerName: site.ownerName,
				ownerUrl: site.ownerUrl,
				contactEmail: site.contactEmail,
				supportUrl: site.supportUrl,
				supportLabel: own(site.supportLabel, was.supportLabel),
				authorName: own(data.authorName, 'Author'),
				visibility: data.defaultVisibility,
				locationPrecision: data.locationPrecision,
				mode: data.commentsMode,
				following: data.followingPublic ? 'public' : 'hidden'
			});
		})
	);

	// ── Keeping what is chosen ───────────────────────────────────────────────
	// A choice is kept as soon as it is made; words, a moment after the typing
	// stops or when the box is left. One at a time, so the last one wins.
	/** @type {Record<string, string>} */
	const kept = { ...untrack(() => $state.snapshot(box)) };
	/** What to say under a box: what is wrong with it, or that it is kept. @type {Record<string, { bad?: boolean, say: string }>} */
	const note = $state({});
	/** @type {Record<string, ReturnType<typeof setTimeout>>} */
	const soon = {};
	/** @type {Promise<unknown>} */
	let line = Promise.resolve();

	/** @param {string} key */
	function keep(key) {
		clearTimeout(soon[key]);
		line = line.then(async () => {
			const v = box[key];
			if (v === kept[key]) return;
			const sent = await act('/admin/settings?/keep', { [key]: v });
			if (!sent.ok) {
				note[key] = { bad: true, say: sent.error };
				return;
			}
			kept[key] = v;
			note[key] = { say: 'Kept.' };
			if (key === 'name') await refreshAll();
		});
	}
	/** @param {string} key @param {string} v @param {boolean} [now] */
	function set(key, v, now = false) {
		box[key] = v;
		delete note[key];
		clearTimeout(soon[key]);
		if (now) keep(key);
		else soon[key] = setTimeout(() => keep(key), 1200);
	}
	onDestroy(() => { for (const key of Object.keys(soon)) if (box[key] !== kept[key]) keep(key); });

	// ── The picture ──────────────────────────────────────────────────────────
	let going = $state(false);
	/** @param {File | null} file */
	async function picture(file) {
		if (going) return;
		going = true;
		delete note.picture;
		const sent = await act('/admin/settings?/picture', file ? { file } : {});
		if (sent.ok) await refreshAll();
		note.picture = sent.ok ? { say: file ? 'That’s your stamp now.' : 'The old one’s back.' } : { bad: true, say: sent.error };
		going = false;
	}
	const today = new Date().toISOString().slice(0, 10);
</script>

<svelte:head><title>Your site · {page.data.site.name}</title></svelte:head>
<svelte:window onbeforeunload={(e) => { if (Object.keys(box).some((k) => box[k] !== kept[k] && !note[k]?.bad)) { for (const k of Object.keys(box)) if (box[k] !== kept[k]) keep(k); e.preventDefault(); } }} />

{#snippet after(/** @type {string} */ key, /** @type {string} */ hint)}
	{#if note[key]?.bad}<small class="bad" role="alert">{note[key].say}</small>
	{:else if hint || note[key]}<small>{hint} {#if note[key]}<b role="status">{note[key].say}</b>{/if}</small>{/if}
{/snippet}

{#snippet words(/** @type {string} */ key, /** @type {string} */ label, /** @type {{ hint?: string, max: number, placeholder?: string, type?: string, long?: boolean }} */ o)}
	<label class="d-field"><span>{label}</span>
		{#if o.long}
			<Grow value={box[key]} maxlength={o.max} placeholder={o.placeholder} oninput={(v) => set(key, v)} onblur={() => keep(key)} />
		{:else}
			<input type={o.type ?? 'text'} value={box[key]} maxlength={o.max} placeholder={o.placeholder} autocomplete="off" oninput={(e) => set(key, e.currentTarget.value)} onchange={() => keep(key)} />
		{/if}
		{@render after(key, o.hint ?? '')}
	</label>
{/snippet}

{#snippet choice(/** @type {string} */ key, /** @type {string} */ label, /** @type {[string, string][]} */ options, /** @type {string} */ hint)}
	<label class="d-field"><span>{label}</span>
		<select value={box[key]} onchange={(e) => set(key, e.currentTarget.value, true)}>
			{#each options as [v, say]}<option value={v}>{say}</option>{/each}
		</select>
		{@render after(key, hint)}
	</label>
{/snippet}

<div class="d-room">
	<h1>Make it yours</h1>
	<div class="d-board">
		<section class="grp">
			<h2>Name and picture</h2>
			<div>
				{@render words('name', 'What’s it called?', { max: 80, placeholder: data.host })}
				<div class="d-field">
					<span>Its picture</span>
					<div class="marks">
						<button type="button" class="mark" aria-pressed={!data.site.picture} aria-label="The one it came with" disabled={going} onclick={() => data.site.picture && picture(null)}><img src="/FartingAround.png" alt="" /></button>
						{#if data.site.picture}<button type="button" class="mark" aria-pressed="true" aria-label="Your own"><img src={data.site.picture} alt="" /></button>{/if}
						<FilePick class="d-btn own" accept="image/*" onfiles={([file]) => picture(file)}>{going ? 'Sending it' : data.site.picture ? 'Another one' : 'Your own'}</FilePick>
					</div>
					{@render after('picture', 'It’s on every stamp, and at the top of the site. Plain drawings on white work best.')}
				</div>
				<div class="proof" aria-hidden="true"><Stamp kind="public" w={78} quiet /><Stamp kind="private" w={78} quiet /><Postmark w={86} date={today} /></div>
			</div>
		</section>

		<section class="grp">
			<h2>When you post</h2>
			<div>
				{@render choice('visibility', 'Start with the stamp for', [['public', 'Everyone'], ['private', 'Members']], 'You can pick the other one each time you post.')}
				{@render choice('locationPrecision', 'Put stories on the map', [['area', 'Roughly, to about a kilometre'], ['exact', 'On the exact spot'], ['hidden', 'Never, just the name of the place']], 'Goes for every story, old and new. Exact means your front door, whenever you post from home. Pins on photos in a pile are always where you put them.')}
			</div>
		</section>

		<section class="grp" id="talking">
			<h2>Talking back</h2>
			<div>
				{@render choice('mode', 'Comments are seen by', [['everyone', 'Anyone who can read the story'], ['readers', 'Only people you’ve let in'], ['off', 'Nobody, comments are off']], 'Only people you’ve let in can write one. Turning them off deletes nothing.')}
				{@render words('authorName', 'Sign yours as', { max: 80, placeholder: 'Author' })}
			</div>
		</section>

		<section class="grp">
			<h2>The front page</h2>
			<div>
				{@render words('homeHeadline', 'Headline', { long: true, max: 200, placeholder: data.siteDefaults.homeHeadline, hint: 'Up to three lines. Each gets its own look.' })}
				{@render words('homeIntro', 'A few words under it', { long: true, max: 600, placeholder: data.siteDefaults.homeIntro })}
				{@render words('homeEyebrow', 'A small line above it', { max: 80, placeholder: 'Vol. 1, est. 2026' })}
				{@render words('tagline', 'After the name, in the browser’s tab', { max: 120, placeholder: 'a logbook' })}
			</div>
		</section>

		<section class="grp">
			<h2>The About page</h2>
			<div>
				{@render words('aboutHeadline', 'Headline', { max: 120, placeholder: data.siteDefaults.aboutHeadline })}
				{@render words('about', 'What it says', { long: true, max: 8000, placeholder: 'Who you are, and why this is here', hint: 'Leave an empty line between paragraphs. A link looks like [these words](https://example.org). Left empty, it tells where the name of this kind of site comes from.' })}
				{@render words('ownerName', 'Your name, at the foot of it', { max: 80 })}
				{@render words('ownerUrl', 'Where your name leads', { max: 300, type: 'url', placeholder: 'https://' })}
				{@render words('contactEmail', 'Where to write to you', { max: 200, type: 'email', hint: 'Anyone can see it.' })}
				{@render words('supportUrl', 'A link for tips', { max: 300, type: 'url', placeholder: 'https://', hint: 'Goes at the foot of every page, too.' })}
				{@render words('supportLabel', 'What that link says', { max: 60, placeholder: data.siteDefaults.supportLabel })}
			</div>
		</section>

		<section class="grp">
			<h2>Who you follow</h2>
			<div>{@render choice('following', 'The list of sites you follow is', [['public', 'On your site, for anyone'], ['hidden', 'Just for you']], '')}</div>
		</section>

		<section class="grp" id="phone">
			<h2>Your phone</h2>
			<div class="phone">
				{#if !data.phone.available}
					<p>The phone app needs a token, and this site has none. On the server, run <code>fa token rotate</code>, then <code>fa restart</code>.</p>
				{:else if data.phone.qr}
					<p>In the app, choose “Scan the code” on its first screen, and point the phone at this.</p>
					<div class="qr" role="img" aria-label="Code that connects the phone app to this site">{@html data.phone.qr}</div>
					<p class="d-small">Treat it like a password: whoever scans it can post here. If the wrong person sees it, run <code>fa token rotate</code> on the server and scan a new one.</p>
					<a class="d-btn" href="/admin/settings#phone" data-sveltekit-reset="off">Put the code away</a>
				{:else}
					<p>Connect the app without typing anything: show a code here and scan it there.</p>
					<a class="d-btn" href="/admin/settings?phone=1#phone" data-sveltekit-reset="off" data-sveltekit-preload-data="off">Show the code</a>
				{/if}
			</div>
		</section>
	</div>
	<p class="d-none">Everything here keeps itself as you go.</p>
</div>

<style>
	.grp { display: grid; gap: 4px 34px; padding: 22px 0; border-bottom: 1px solid var(--rule); scroll-margin-top: 20px; }
	.grp:last-child { border: 0; }
	h2 { font-weight: 500; font-size: 23px; letter-spacing: -0.01em; line-height: 1.25; }
	.grp > div { min-width: 0; max-width: 600px; }
	small b { font-weight: 600; color: var(--color-ink); }
	.marks { display: flex; flex-wrap: wrap; align-items: stretch; gap: 10px; padding: 4px 0; }
	.mark { display: grid; place-items: center; min-width: 76px; max-width: 130px; min-height: 84px; padding: 7px; border: 2px solid var(--rule); border-radius: 9px; background: #fbf7ec; cursor: pointer; }
	.mark[aria-pressed='true'] { border-color: var(--color-wax); outline: 1.5px solid var(--color-wax); cursor: default; }
	.mark img { max-width: 110px; height: 62px; object-fit: contain; }
	.marks :global(.own) { min-height: 84px; }
	.proof { display: flex; flex-wrap: wrap; align-items: center; gap: 18px; padding: 14px 0 4px; color: var(--color-pencil); }
	.phone { display: grid; gap: 12px; justify-items: start; padding-top: 4px; }
	.qr { width: 240px; max-width: 100%; background: #fff; border-radius: 6px; overflow: hidden; }
	.qr :global(svg) { display: block; width: 100%; height: auto; }
	code { font: 400 0.88em var(--font-mono); overflow-wrap: anywhere; }
	.d-none { padding-top: 18px; }
	@media (min-width: 800px) { .grp { grid-template-columns: 230px minmax(0, 1fr); } h2 { padding-top: 7px; } }
</style>
