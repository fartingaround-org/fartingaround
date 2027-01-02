<script>
	import { onDestroy, onMount, untrack } from 'svelte';
	import { beforeNavigate, goto, replaceState } from '$app/navigation';
	import { page } from '$app/state';
	import Ask from '#lib/components/admin/Ask.svelte';
	import Grow from '#lib/components/desk/Grow.svelte';
	import Icon from '#lib/components/desk/Icon.svelte';
	import Sheet from '#lib/components/desk/Sheet.svelte';
	import Slip, { createSlip } from '#lib/components/desk/Slip.svelte';
	import Arrange from '#lib/components/write/Arrange.svelte';
	import Block from '#lib/components/write/Block.svelte';
	import Details from '#lib/components/write/Details.svelte';
	import FilePick from '#lib/components/write/FilePick.svelte';
	import MoreSheet from '#lib/components/write/MoreSheet.svelte';
	import PhotoSheet from '#lib/components/write/PhotoSheet.svelte';
	import PileSheet from '#lib/components/write/PileSheet.svelte';
	import Posted from '#lib/components/write/Posted.svelte';
	import PostSheet from '#lib/components/write/PostSheet.svelte';
	import Reading from '#lib/components/write/Reading.svelte';
	import VoiceSheet from '#lib/components/write/VoiceSheet.svelte';
	import { createEditor, newBlock } from '#lib/components/write/editor.svelte.js';
	import { isBlankCard } from '#lib/blank-card.js';
	import { photoLocation } from '#lib/blocks.js';
	import { createAutosave } from '#lib/client/autosave.js';
	import { isPhoto } from '#lib/client/uploads.svelte.js';
	import { takeStart } from '#lib/client/start.js';
	import { formatDateShort } from '#lib/format.js';
	import { addressOnPosting } from '#lib/slug.js';
	import { contentOf } from '#lib/story-save.js';

	/**
	 * @type {{ data: {
	 *   story: import('#lib/types.js').Story, defaultVisibility: 'public' | 'private',
	 *   precision: import('#lib/location-privacy.js').LocationPrecision, members: number, canListen: boolean
	 * } }}
	 */
	let { data } = $props();

	// Local mutable copy. We intentionally snapshot data.story once: saving
	// stays within this page, so we don't need to react to data updates.
	// svelte-ignore state_referenced_locally
	let story = $state(structuredClone(data.story));
	/** Its address. Changes at most once, when a draft that began as a date is first posted. */
	// svelte-ignore state_referenced_locally
	let slug = $state(data.story.slug);

	const slip = createSlip();
	// svelte-ignore state_referenced_locally
	const editor = createEditor({ story, slug: () => slug, offerUndo: (did, undo) => slip.show(did, undo), precision: data.precision, canListen: data.canListen });
	const uploads = editor.uploads;

	/** Writing it, putting it in order, reading it back, or just posted. @type {'write' | 'arrange' | 'read' | 'posted'} */
	let view = $state('write');
	let error = $state('');

	// ── What is saved ────────────────────────────────────────────────────────
	// A draft saves itself while it's being written. A story that has been
	// posted doesn't: its changes wait for the Update button, so half a sentence
	// never goes live. Who can see a story only ever changes with a button.

	/** The story's content as it would be sent. */
	const content = $derived(JSON.stringify(contentOf(story)));
	/** The content the server has. */
	let savedContent = $state(untrack(() => content));
	/** Who can see the story, as the server has it. */
	// svelte-ignore state_referenced_locally
	let stored = $state({ draft: !!data.story.draft, visibility: visibilityNow(data.story) });
	// The server `updatedAt` this editor's copy is based on. Sent with every
	// save so a story edited from the phone in the meantime isn't silently
	// overwritten; the server answers 409 and the author chooses.
	// svelte-ignore state_referenced_locally
	let baseUpdatedAt = data.story.updatedAt;

	let savedAt = $state('');
	/** The Post button's own request is on its way. */
	let sending = $state(false);
	let phase = $state(/** @type {import('#lib/client/autosave.js').Phase} */ ('saved'));
	let online = $state(true);
	/** @typedef {'public' | 'private' | 'draft'} Audience */
	/** Somebody else's version, when ours couldn't be saved over it. @type {{ updatedAt: string, draft: boolean, visibility: 'public' | 'private', to: Audience | null } | null} */
	let conflict = $state(null);
	/** Stamped, and waiting for its files to finish going up. @type {'public' | 'private' | null} */
	let queued = $state(null);
	/** What the last Post button did, for the page that says so. @type {{ to: 'public' | 'private', again: boolean }} */
	let went = $state({ to: 'public', again: false });

	const autosave = createAutosave({
		read: () => content,
		send: sendDraft,
		onPhase: (p) => (phase = p),
		paused: untrack(() => !stored.draft)
	});
	$effect(() => {
		void content;
		untrack(() => autosave.touch());
	});
	onDestroy(() => autosave.stop());

	/** @param {{ visibility?: unknown }} s @returns {'public' | 'private'} */
	function visibilityNow(s) {
		return s.visibility === 'private' ? 'private' : 'public';
	}

	let unsaved = $derived(content !== savedContent);
	/** Posted, and readers don't have the latest. */
	let changed = $derived(!stored.draft && unsaved);
	const jobs = $derived(uploads.jobs);
	const failed = $derived(jobs.filter((j) => j.state === 'failed').length);
	/** How far the files have got, all together. */
	const part = $derived(jobs.length ? jobs.reduce((sum, j) => sum + j.part, 0) / jobs.length : 0);
	const empty = $derived(!story.title?.trim() && !story.blocks.some((b) => b.type !== 'text' || b.body.trim()));

	/** @param {number} n */
	const files = (n) => (n === 1 ? 'one file' : `${n} files`);
	/** The one line that says whether the work is safe. @type {{ text: string, bad?: boolean, ok?: boolean, act?: () => void }} */
	let line = $derived.by(() => {
		if (failed) return { bad: true, text: `${failed === 1 ? 'One file' : `${failed} files`} didn’t go up. Try again`, act: () => uploads.retry() };
		if (sending) return { text: stored.draft ? 'Posting' : 'Saving' };
		if (stored.draft && phase === 'retrying') return { bad: true, text: online ? 'Not saved yet. Trying again' : 'You’re offline. Not saved yet, so keep this page open' };
		if (stored.draft && phase === 'paused') return { bad: true, text: 'Not saved' };
		if (!online) return { bad: true, text: 'You’re offline' };
		if (jobs.length) return { text: `Sending ${files(jobs.length)}` };
		if (stored.draft && (phase !== 'saved' || unsaved)) return { text: 'Saving' };
		if (changed) return { bad: true, text: 'Changed, not posted yet' };
		return { ok: true, text: stored.draft ? (savedAt ? `Saved ${savedAt}` : 'Saves as you write') : 'Readers have the latest' };
	});

	// The date box empties while a date is being typed. The server keeps the
	// last good one; leaving the box empty puts that back here too.
	// svelte-ignore state_referenced_locally
	let lastDate = $state(data.story.date);
	$effect(() => {
		if (story.date) lastDate = story.date;
	});

	// ── Saving ───────────────────────────────────────────────────────────────
	/** @type {Ask | undefined} */
	let asker = $state();

	/**
	 * @typedef {{ ok: true }
	 *   | { ok: false, why: 'unreachable' }
	 *   | { ok: false, why: 'conflict', current: import('#lib/types.js').Story }
	 *   | { ok: false, why: 'refused', message: string }} Sent
	 */

	/** @param {Record<string, unknown>} body @returns {Promise<Sent>} */
	async function send(body) {
		const json = JSON.stringify({ ...body, baseUpdatedAt });
		let res;
		try {
			res = await fetch(`/admin/${slug}/save`, {
				method: 'POST',
				headers: { 'content-type': 'application/json' },
				body: json,
				// Lets a save outlive the tab, if it's closed at just that moment.
				// Browsers only allow it for small requests (64 KB).
				keepalive: json.length < 20_000,
				signal: AbortSignal.timeout(30_000)
			});
		} catch {
			return { ok: false, why: 'unreachable' };
		}
		const answer = await res.json().catch(() => null);
		if (res.ok && answer?.ok) {
			if (answer.updatedAt) baseUpdatedAt = answer.updatedAt;
			if (answer.slug && answer.slug !== slug) {
				slug = answer.slug;
				replaceState(`/admin/${slug}`, page.state);
			}
			savedAt = new Date().toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
			return { ok: true };
		}
		if (res.status === 409 && answer?.current) return { ok: false, why: 'conflict', current: answer.current };
		if (res.status === 401) {
			return { ok: false, why: 'refused', message: 'You’ve been signed out, so this isn’t saved. Sign in again in another tab, then come back and try again.' };
		}
		if (res.status === 404) {
			return { ok: false, why: 'refused', message: 'This story was thrown away somewhere else, so it can’t be saved. Copy anything you want to keep.' };
		}
		// Anything else in the 400s will be refused the same way next time.
		if (res.status >= 400 && res.status < 500 && res.status !== 408 && res.status !== 429) {
			return { ok: false, why: 'refused', message: answer?.message || `The server refused this save (${res.status}).` };
		}
		return { ok: false, why: 'unreachable' };
	}

	/** @param {import('#lib/types.js').Story} current @param {Audience | null} to what the author was doing, if it was a button */
	function noteConflict(current, to) {
		conflict = { updatedAt: current.updatedAt, draft: !!current.draft, visibility: visibilityNow(current), to };
		queued = null;
		view = 'write';
	}

	/** What the autosave calls. @param {string} doc */
	async function sendDraft(doc) {
		const sent = await send({ ...JSON.parse(doc), autosave: true });
		if (sent.ok) {
			savedContent = doc;
			error = '';
			return { ok: /** @type {const} */ (true) };
		}
		if (sent.why === 'conflict') noteConflict(sent.current, null);
		if (sent.why === 'refused') error = sent.message;
		return { ok: /** @type {const} */ (false), retry: sent.why === 'unreachable' };
	}

	/**
	 * The button: who gets the story. Posts a draft, updates a posted story, or
	 * takes one back. Resolves to whether it worked.
	 * @param {Audience} to
	 */
	async function post(to) {
		if (sending || conflict) return false;
		const wasDraft = stored.draft;
		if (wasDraft && to === 'draft') {
			await autosave.flush(); // nothing to post, just the draft's own content
			return true;
		}
		sending = true;
		error = '';
		let held = false; // whether the autosave was paused here
		try {
			if (wasDraft) {
				// Everything written goes up as a draft first. What is posted is
				// exactly that; words typed after the button wait for Update.
				if (!(await autosave.flush())) {
					if (!conflict && !error) error = 'Not posted: the server can’t be reached. Your draft is still here. Try again in a moment.';
					return false;
				}
				await autosave.pause();
				held = true;
			}
			const doc = wasDraft ? savedContent : content;
			const audience = { draft: to === 'draft', visibility: to === 'draft' ? stored.visibility : to };
			const sent = await send({ ...JSON.parse(doc), ...audience });
			if (sent.ok) {
				savedContent = doc;
				stored = audience;
				return true;
			}
			if (sent.why === 'conflict') {
				noteConflict(sent.current, to);
			} else {
				error =
					sent.why === 'refused' ? sent.message
					: wasDraft ? 'No answer from the server, so this may not be posted yet. Press Post again in a moment.'
					: 'Not saved: the server can’t be reached. Your changes are still here. Try again in a moment.';
			}
			return false;
		} finally {
			sending = false;
			if (stored.draft && !conflict) {
				if (!wasDraft) autosave.resume(savedContent); // it has just become a draft
				else if (held) autosave.resume();
			}
		}
	}

	/** A stamp was chosen in the sheet. @param {Audience} to */
	async function stamp(to) {
		const was = !stored.draft;
		if (to === 'draft') {
			queued = null;
			if (was) takeBack('It’s back on your desk.');
			else await autosave.flush();
			return;
		}
		if (was && !changed && !jobs.length && to === stored.visibility) return; // as it was
		went = { to, again: was };
		if (jobs.length) {
			queued = to;
			uploads.retry();
			view = 'posted';
			return;
		}
		if (await post(to)) view = 'posted';
	}
	// A stamped story goes the moment its last file is up.
	$effect(() => {
		if (!queued || jobs.length || editor.waiting.size) return;
		const to = queued;
		untrack(async () => {
			queued = null;
			if (!(await post(to))) view = 'write';
		});
	});

	/** Off the site, back to a draft. @param {string} say */
	async function takeBack(say) {
		if (queued) {
			queued = null;
			view = 'write';
			slip.show('Not posted. It’s still a draft.');
			return;
		}
		if (await post('draft')) {
			view = 'write';
			slip.show(say);
		} else if (!conflict) view = 'write';
	}

	/** Back to what readers have. */
	function putBack() {
		const mine = $state.snapshot(contentOf(story));
		use(JSON.parse(savedContent));
		editor.undoable('Back to what readers see', () => use(mine));
	}
	/** @param {any} doc */
	function use(doc) {
		Object.assign(story, doc, { coords: doc.coords ?? undefined });
	}

	/** Try again after the server refused a draft. */
	function tryAgain() {
		error = '';
		if (stored.draft) autosave.resume();
	}

	/** The story was saved elsewhere too, and this version should win. */
	function keepMine() {
		if (!conflict) return;
		const { to, ...theirs } = conflict;
		baseUpdatedAt = theirs.updatedAt;
		stored = { draft: theirs.draft, visibility: theirs.visibility };
		savedContent = ''; // not known; certainly not ours
		conflict = null;
		// It was a draft here and has been posted since: ours now waits for the
		// Update button like any posted story's changes.
		if (stored.draft) autosave.resume(savedContent);
		if (to) stamp(to);
	}

	/** …or the other version should. */
	function openTheirs() {
		leaving = true;
		location.reload();
	}

	// ── Leaving ──────────────────────────────────────────────────────────────
	let leaving = false;
	/** Work that leaving would lose. */
	let atRisk = $derived(unsaved);

	// Links within the site don't reload the page, so the browser's own
	// "leave this page?" never sees them.
	beforeNavigate((navigation) => {
		if (leaving || navigation.willUnload) return;
		// A card that was never written on goes back in the box, before the desk is looked at.
		const blank = isBlankCard({ ...story, draft: stored.draft, publishedAt: data.story.publishedAt }) && !jobs.length && !conflict;
		if (!atRisk && !jobs.length && !blank) return;
		navigation.cancel();
		leave(navigation, blank);
	});
	/** @param {import('$app/navigation').BeforeNavigate} navigation @param {boolean} blank */
	async function leave(navigation, blank) {
		if (jobs.length) {
			const go = await asker?.ask({
				title: queued ? 'It hasn’t gone out yet' : 'Files are still going up',
				body: queued ? 'Leaving now drops the files that haven’t finished, and it won’t post itself.' : 'Leaving now drops the ones that haven’t finished.',
				yes: 'Leave anyway',
				no: 'Stay'
			});
			if (!go) return;
		}
		if (stored.draft ? !(await autosave.flush()) : atRisk) {
			const go = await asker?.ask({
				title: stored.draft ? 'Leave without saving?' : 'Leave without posting your changes?',
				body: stored.draft
					? 'The last changes to this draft haven’t reached the server. If you leave now, they’re lost.'
					: 'Readers still have the old version, and your changes aren’t kept anywhere else yet. If you leave now, they’re lost.',
				yes: 'Leave without saving',
				no: 'Stay',
				danger: true
			});
			if (!go) return;
		}
		if (blank) {
			await autosave.pause();
			await fetch(`/admin/${slug}/blank`, { method: 'DELETE', signal: AbortSignal.timeout(4000) }).catch(() => {});
		}
		leaving = true;
		if (navigation.type === 'popstate' && navigation.delta) history.go(navigation.delta);
		else if (navigation.to) await goto(navigation.to.url, { refreshAll: true }).finally(() => (leaving = false));
	}

	// Closing the tab, reloading, following a link to another site. Files still
	// going up are lost to the story if it goes before they're in it.
	function handleBeforeUnload(/** @type {BeforeUnloadEvent} */ e) {
		if (leaving || (!atRisk && !jobs.length)) return;
		if (stored.draft) autosave.flush();
		e.preventDefault();
	}

	// Switching tabs or putting the laptop to sleep: don't sit on unsaved words.
	function handleVisibility() {
		if (document.visibilityState === 'hidden' && stored.draft) autosave.flush();
	}

	/** @type {HTMLFormElement | undefined} */
	let deleteForm = $state();
	async function throwAway() {
		const go = await asker?.ask({
			title: 'Throw this story away?',
			body: 'Every photo, recording and film in it goes too. This can’t be undone.',
			yes: 'Throw it away',
			no: 'Keep it',
			danger: true
		});
		if (!go) return;
		await autosave.pause();
		leaving = true;
		deleteForm?.requestSubmit();
	}

	// ── Getting about ────────────────────────────────────────────────────────

	/** @param {'write' | 'arrange' | 'read'} to */
	function show(to) {
		if (to === 'read' && stored.draft) autosave.flush();
		view = to;
		scrollTo(0, 0);
	}

	function handleKeydown(/** @type {KeyboardEvent} */ e) {
		const command = e.metaKey || e.ctrlKey;
		if (command && e.key === 's') {
			e.preventDefault();
			// This never posts: only the button does. On a posted story it opens the sheet.
			if (stored.draft) autosave.flush();
			else if (changed && !editor.sheet) editor.open('post');
		} else if (command && e.key === 'Enter' && view === 'write' && !editor.sheet && !empty) {
			e.preventDefault();
			editor.open('post');
		} else if (e.key === 'Escape' && !e.defaultPrevented && !editor.sheet && (view === 'read' || view === 'arrange')) {
			show('write');
		}
	}

	// Anything dropped on the page lands where the next thing would.
	const hasFiles = (/** @type {DragEvent} */ e) => !!e.dataTransfer?.types.includes('Files');
	let over = $state(false);
	/** @param {Iterable<File>} list */
	function take(list) {
		const all = [...list];
		editor.addPhotos(all);
		for (const f of all) {
			if (isPhoto(f)) continue;
			if (f.type.startsWith('video/') || /\.(mp4|m4v|mov|webm)$/i.test(f.name)) editor.addFilm(f);
			else if (f.type.startsWith('audio/') || /\.(m4a|mp3|ogg|opus|wav)$/i.test(f.name)) editor.addVoice(f, undefined, f.name);
			else slip.show(`${f.name} isn’t something a story can hold.`);
		}
	}
	/** Pictures on the clipboard go in the story; words go wherever the cursor is, as always. @param {ClipboardEvent} e */
	function handlePaste(e) {
		const pasted = [...(e.clipboardData?.files ?? [])].filter(isPhoto);
		if (!pasted.length || view !== 'write' || editor.sheet) return;
		e.preventDefault();
		editor.addPhotos(pasted);
	}

	// Photos dropped on the desk, or a button pressed there, come along to here.
	onMount(() => {
		online = navigator.onLine;
		const start = takeStart(slug);
		if (start?.files?.length) take(start.files);
		if (start?.open) editor.open(start.open);
		else if (start) editor.show(story.blocks[0]?.id ?? '');
	});

	function intoStory() {
		if (!story.blocks.length) editor.insert([newBlock('text')], 'write');
		else editor.show(story.blocks[0].id);
	}

	const photoPlace = $derived(story.coords ? null : photoLocation(story));
	let keepPlaceQuiet = $state(false);
	const address = $derived(`/stories/${addressOnPosting({ ...data.story, slug, draft: stored.draft }, { title: story.title, draft: false }) || slug}`);
	const readingLine = $derived(
		stored.draft ? 'How it will read. Nobody else can see it yet.'
		: changed ? 'With your changes. Readers still have the old one.'
		: `This is what ${stored.visibility === 'public' ? 'everyone' : 'your members'} can see.`
	);
</script>

<svelte:window
	onkeydown={handleKeydown}
	onbeforeunload={handleBeforeUnload}
	onpaste={handlePaste}
	onoffline={() => (online = false)}
	ononline={() => { online = true; autosave.retryNow(); uploads.online(); }}
/>
<svelte:document onvisibilitychange={handleVisibility} />

<svelte:head><title>{story.title?.trim() || 'A story'} · {page.data.site.name}</title></svelte:head>

{#if view === 'posted'}
	<Posted
		story={{ ...story, ...contentOf(story), coords: story.coords }} to={went.to} again={went.again} {address}
		left={queued || sending ? Math.max(1, jobs.length) : 0} {failed}
		onretry={() => uploads.retry()} onback={() => takeBack('Taken back. Nobody new can see it.')} onwrite={() => show('write')}
	/>
{:else}
	<header class="bar">
		{#if view === 'read'}
			<button type="button" class="d-icon" aria-label="Back to writing" onclick={() => show('write')}><Icon n="back" /></button>
			<p class="state"><span>{readingLine}</span></p>
			<button type="button" class="d-btn" onclick={() => show('write')}>Edit</button>
		{:else}
			<a class="d-icon" href="/admin" aria-label="Back to the desk"><Icon n="back" /></a>
			{#if line.act}
				<button type="button" class="state bad" onclick={line.act}><i></i><span>{line.text}</span></button>
			{:else}
				<p class="state" class:bad={line.bad} class:ok={line.ok}><i></i><span>{line.text}</span></p>
			{/if}
			<button type="button" class="d-btn" disabled={empty} onclick={() => show('read')}>Read it</button>
		{/if}
		{#if view !== 'read' || stored.draft || changed}
			<button type="button" class="d-btn" class:go={stored.draft || changed} disabled={empty || sending || !!conflict || !!queued} onclick={() => editor.open('post')}>
				{stored.draft ? 'Post' : changed ? 'Update' : 'Who sees it'}
			</button>
		{/if}
	</header>
	{#if jobs.length}<div class="air going" role="progressbar" aria-label="Files going up" aria-valuenow={Math.round(part * 100)} aria-valuemin="0" aria-valuemax="100" style:width="{Math.max(2, part * 100)}%"></div>{/if}
	<!-- Said out loud only when something is wrong, not at every save. -->
	<p class="d-hidden" role="status">{line.bad && !changed ? line.text : ''}</p>

	{#if conflict}
		<div class="trouble" role="alert">
			<p>
				{#if conflict.draft === stored.draft}This story was also changed somewhere else, probably on your phone, so saving has stopped here.
				{:else if conflict.draft}This story was taken back somewhere else, probably on your phone, so saving has stopped here.
				{:else}This story has been posted since you opened it, so saving has stopped here.{/if}
				Opening the other version drops what you changed here since.
			</p>
			<div class="d-acts">
				<button type="button" class="d-btn" onclick={openTheirs}>Open the other version</button>
				<button type="button" class="d-btn" onclick={keepMine}>Keep this one</button>
			</div>
		</div>
	{:else if error}
		<div class="trouble" role="alert">
			<p>{error}</p>
			{#if stored.draft && phase === 'paused'}<div class="d-acts"><button type="button" class="d-btn" onclick={tryAgain}>Try again</button></div>{/if}
		</div>
	{/if}

	{#if view === 'read'}
		<Reading story={{ ...story, ...contentOf(story), coords: story.coords }} {slug} precision={data.precision} />
	{:else}
		<!-- svelte-ignore a11y_no_noninteractive_element_interactions -->
		<main
			class="table" class:over
			ondragover={(e) => { if (hasFiles(e)) { e.preventDefault(); over = true; } }}
			ondragleave={(e) => { if (!e.currentTarget.contains(/** @type {Node | null} */ (e.relatedTarget))) over = false; }}
			ondrop={(e) => { over = false; if (!hasFiles(e)) return; e.preventDefault(); take(e.dataTransfer?.files ?? []); }}
		>
			<article class="page" aria-label="The story">
				{#if changed}
					<div class="d-nudge loud col"><p>You’ve changed this since you posted it. Readers still see the old one.</p><button type="button" class="d-link" onclick={putBack}>Put it back</button></div>
				{/if}
				<div class="col title">
					<h1 class="d-hidden">{story.title?.trim() || 'A story with no title'}</h1>
					<Grow
						aria-label="Title" value={story.title ?? ''} placeholder="Title, if it wants one"
						oninput={(v) => (story.title = v.replace(/\n/g, ' '))}
						onkeydown={(e) => { if (e.key === 'Enter' && !e.metaKey && !e.ctrlKey && !e.isComposing) { e.preventDefault(); intoStory(); } }}
					/>
					<div class="facts">
						<button type="button" class="set" onclick={() => editor.open('details')}><Icon n="date" s={17} /><span>{formatDateShort(story.date || lastDate)}</span></button>
						<button type="button" class:set={story.location} onclick={() => editor.open('details')}><Icon n="pin" s={17} /><span>{story.location || (story.coords ? 'On the map' : 'Place')}</span></button>
						<button type="button" class:set={story.coverImageId} onclick={() => editor.open('details')}><Icon n="cover" s={17} /><span>{story.coverImageId ? 'Cover picked' : 'Cover'}</span></button>
						<button type="button" class:set={story.tags?.length} onclick={() => editor.open('details')}><Icon n="tag" s={17} /><span>{story.tags?.join(', ') || 'Tags'}</span></button>
					</div>
					{#if photoPlace && !story.location && !keepPlaceQuiet}
						<div class="d-nudge"><p>These photos know where they were taken. Nobody sees that unless you say so.</p><div class="d-acts">
							<button type="button" class="d-link" onclick={() => editor.usePlace(photoPlace)}>Put the story there</button>
							<button type="button" class="d-link" onclick={() => (keepPlaceQuiet = true)}>Keep it to myself</button>
						</div></div>
					{/if}
				</div>

				{#if view === 'arrange'}
					<div class="col sorting">
						<div class="d-acts"><p class="d-fact">Drag a row, or use the arrows</p><button type="button" class="d-btn go" onclick={() => show('write')}>Done sorting</button></div>
						<Arrange />
					</div>
				{:else}
					{#snippet gap(/** @type {number} */ at)}
						<div class="gap col" class:here={editor.here === at}><button type="button" aria-label="Put something here" onclick={() => { editor.here = at; editor.open('more'); }}><Icon n="more" s={20} /></button></div>
					{/snippet}
					{@render gap(0)}
					{#each story.blocks as block, i (block.id)}
						<Block {block} index={i} total={story.blocks.length} />
						{@render gap(i + 1)}
					{/each}
					{#if !story.blocks.length}<p class="col d-hand">Words, photos or your voice. Any order.</p>{/if}
				{/if}
			</article>
			<aside class="side" aria-label="The back of the card"><Details onthrow={throwAway} {lastDate} /></aside>
		</main>
		{#if view === 'write'}
			<div class="tray"><div role="toolbar" aria-label="Add to the story">
				<button type="button" onclick={() => editor.insert([newBlock('text')], 'write')}><Icon n="words" />Words</button>
				<FilePick class="tool" accept="image/*" multiple onfiles={(list) => editor.addPhotos(list)}><Icon n="photo" />Photos</FilePick>
				<button type="button" onclick={() => editor.open('voice')}><Icon n="voice" />Voice</button>
				<button type="button" onclick={() => editor.open('more')}><Icon n="more" />More</button>
				<span class="cut"></span>
				<button type="button" disabled={story.blocks.length < 2} onclick={() => show('arrange')}><Icon n="order" />Arrange</button>
			</div></div>
		{/if}
	{/if}
{/if}

{#if editor.sheet}
	{@const { name, props } = editor.sheet}
	{#if name === 'more'}<MoreSheet />
	{:else if name === 'photo'}<PhotoSheet at={props?.at} />
	{:else if name === 'pile'}<PileSheet block={props?.block} />
	{:else if name === 'voice'}<VoiceSheet at={props?.at} />
	{:else if name === 'post'}
		<PostSheet {stored} start={data.defaultVisibility} members={data.members} {changed} address={stored.draft ? address : ''} onpost={stamp} />
	{:else if name === 'details'}
		<Sheet title="The back of the card" onclose={editor.close}>
			<Details onthrow={() => { editor.close(); throwAway(); }} {lastDate} />
			{#snippet foot()}<button type="button" class="d-btn go" onclick={editor.close}>Done</button>{/snippet}
		</Sheet>
	{/if}
{/if}

<form method="POST" action="?/delete" bind:this={deleteForm} hidden></form>
<Slip {slip} raised={view === 'write'} />
<Ask bind:this={asker} />

<style>
	.bar { position: sticky; top: 0; z-index: 12; flex: none; display: flex; align-items: center; gap: 6px; min-height: 60px; padding: 0 14px; background: var(--desk); color: var(--cream); }
	.bar .d-icon { color: var(--cream); }
	.bar .d-icon:hover { background: var(--desk-2); color: var(--cream); }
	.bar .d-btn { border-color: var(--desk-line); color: var(--cream); }
	.bar .d-btn:hover:not(:disabled) { border-color: var(--cream); }
	.bar .d-btn.go { background: #b3322a; border-color: #b3322a; color: #fff8ea; }
	.bar .d-btn.go:hover:not(:disabled) { background: #cb4238; border-color: #cb4238; }
	.state { flex: 1; min-width: 0; display: flex; align-items: center; gap: 9px; min-height: 44px; padding: 0; border: 0; background: none; text-align: left; font: 400 14px/1.3 var(--font-mono); color: var(--cream-2); }
	.state i { width: 10px; height: 10px; border-radius: 50%; background: var(--sky); flex: none; }
	.state.ok i { background: transparent; border: 2px solid var(--sky); }
	.state.bad { color: #d9b96a; font-weight: 400; }
	.state.bad i { background: #d9b96a; border-radius: 2px; transform: rotate(45deg); }
	button.state { text-decoration: underline; text-underline-offset: 4px; cursor: pointer; }
	.going { position: sticky; top: 60px; z-index: 12; height: 5px; margin-bottom: -5px; flex: none; }

	.trouble { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 20px; margin: 0 14px 14px; padding: 12px 18px; background: #d9b96a; color: #1b1a16; border-radius: 6px; }
	.trouble p { flex: 1 1 320px; }
	.trouble .d-btn { border-color: #1b1a16; color: #1b1a16; }
	.trouble .d-acts { gap: 8px; }

	.table { flex: 1; display: grid; grid-template-columns: minmax(0, 1fr); justify-content: center; gap: 22px; padding: 4px 0 130px; }
	.page { width: 100%; max-width: 820px; margin: 0 auto; padding: 26px 20px 44px; background: var(--color-paper); box-shadow: 0 26px 50px -28px rgba(0, 0, 0, 0.8); overflow-x: clip; }
	.over .page { outline: 3px dashed #d9b96a; outline-offset: 6px; }
	.page :global(.col) { max-width: 640px; margin-inline: auto; }
	.page > :global(.block.full) { margin-inline: -20px; }
	.page > .d-nudge.loud { margin-bottom: 18px; }
	.title :global(textarea) {
		width: 100%; display: block; border: 0; padding: 0; background: transparent; outline: 0;
		font-family: var(--font-display); font-size: clamp(34px, 6vw, 54px); line-height: 1.04; font-style: italic; font-weight: 500; letter-spacing: -0.022em;
	}
	.facts { display: flex; flex-wrap: wrap; gap: 2px 6px; margin: 8px 0 6px -9px; }
	.facts button { display: inline-flex; align-items: center; gap: 7px; min-height: 44px; max-width: 240px; padding: 0 9px; border: 0; border-radius: 6px; background: none; cursor: pointer; font: 400 14px/1.3 var(--font-mono); color: var(--color-pencil); }
	.facts button span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
	.facts button:hover { background: var(--color-paper-deep); color: var(--color-ink); }
	.facts .set { color: var(--color-ink-soft); }
	.sorting { padding-top: 18px; }
	.sorting .d-acts { justify-content: space-between; padding-bottom: 8px; }

	.gap { position: relative; height: 30px; display: flex; align-items: center; justify-content: center; }
	.gap button { position: relative; width: 44px; height: 30px; display: grid; place-items: center; padding: 0; border: 0; background: none; border-radius: 6px; color: var(--color-pencil); opacity: 0.7; cursor: pointer; }
	.gap button :global(svg) { background: var(--color-paper); border-radius: 50%; }
	.gap::before { content: ''; position: absolute; left: 0; right: 0; top: 50%; border-top: 1.5px dashed var(--color-wax); opacity: 0; transition: opacity 0.15s; }
	.gap:hover::before, .gap:focus-within::before, .gap.here::before { opacity: 0.6; }
	.gap:hover button, .gap button:focus-visible, .gap.here button { opacity: 1; color: var(--color-wax); }

	.tray { position: fixed; left: 0; right: 0; bottom: 0; z-index: 10; display: flex; justify-content: center; pointer-events: none; }
	.tray > div { pointer-events: auto; display: flex; margin-bottom: 16px; padding: 4px; background: var(--color-paper); border: 1.5px solid var(--rule); border-radius: 13px; box-shadow: 0 14px 34px -12px rgba(0, 0, 0, 0.65); }
	.tray button, .tray :global(.tool) { display: flex; align-items: center; gap: 9px; min-height: 50px; padding: 0 17px; border: 0; border-radius: 9px; background: none; font-weight: 600; cursor: pointer; }
	.tray button:hover:not(:disabled), .tray :global(.tool:hover) { background: var(--color-paper-deep); }
	.tray button:disabled { opacity: 0.45; cursor: not-allowed; }
	.tray :global(svg) { color: var(--color-wax); }
	.cut { width: 1.5px; margin: 8px 4px; background: var(--rule); }
	.side { display: none; }

	@media (min-width: 700px) {
		.page { padding: 44px 54px 60px; border-radius: 4px; }
		.page > :global(.block.full) { margin-inline: -54px; }
	}
	/* Room for both sides of the card at once. */
	@media (min-width: 1180px) {
		.table { grid-template-columns: minmax(0, 820px) 290px; padding-inline: 20px; }
		.side {
			display: block; align-self: start; position: sticky; top: 64px; max-height: calc(100dvh - 76px); overflow-y: auto; padding: 4px 6px 40px;
			color: var(--cream); --color-pencil: var(--cream-2); --color-paper-deep: var(--desk-2); --color-ink: var(--cream); --color-wax: #d9b96a; --wax-hot: #f5efe1; --rule: var(--desk-line);
		}
		.side :global(:is(select, input)) { color-scheme: dark; }
		.tray { padding-right: 312px; }
	}
	@media (max-width: 699px) {
		.bar { padding: 0 8px; }
		.bar .d-btn { padding: 0 14px; }
		.table { padding-bottom: 96px; }
		.tray > div { width: 100%; margin: 0; padding: 2px 4px calc(2px + env(safe-area-inset-bottom)); border-width: 1.5px 0 0; border-radius: 0; box-shadow: none; }
		.tray button, .tray :global(.tool) { flex: 1; flex-direction: column; justify-content: center; gap: 2px; min-height: 58px; padding: 0; font-size: 14px; font-weight: 500; }
		.cut { display: none; }
	}
</style>
