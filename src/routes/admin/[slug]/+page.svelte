<script>
	import { onDestroy, untrack } from 'svelte';
	import { beforeNavigate, goto } from '$app/navigation';
	import Ask from '#lib/components/admin/Ask.svelte';
	import CoverPicker from '#lib/components/admin/CoverPicker.svelte';
	import BlockEditor from '#lib/components/admin/BlockEditor.svelte';
	import StoryBlocks from '#lib/components/StoryBlocks.svelte';
	import { blockId, photoLocation } from '#lib/blocks.js';
	import { createAutosave } from '#lib/client/autosave.js';
	import { listenForUploads } from '#lib/client/uploads.js';
	import { contentOf } from '#lib/story-save.js';
	import { parseCoordsInput } from '#lib/coords.js';

	/** @type {{ data: { story: import('#lib/types.js').Story, defaultVisibility: 'public' | 'private' }, form?: any }} */
	let { data, form } = $props();

	// Pending coords input — bound to the textbox in the frontmatter. We parse
	// on every keystroke for live feedback but only commit on the Apply
	// button so an in-progress paste doesn't mark the story dirty.
	let coordsInput = $state('');
	let coordsParsed = $derived(coordsInput.trim() ? parseCoordsInput(coordsInput) : null);
	let coordsInputError = $derived(coordsInput.trim() && !coordsParsed);

	function applyCoords() {
		if (!coordsParsed) return;
		story.coords = { lat: coordsParsed.lat, lon: coordsParsed.lon };
		coordsInput = '';
	}

	function clearCoords() {
		story.coords = undefined;
	}

	// Local mutable copy. We intentionally snapshot data.story once — saving
	// stays within this page, so we don't need to react to data updates.
	// svelte-ignore state_referenced_locally
	let story = $state(structuredClone(data.story));

	// A photo in the story that knows where it was taken: offered as the story's
	// location while the story has none. The place name is filled in only when
	// the Location field is empty.
	const photoPlace = $derived(story.coords ? null : photoLocation(story));
	let namingPlace = $state(false);
	async function usePhotoLocation() {
		const at = photoPlace;
		if (!at) return;
		story.coords = { lat: at.lat, lon: at.lon };
		if ((story.location || '').trim()) return;
		namingPlace = true;
		try {
			const res = await fetch(`/admin/api/reverse-geocode?lat=${at.lat}&lon=${at.lon}`);
			const name = res.ok ? (await res.json()).name : null;
			if (name && !(story.location || '').trim()) story.location = name;
		} catch {
			// The coordinates are set; the name can be typed.
		} finally {
			namingPlace = false;
		}
	}
	let preview = $state(false);
	let error = $state('');

	// ── What is saved ────────────────────────────────────────────────────────
	// A draft saves itself while it's being written. A story that has been
	// posted doesn't: its changes wait for the Save button, so half a sentence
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
	/** The Save or Post button's own request is on its way. */
	let sending = $state(false);
	let phase = $state(/** @type {import('#lib/client/autosave.js').Phase} */ ('saved'));
	let online = $state(true);
	/** Somebody else's version, when ours couldn't be saved over it. @type {{ updatedAt: string, draft: boolean, visibility: 'public' | 'private', pressed: boolean } | null} */
	let conflict = $state(null);
	/** Uploads still on their way. */
	let uploads = $state(0);
	listenForUploads((change) => (uploads += change));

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

	let contentUnsaved = $derived(content !== savedContent);
	let audienceChanged = $derived(
		stored.draft !== !!story.draft || (!story.draft && stored.visibility !== visibilityNow(story))
	);
	let dirty = $derived(contentUnsaved || audienceChanged);
	/** Work that leaving would lose. An audience picked for a draft but not posted isn't. */
	let atRisk = $derived(stored.draft ? contentUnsaved : dirty);

	const TROUBLE = 'Not saved yet. Trying again…';
	const OFFLINE = "You're offline. Not saved yet, so keep this tab open.";
	/** The one line that says where things stand. */
	let saveLine = $derived.by(() => {
		if (sending) return stored.draft ? 'Posting…' : 'Saving…';
		if (stored.draft) {
			if (phase === 'retrying') return online ? TROUBLE : OFFLINE;
			if (phase === 'paused') return 'Not saved';
			if (phase !== 'saved' || contentUnsaved) return 'Saving…';
			return savedAt ? `Draft saved ${savedAt}` : 'Draft. Saves as you write.';
		}
		if (dirty) return 'Unsaved changes';
		return savedAt ? `Saved ${savedAt}` : 'All changes saved';
	});
	let saveTrouble = $derived(stored.draft ? !sending && (phase === 'retrying' || phase === 'paused') : dirty && !sending);

	// Tags are typed as one comma-separated line; the story keeps them as a list.
	// svelte-ignore state_referenced_locally
	let tagsInput = $state((data.story.tags || []).join(', '));
	function applyTags() {
		const seen = new Set();
		story.tags = tagsInput
			.split(',')
			.map((t) => t.trim())
			.filter((t) => t && !seen.has(t.toLowerCase()) && seen.add(t.toLowerCase()));
	}

	// One control for who can see the story. Draft leaves the visibility it
	// already has alone; Private and Public both publish.
	let status = $derived(story.draft ? 'draft' : story.visibility === 'private' ? 'private' : 'public');
	/** @param {'draft' | 'private' | 'public'} next */
	function setStatus(next) {
		if (next === 'draft') {
			story.draft = true;
			// Trying Public and thinking better of it leaves no trace.
			story.visibility = stored.visibility;
		} else {
			story.draft = false;
			story.visibility = next;
		}
	}
	// True while an unsaved change would put the story in public for the first time.
	let goingPublic = $derived(status === 'public' && (stored.draft || stored.visibility === 'private'));

	// The date box empties while a date is being typed. The server keeps the
	// last good one; leaving the box empty puts that back here too.
	// svelte-ignore state_referenced_locally
	let lastDate = data.story.date;
	$effect(() => {
		if (story.date) lastDate = story.date;
	});

	// ── Undo ─────────────────────────────────────────────────────────────────
	// Removing something just happens, and can be taken back. Nothing removed
	// from a story deletes its file, so there is always something to put back.
	/** @type {{ did: string, undo: () => void } | null} */
	let undoable = $state.raw(null);
	/** @type {ReturnType<typeof setTimeout> | undefined} */
	let undoTimer;
	const UNDO_MS = 20_000;
	/** @param {string} did @param {() => void} undo */
	function offerUndo(did, undo) {
		undoable = { did, undo };
		undoSoonGone();
	}
	function undoSoonGone() {
		clearTimeout(undoTimer);
		undoTimer = setTimeout(() => (undoable = null), UNDO_MS);
	}
	function closeUndo() {
		clearTimeout(undoTimer);
		undoable = null;
	}
	function takeBack() {
		const last = undoable;
		closeUndo();
		last?.undo();
	}
	onDestroy(() => clearTimeout(undoTimer));

	/** @param {import('#lib/types.js').Block['type']} type */
	function addBlock(type) {
		const id = blockId();
		const newBlock = (() => {
			switch (type) {
				case 'text': return { type, id, body: '' };
				case 'photo': return { type, id, imageId: '', caption: '', alt: '', size: 'inline', aspect: '4/5' };
				case 'diptych': return { type, id, left: { imageId: '' }, right: { imageId: '' }, caption: '', aspect: '4/5' };
				case 'dump': return { type, id, photos: [], caption: '', size: 'wide', rowSize: 'm', slideshowSeconds: 5 };
				case 'pull': return { type, id, body: '' };
				case 'aside': return { type, id, body: '', label: '' };
				case 'divider': return { type, id, place: '', date: '' };
				case 'heading': return { type, id, body: '' };
				case 'code': return { type, id, body: '', caption: '' };
			}
		})();
		story.blocks = [...story.blocks, /** @type {any} */ (newBlock)];
	}

	function updateBlock(/** @type {number} */ i, /** @type {any} */ block) {
		story.blocks = story.blocks.map((b, idx) => (idx === i ? block : b));
	}

	function removeBlock(/** @type {number} */ i) {
		const gone = story.blocks[i];
		story.blocks = story.blocks.filter((_, idx) => idx !== i);
		offerUndo('Block removed', () => {
			story.blocks = story.blocks.toSpliced(i, 0, gone);
		});
	}

	/** An Undo for something done inside a block. @param {string} id @param {string} did @param {(now: any) => any} undo */
	function offerBlockUndo(id, did, undo) {
		offerUndo(did, () => {
			story.blocks = story.blocks.map((b) => (b.id === id ? undo(b) : b));
		});
	}

	function moveBlock(/** @type {number} */ i, /** @type {-1 | 1} */ dir) {
		const j = i + dir;
		if (j < 0 || j >= story.blocks.length) return;
		const arr = [...story.blocks];
		[arr[i], arr[j]] = [arr[j], arr[i]];
		story.blocks = arr;
	}

	// ── Saving ───────────────────────────────────────────────────────────────
	/** @type {Ask | undefined} */
	let asker = $state();

	/**
	 * Going public can't be fully undone: once photos have been fetched or
	 * cached, making the story private later doesn't recall those copies.
	 * Ask before a private story becomes public, and before any public
	 * publish on a site whose new stories default to private.
	 */
	async function okToGoPublic() {
		const wasPublic = !stored.draft && stored.visibility !== 'private';
		const willBePublic = !story.draft && story.visibility !== 'private';
		if (wasPublic || !willBePublic) return true;
		if (stored.visibility !== 'private' && data.defaultVisibility !== 'private') return true;
		return !!(await asker?.ask({
			title: 'Post this story publicly?',
			body:
				'Anyone will be able to read it and see its photos. If you make it private again later, ' +
				'copies that were already fetched or cached can stay reachable for a while to anyone who has their exact address.',
			yes: 'Post publicly',
			no: 'Not yet'
		}));
	}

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
			res = await fetch(`/admin/${data.story.slug}/save`, {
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
			savedAt = new Date().toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
			return { ok: true };
		}
		if (res.status === 409 && answer?.current) return { ok: false, why: 'conflict', current: answer.current };
		if (res.status === 401) {
			return { ok: false, why: 'refused', message: "You've been signed out, so this isn't saved. Sign in again in another tab, then come back and try again." };
		}
		if (res.status === 404) {
			return { ok: false, why: 'refused', message: "This story was deleted somewhere else, so it can't be saved. Copy anything you want to keep." };
		}
		// Anything else in the 400s will be refused the same way next time.
		if (res.status >= 400 && res.status < 500 && res.status !== 408 && res.status !== 429) {
			return { ok: false, why: 'refused', message: answer?.message || `The server refused this save (${res.status}).` };
		}
		return { ok: false, why: 'unreachable' };
	}

	/** @param {import('#lib/types.js').Story} current @param {boolean} pressed */
	function noteConflict(current, pressed) {
		conflict = { updatedAt: current.updatedAt, draft: !!current.draft, visibility: visibilityNow(current), pressed };
	}

	/** What the autosave calls. @param {string} doc */
	async function sendDraft(doc) {
		const sent = await send({ ...JSON.parse(doc), autosave: true });
		if (sent.ok) {
			savedContent = doc;
			error = '';
			return { ok: /** @type {const} */ (true) };
		}
		if (sent.why === 'conflict') noteConflict(sent.current, false);
		if (sent.why === 'refused') error = sent.message;
		return { ok: /** @type {const} */ (false), retry: sent.why === 'unreachable' };
	}

	/** The button: post a draft, or save a story that has been posted. */
	async function save() {
		if (sending || conflict) return;
		if (stored.draft && story.draft) {
			await autosave.flush(); // nothing to post, just the draft's own content
			return;
		}
		if (!(await okToGoPublic())) return;
		sending = true;
		error = '';
		const wasDraft = stored.draft;
		let held = false; // whether the autosave was paused here
		try {
			if (wasDraft) {
				// Everything written goes up as a draft first. What is posted is
				// exactly that; words typed after the button wait for Save.
				if (!(await autosave.flush())) {
					if (!conflict && !error) error = "Not posted: the server can't be reached. Your draft is still here; try again in a moment.";
					return;
				}
				await autosave.pause();
				held = true;
			}
			const doc = wasDraft ? savedContent : content;
			const audience = { draft: !!story.draft, visibility: visibilityNow(story) };
			const sent = await send({ ...JSON.parse(doc), ...audience });
			if (sent.ok) {
				savedContent = doc;
				stored = audience;
			} else if (sent.why === 'conflict') {
				noteConflict(sent.current, true);
			} else {
				error =
					sent.why === 'refused'
						? sent.message
						: wasDraft
							? "No answer from the server, so this may not be posted yet. Press Post again in a moment."
							: "Not saved: the server can't be reached. Your changes are still here; try again in a moment.";
			}
		} finally {
			sending = false;
			if (stored.draft && !conflict) {
				if (!wasDraft) autosave.resume(savedContent); // it has just become a draft
				else if (held) autosave.resume();
			}
		}
	}

	/** Try again after the server refused a draft. */
	function tryAgain() {
		error = '';
		if (stored.draft) autosave.resume();
		else save();
	}

	/** The story was saved elsewhere too, and this version should win. */
	function keepMine() {
		if (!conflict) return;
		const { pressed, ...theirs } = conflict;
		baseUpdatedAt = theirs.updatedAt;
		stored = { draft: theirs.draft, visibility: theirs.visibility };
		savedContent = ''; // not known; certainly not ours
		conflict = null;
		if (stored.draft) {
			autosave.resume(savedContent);
		} else if (!pressed) {
			// It was a draft here and has been posted since. Ours now waits for
			// the Save button like any posted story's changes.
			story.draft = false;
			story.visibility = stored.visibility;
		}
		if (pressed) save();
	}

	/** …or the other version should. */
	function openTheirs() {
		leaving = true;
		location.reload();
	}

	// ── Leaving ──────────────────────────────────────────────────────────────
	let leaving = false;
	const UPLOADING = { title: 'Photos are still uploading', body: "Leaving now drops the ones that haven't finished.", yes: 'Leave anyway', no: 'Stay' };

	// Links within the site don't reload the page, so the browser's own
	// "leave this page?" never sees them.
	beforeNavigate((navigation) => {
		if (leaving || navigation.willUnload || (!atRisk && !uploads)) return;
		navigation.cancel();
		leave(navigation);
	});
	/** @param {import('$app/navigation').BeforeNavigate} navigation */
	async function leave(navigation) {
		if (uploads && !(await asker?.ask(UPLOADING))) return;
		if (stored.draft ? !(await autosave.flush()) : atRisk) {
			const go = await asker?.ask({
				title: 'Leave without saving?',
				body: stored.draft
					? "The last changes to this draft haven't reached the server. If you leave now, they're lost."
					: "This story has changes you haven't saved. If you leave now, they're lost.",
				yes: 'Leave without saving',
				no: 'Stay',
				danger: true
			});
			if (!go) return;
		}
		leaving = true;
		if (navigation.type === 'popstate' && navigation.delta) history.go(navigation.delta);
		else if (navigation.to) await goto(navigation.to.url, { refreshAll: true }).finally(() => (leaving = false));
	}

	// Closing the tab, reloading, following a link to another site. The photos
	// of a bulk upload are lost to the story if it goes before they're in it.
	function handleBeforeUnload(/** @type {BeforeUnloadEvent} */ e) {
		if (leaving || (!atRisk && !uploads)) return;
		if (stored.draft) autosave.flush();
		e.preventDefault();
	}

	// Switching tabs or putting the laptop to sleep: don't sit on unsaved words.
	function handleVisibility() {
		if (document.visibilityState === 'hidden' && stored.draft) autosave.flush();
	}

	/** @type {HTMLFormElement | undefined} */
	let deleteForm = $state();
	async function deleteStory(/** @type {SubmitEvent} */ e) {
		if (leaving) return;
		e.preventDefault();
		const go = await asker?.ask({
			title: 'Delete this story?',
			body: "Every photo, recording and clip in it goes too. This can't be undone.",
			yes: 'Delete story',
			no: 'Keep it',
			danger: true
		});
		if (!go) return;
		await autosave.pause();
		leaving = true;
		deleteForm?.requestSubmit();
	}

	function handleKeydown(/** @type {KeyboardEvent} */ e) {
		if ((e.metaKey || e.ctrlKey) && e.key === 's') {
			e.preventDefault();
			// On a draft this never posts, whatever is picked: only the button does.
			if (stored.draft) autosave.flush();
			else if (dirty) save();
		}
	}
</script>

<svelte:window
	onkeydown={handleKeydown}
	onbeforeunload={handleBeforeUnload}
	onoffline={() => (online = false)}
	ononline={() => { online = true; autosave.retryNow(); }}
/>
<svelte:document onvisibilitychange={handleVisibility} />

<svelte:head><title>Editing {story.title || 'a story'} — Admin</title></svelte:head>

{#snippet addButtons()}
	<button type="button" onclick={() => addBlock('text')}>¶ Text</button>
	<button type="button" onclick={() => addBlock('photo')}>📷 Photo</button>
	<button type="button" onclick={() => addBlock('diptych')}>▢▢ Diptych</button>
	<button type="button" onclick={() => addBlock('dump')}>▦▦ Photo dump</button>
	<button type="button" onclick={() => addBlock('pull')}>" Pull-quote</button>
	<button type="button" onclick={() => addBlock('aside')}>✎ Aside</button>
	<button type="button" onclick={() => addBlock('heading')}>H Heading</button>
	<button type="button" onclick={() => addBlock('code')}>&lt;/&gt; Code</button>
	<button type="button" onclick={() => addBlock('divider')}>◯ Divider</button>
{/snippet}

<div class="editor">
	<!-- Stays in view however long the story is, so Save is never a scroll away. -->
	<div class="bar">
		<a href="/admin" class="back">← all stories</a>
		<span class="state" class:unsaved={saveTrouble}>{saveLine}</span>
		<div class="bar-actions">
			<a class="btn ghost" href={`/stories/${data.story.slug}`} target="_blank" rel="noopener" onpointerdown={() => { if (stored.draft) autosave.flush(); }}>{stored.draft ? 'View draft' : 'View'} ↗</a>
			<button type="button" class="btn ghost" onclick={() => (preview = !preview)}>{preview ? 'Edit' : 'Preview'}</button>
			<!-- A draft has nothing to press until it is to be posted. -->
			{#if !stored.draft}
				<button type="button" class="btn primary" disabled={!dirty || sending || !!conflict} onclick={() => save()}>
					{sending ? 'Saving…' : 'Save'}
				</button>
			{:else if status !== 'draft'}
				<button type="button" class="btn primary" disabled={sending || !!conflict} onclick={() => save()}>
					{sending ? 'Posting…' : status === 'private' ? 'Post to members' : 'Post publicly'}
				</button>
			{/if}
		</div>
	</div>

	<!-- Said out loud only when something is wrong, not at every save. -->
	<p class="sr-only" role="status">{stored.draft && phase === 'retrying' ? saveLine : ''}</p>

	{#if conflict}
		<div class="err-banner" role="alert">
			<p>
				{#if conflict.draft === stored.draft}
					This story was also changed somewhere else, probably on your phone, so saving has stopped here.
				{:else if conflict.draft}
					This story was turned back into a draft somewhere else, probably on your phone, so saving has stopped here.
				{:else}
					This story has been posted since you opened it, so saving has stopped here.
				{/if}
				Opening the other version drops what you changed here since.
			</p>
			<div class="err-actions">
				<button type="button" onclick={openTheirs}>Open the other version</button>
				<button type="button" onclick={keepMine}>Keep this one</button>
			</div>
		</div>
	{:else if error}
		<div class="err-banner" role="alert">
			<p>{error}</p>
			{#if stored.draft ? phase === 'paused' : dirty}
				<div class="err-actions"><button type="button" onclick={tryAgain}>Try again</button></div>
			{/if}
		</div>
	{/if}

	<header class="editor-head">
		<div class="title-area">
			<input
				class="title-input display"
				placeholder="Untitled"
				bind:value={story.title}
			/>
			<div class="frontmatter">
				<label class="inline">
					<span>Date</span>
					<input type="date" bind:value={story.date} onblur={() => { if (!story.date) story.date = lastDate; }} />
				</label>
				<label class="inline">
					<span>Location</span>
					<input bind:value={story.location} placeholder="Lisbon, PT" />
				</label>
			</div>

			<fieldset class="status">
				<legend>Who can see it</legend>
				<div class="segments">
					{#each [['draft', 'Draft'], ['private', 'Private'], ['public', 'Public']] as [value, label]}
						<label class:on={status === value}>
							<input type="radio" name="status" {value} checked={status === value} onchange={() => setStatus(/** @type {any} */ (value))} />
							{label}
						</label>
					{/each}
				</div>
				<p class="status-note">
					{#if status === 'draft'}
						{stored.draft ? 'Only you, and it saves itself. Choose Private or Public when you want to post it.' : 'Only you, once you save.'}
					{:else if stored.draft && status === 'private'}
						Still a draft. Posting it shows it to the members you've invited.
					{:else if stored.draft}
						Still a draft. Once you post it, anyone can read it. Making it private again later can't
						recall copies of it or its photos that were already fetched or cached.
					{:else if status === 'private'}
						Published to the members you've invited.
					{:else if goingPublic}
						Anyone, once you save. Making it private again later can't recall copies of it or its
						photos that were already fetched or cached.
					{:else}
						Anyone.
					{/if}
				</p>
			</fieldset>

			<div class="coords">
				<span class="coords-label">Coords</span>
				<div class="coords-row">
					{#if story.coords}
						<a
							class="coords-current"
							href={`https://www.openstreetmap.org/?mlat=${story.coords.lat}&mlon=${story.coords.lon}#map=16/${story.coords.lat}/${story.coords.lon}`}
							target="_blank"
							rel="noopener noreferrer"
							title="Open in OpenStreetMap"
						>
							📍 {story.coords.lat.toFixed(6)}, {story.coords.lon.toFixed(6)}
						</a>
						<button type="button" class="btn-mini ghost" onclick={clearCoords}>Clear</button>
					{:else}
						<span class="coords-empty">No coords. Story won't appear on /map.</span>
					{/if}
				</div>
				{#if photoPlace}
					<div class="coords-row">
						<button type="button" class="btn-mini" onclick={usePhotoLocation}>📍 Use the photo's location</button>
						<span class="coords-empty">{photoPlace.lat.toFixed(4)}, {photoPlace.lon.toFixed(4)}, from a photo in this story</span>
					</div>
				{:else if namingPlace}
					<p class="coords-feedback hint">Looking up the place name…</p>
				{/if}
				<div class="coords-row">
					<input
						class="coords-input"
						bind:value={coordsInput}
						placeholder="39.618852, -104.9039125 or 85FQJ39W+GC"
						class:invalid={coordsInputError}
					/>
					<button
						type="button"
						class="btn-mini primary"
						disabled={!coordsParsed}
						onclick={applyCoords}
					>
						{story.coords ? 'Replace' : 'Set'}
					</button>
				</div>
				{#if coordsParsed}
					<p class="coords-feedback ok">
						✓ {coordsParsed.source === 'pluscode' ? 'Plus Code →' : 'lat/lon →'}
						{coordsParsed.lat.toFixed(6)}, {coordsParsed.lon.toFixed(6)}
					</p>
				{:else if coordsInputError}
					<p class="coords-feedback err">
						Couldn't parse. Use "lat, lon" (39.62, -104.90) or a full Plus Code like 85FPJ39W+GC.
					</p>
				{:else}
					<p class="coords-feedback hint">
						Right-click a spot on Google Maps to copy either format.
					</p>
				{/if}
			</div>
			<label class="block-label">
				<span>Summary</span>
				<textarea rows="2" bind:value={story.summary} placeholder="A sentence or two." ></textarea>
			</label>
			<label class="block-label tags-label">
				<span>Tags <span class="optional">separated by commas</span></span>
				<input bind:value={tagsInput} oninput={applyTags} placeholder="taiwan, trains, food" autocomplete="off" />
			</label>
		</div>
	</header>

	{#if preview}
		<div class="preview-area">
			<StoryBlocks blocks={story.blocks} />
		</div>
	{:else}
		<div class="grid">
			<aside class="side">
				<section class="panel">
					<h3 class="panel-title">Cover photo</h3>
					<CoverPicker
						imageId={story.coverImageId || ''}
						focus={story.coverFocus ?? { x: 0.5, y: 0.5 }}
						slug={story.slug}
						onChange={(id) => (story.coverImageId = id)}
						onFocusChange={(f) => (story.coverFocus = f)}
					/>
				</section>
			</aside>

			<main class="blocks">
				{#if story.blocks.length === 0}
					<div class="blocks-empty hand">No blocks yet. Add the first one below.</div>
				{/if}
				{#each story.blocks as block, i (block.id)}
					<BlockEditor
						{block}
						slug={story.slug}
						index={i}
						total={story.blocks.length}
						onUpdate={(b) => updateBlock(i, b)}
						onRemove={() => removeBlock(i)}
						onMove={(d) => moveBlock(i, d)}
						onUndoable={(did, undo) => offerBlockUndo(block.id, did, undo)}
					/>
				{/each}

				<!-- New blocks land at the end, so the buttons that add them live there too. -->
				<section class="add-row" aria-label="Add a block">
					<h3 class="panel-title">Add a block</h3>
					<div class="add-grid">{@render addButtons()}</div>
				</section>
			</main>
		</div>

		<section class="delete-zone">
			<form method="POST" action="?/delete" bind:this={deleteForm} onsubmit={deleteStory}>
				<button type="submit" class="btn danger">Delete story</button>
			</form>
			<p>Removes the story and every photo, recording and clip in it. This can't be undone.</p>
		</section>
	{/if}

	<!-- The region is always here, so what appears in it is announced. -->
	<div class="undo" role="status">
		{#if undoable}
			<!-- svelte-ignore a11y_no_static_element_interactions -->
			<div class="undo-slip" onpointerenter={() => clearTimeout(undoTimer)} onpointerleave={undoSoonGone} onfocusin={() => clearTimeout(undoTimer)} onfocusout={undoSoonGone}>
				<span>{undoable.did}</span>
				<button type="button" class="undo-btn" onclick={takeBack}>Undo</button>
				<button type="button" class="undo-x" onclick={closeUndo} aria-label="Dismiss">×</button>
			</div>
		{/if}
	</div>
</div>

<Ask bind:this={asker} />

<style>
	.editor { padding-bottom: 4rem; }
	.bar {
		position: sticky;
		top: 0;
		z-index: 20;
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 0.5rem 1rem;
		padding: 0.6rem 0;
		margin-bottom: 1rem;
		background: var(--color-paper);
		border-bottom: 1px solid var(--color-pencil-soft);
	}
	.state {
		font-family: var(--font-mono);
		font-size: 0.72rem;
		letter-spacing: 0.06em;
		color: var(--color-pencil);
	}
	.state.unsaved { color: var(--color-wax); }
	.bar-actions { display: flex; gap: 0.5rem; margin-left: auto; }
	.bar-actions a { text-decoration: none; }

	.editor-head {
		padding-bottom: 1.5rem;
		border-bottom: 1px dashed var(--color-pencil-soft);
		margin-bottom: 1.5rem;
	}
	.back {
		font-family: var(--font-mono);
		font-size: 0.72rem;
		letter-spacing: 0.14em;
		text-transform: uppercase;
		color: var(--color-pencil);
		text-decoration: none;
	}
	.back:hover { color: var(--color-wax); }

	.title-input {
		display: block;
		width: 100%;
		background: transparent;
		border: none;
		font-size: clamp(2rem, 5vw, 3rem);
		font-family: var(--font-display);
		font-style: italic;
		font-weight: 500;
		color: var(--color-ink);
		line-height: 1.1;
		padding: 0.2rem 0;
		letter-spacing: -0.01em;
	}
	.title-input:focus { outline: none; border-bottom: 2px solid var(--color-wax); }

	.frontmatter {
		display: flex; flex-wrap: wrap; gap: 1rem;
		margin: 0.8rem 0 0.6rem;
	}
	.inline {
		display: inline-flex; align-items: center; gap: 0.5rem;
		font-family: var(--font-mono);
		font-size: 0.7rem;
		letter-spacing: 0.12em;
		text-transform: uppercase;
		color: var(--color-pencil);
	}
	.inline input {
		padding: 0.3rem 0.5rem;
		background: var(--color-paper-deep);
		border: 1px solid var(--color-pencil-soft);
		border-radius: 3px;
		font-family: var(--font-body);
		font-size: 0.9rem;
		color: var(--color-ink);
		letter-spacing: normal;
		text-transform: none;
	}

	.status { border: 0; padding: 0; margin: 0.2rem 0 0.8rem; min-width: 0; }
	.status legend {
		padding: 0; margin-bottom: 0.35rem;
		font-family: var(--font-mono); font-size: 0.7rem;
		letter-spacing: 0.12em; text-transform: uppercase; color: var(--color-pencil);
	}
	.segments {
		display: inline-flex;
		border: 1px solid var(--color-pencil-soft);
		border-radius: 3px;
		overflow: hidden;
	}
	.segments label {
		position: relative;
		display: inline-flex; align-items: center;
		min-height: 2.2rem; padding: 0 0.9rem;
		font-family: var(--font-mono); font-size: 0.72rem;
		letter-spacing: 0.12em; text-transform: uppercase;
		color: var(--color-ink); cursor: pointer;
	}
	.segments label + label { border-left: 1px solid var(--color-pencil-soft); }
	.segments label.on { background: var(--color-ink); color: var(--color-paper); }
	.segments label:focus-within { outline: 2px solid var(--color-wax); outline-offset: -2px; }
	/* Still a real radio for the keyboard and screen readers, just not drawn. */
	.segments input { position: absolute; opacity: 0; width: 1px; height: 1px; }
	.status-note { margin: 0.4rem 0 0; font-size: 0.85rem; color: var(--color-pencil); max-width: 40rem; }

	.coords { display: grid; gap: 0.4rem; margin: 0.4rem 0 0.6rem; }
	.coords-label {
		font-family: var(--font-mono); font-size: 0.7rem;
		letter-spacing: 0.12em; text-transform: uppercase; color: var(--color-pencil);
	}
	.coords-row { display: flex; gap: 0.5rem; align-items: center; flex-wrap: wrap; }
	.coords-current {
		font-family: var(--font-mono); font-size: 0.82rem;
		color: var(--color-ink); text-decoration: none;
		border-bottom: 1px dotted var(--color-pencil-soft);
		padding: 0.1rem 0;
	}
	.coords-current:hover { border-bottom-style: solid; }
	.coords-empty { font-family: var(--font-mono); font-size: 0.78rem; color: var(--color-pencil); font-style: italic; }
	.coords-input {
		flex: 1; min-width: 14rem; padding: 0.35rem 0.55rem;
		background: var(--color-paper-deep);
		border: 1px solid var(--color-pencil-soft);
		border-radius: 3px;
		font-family: var(--font-mono); font-size: 0.85rem;
		color: var(--color-ink);
	}
	.coords-input.invalid { border-color: var(--color-wax); }
	.coords-feedback {
		margin: 0; font-family: var(--font-mono); font-size: 0.72rem;
		line-height: 1.4;
	}
	.coords-feedback.ok { color: var(--color-postmark); }
	.coords-feedback.err { color: var(--color-wax); }
	.coords-feedback.hint { color: var(--color-pencil-soft); }
	.btn-mini {
		font-family: var(--font-mono); font-size: 0.68rem;
		letter-spacing: 0.12em; text-transform: uppercase;
		padding: 0.35rem 0.65rem; border-radius: 2px;
		border: 1px solid var(--color-ink-soft); background: var(--color-paper);
		color: var(--color-ink); cursor: pointer;
	}
	.btn-mini.primary { background: var(--color-wax); color: var(--color-paper); border-color: var(--color-wax); }
	.btn-mini.ghost { background: transparent; color: var(--color-pencil); }
	.btn-mini[disabled] { opacity: 0.4; cursor: not-allowed; }

	.block-label {
		display: grid; gap: 0.3rem;
		font-family: var(--font-mono);
		font-size: 0.7rem;
		letter-spacing: 0.12em;
		text-transform: uppercase;
		color: var(--color-pencil);
	}
	.tags-label { margin-top: 0.8rem; }
	.optional { text-transform: none; letter-spacing: 0; color: var(--color-pencil-soft); }
	.block-label input,
	.block-label textarea {
		padding: 0.55rem 0.7rem;
		background: var(--color-paper-deep);
		border: 1px solid var(--color-pencil-soft);
		border-radius: 3px;
		font-family: var(--font-body);
		font-size: 0.95rem;
		color: var(--color-ink);
		letter-spacing: normal;
		text-transform: none;
		resize: vertical;
	}

	.btn {
		padding: 0.5rem 0.9rem;
		border-radius: 3px;
		font-family: var(--font-mono);
		font-size: 0.72rem;
		letter-spacing: 0.14em;
		text-transform: uppercase;
		cursor: pointer;
		border: 1px solid transparent;
	}
	.btn.primary { background: var(--color-ink); color: var(--color-paper); border-color: var(--color-ink); }
	.btn.primary:hover:not(:disabled) { background: var(--color-wax); border-color: var(--color-wax); }
	.btn.primary:disabled { opacity: 0.5; cursor: not-allowed; }
	.btn.ghost { background: transparent; color: var(--color-ink); border-color: var(--color-pencil-soft); }
	.btn.ghost:hover { border-color: var(--color-ink); }
	.btn.danger {
		background: transparent;
		color: var(--color-wax);
		border-color: var(--color-wax);
	}
	.btn.danger:hover { background: var(--color-wax); color: var(--color-paper); }

	.grid {
		display: grid;
		grid-template-columns: 1fr;
		gap: 1.5rem;
	}
	@media (min-width: 900px) { .grid { grid-template-columns: 18rem 1fr; } }

	.side { display: grid; gap: 1rem; align-content: start; align-self: start; }
	/* Beside a long story the cover stays in reach, just under the save bar. */
	@media (min-width: 900px) { .side { position: sticky; top: 4.2rem; } }
	.panel {
		background: var(--color-paper-deep);
		border-radius: 4px;
		padding: 1rem;
	}
	.panel-title {
		font-family: var(--font-mono);
		font-size: 0.7rem;
		letter-spacing: 0.16em;
		text-transform: uppercase;
		color: var(--color-pencil);
		margin: 0 0 0.7rem;
	}
	.add-row {
		margin-top: 1rem;
		padding: 1rem;
		border: 1px dashed var(--color-pencil-soft);
		border-radius: 4px;
	}
	.add-grid {
		display: grid;
		grid-template-columns: repeat(auto-fill, minmax(8.5rem, 1fr));
		gap: 0.5rem;
	}
	.delete-zone {
		display: flex; flex-wrap: wrap; align-items: center; gap: 0.6rem 1rem;
		margin-top: 3rem; padding-top: 1.2rem;
		border-top: 1px dashed var(--color-wax);
	}
	.delete-zone p { margin: 0; font-size: 0.85rem; color: var(--color-pencil); }
	.add-grid button {
		padding: 0.6rem 0.4rem;
		background: var(--color-paper);
		border: 1px solid var(--color-pencil-soft);
		border-radius: 3px;
		font-family: var(--font-body);
		font-size: 0.85rem;
		color: var(--color-ink);
		cursor: pointer;
		text-align: left;
	}
	.add-grid button:hover { border-color: var(--color-ink); }

	.blocks-empty {
		text-align: center;
		padding: 3rem 1rem;
		color: var(--color-pencil);
		font-size: 1.4rem;
		background: var(--color-paper-deep);
		border-radius: 4px;
	}

	.preview-area {
		background: var(--color-paper);
		padding: 2rem 1rem 3rem;
		border: 1px dashed var(--color-pencil-soft);
		border-radius: 4px;
	}

	.err-banner {
		padding: 0.6rem 1rem;
		border-radius: 3px;
		margin-bottom: 1rem;
		font-family: var(--font-mono);
		font-size: 0.78rem;
		letter-spacing: 0.06em;
	}
	.err-banner { background: var(--color-wax); color: var(--color-paper); }
	.err-banner p { margin: 0; line-height: 1.5; }
	.err-actions { display: flex; flex-wrap: wrap; gap: 0.5rem; margin-top: 0.6rem; }
	.err-actions button {
		min-height: 2.4rem; padding: 0 0.9rem;
		background: var(--color-paper); color: var(--color-ink);
		border: 0; border-radius: 3px;
		font: inherit; cursor: pointer;
	}
	.err-actions button:focus-visible { outline: 2px solid var(--color-paper); outline-offset: 2px; }

	.undo {
		position: fixed; z-index: 30;
		left: 0; right: 0; bottom: max(1rem, env(safe-area-inset-bottom));
		display: flex; justify-content: center;
		pointer-events: none;
	}
	.undo-slip {
		pointer-events: auto;
		display: flex; align-items: center; gap: 0.3rem;
		max-width: calc(100vw - 2rem);
		padding: 0.3rem 0.3rem 0.3rem 1rem;
		background: var(--color-ink); color: var(--color-paper);
		border-radius: 4px;
		box-shadow: 0 6px 20px rgba(27, 26, 22, 0.3);
	}
	.undo-slip button {
		min-height: 2.5rem; min-width: 2.5rem;
		background: transparent; color: inherit;
		border: 0; border-radius: 3px; cursor: pointer;
	}
	.undo-slip button:focus-visible { outline: 2px solid currentColor; outline-offset: -2px; }
	.undo-btn { padding: 0 0.8rem; font-family: var(--font-mono); font-size: 0.78rem; letter-spacing: 0.08em; text-decoration: underline; text-underline-offset: 0.2em; }
	.undo-x { font-size: 1.2rem; }
</style>
