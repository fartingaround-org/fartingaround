<script>
	import { refreshAll } from '$app/navigation';
	import { page } from '$app/state';
	import { act } from '#lib/client/act.js';
	import Sheet from '#lib/components/desk/Sheet.svelte';
	import Slip, { createSlip } from '#lib/components/desk/Slip.svelte';
	import Stamp from '#lib/components/desk/Stamp.svelte';
	import { ago } from '#lib/format.js';

	/** @type {{ data: import('./$types').PageData }} */
	let { data } = $props();
	/** @typedef {import('#lib/server/readers.js').Contact} Contact */
	const inside = $derived(data.contacts.filter((c) => c.status !== 'banned'));
	const out = $derived(data.contacts.filter((c) => c.status === 'banned'));

	const SEES = /** @type {const} */ ([
		['member', 'private', 'Members’ stories too', 'And they can comment'],
		['commenter', 'public', 'Only what everyone sees', 'But they can comment']
	]);

	const slip = createSlip();
	/** @typedef {{ what: 'invite' } | { what: 'link' | 'details' | 'out' | 'remove', who: Contact }} Card */
	/** The card pulled up over the page. @type {Card | null} */
	let sheet = $state.raw(null);
	/** A link just made. It is shown this once. @type {{ name: string, url: string, expiresAt: string } | null} */
	let made = $state.raw(null);
	let copied = $state('');
	let sending = $state(false);
	let problem = $state('');
	let name = $state('');

	/** @param {Card} to */
	function open(to) {
		problem = copied = '';
		name = '';
		made = null;
		sheet = to;
	}
	function close() {
		sheet = null;
		made = null;
	}
	/** @param {string} action @param {Record<string, string>} fields */
	async function send(action, fields) {
		if (sending) return null;
		sending = true;
		problem = '';
		const sent = await act(`/admin/readers?/${action}`, fields);
		if (sent.ok) await refreshAll();
		else problem = sent.error;
		sending = false;
		return sent.ok ? (sent.data ?? {}) : null;
	}
	/** Runs the sheet's form. @param {string} action @param {(data: any, f: Record<string, string>) => void} then */
	const submit = (action, then) => async (/** @type {SubmitEvent & { currentTarget: HTMLFormElement }} */ e) => {
		e.preventDefault();
		const f = /** @type {Record<string, string>} */ (Object.fromEntries(new FormData(e.currentTarget)));
		const answer = await send(action, f);
		if (answer) then(answer, f);
	};

	/** @param {Contact} c @param {'member' | 'commenter'} role */
	async function setRole(c, role) {
		if (!(await send('role', { id: c.id, role }))) return slip.show(problem);
		slip.show(role === 'member' ? `${c.displayName} can read members’ stories now.` : `${c.displayName} sees only what everyone sees now.`, () => setRole(c, role === 'member' ? 'commenter' : 'member'));
	}
	/** @param {Contact} c */
	async function letBack(c) {
		if (!(await send('unban', { id: c.id }))) return slip.show(problem);
		// Everything that got them in went when they were shut out.
		open({ what: 'link', who: { ...c, status: 'invited', linkExpiresAt: null } });
	}
	async function copy() {
		if (!made) return;
		try {
			await navigator.clipboard.writeText(made.url);
			copied = 'Copied.';
		} catch {
			copied = 'Select it and copy it by hand.';
		}
	}
	const until = (/** @type {string} */ iso) => new Date(iso).toLocaleDateString(undefined, { weekday: 'long', month: 'long', day: 'numeric' });

	/** @param {Contact} c */
	function seen(c) {
		if (c.status === 'invited') return c.linkExpiresAt ? `hasn’t used their link yet, good until ${until(c.linkExpiresAt)}` : 'has no link that works';
		return `${c.lastSeenAt ? `here ${ago(c.lastSeenAt)}` : 'hasn’t been back'}${c.sessions === 0 ? ', signed out' : c.sessions > 1 ? `, on ${c.sessions} devices` : ''}${c.linkExpiresAt ? ', new link not used yet' : ''}`;
	}
</script>

<svelte:head><title>People · {page.data.site.name}</title></svelte:head>

{#snippet roles(/** @type {'member' | 'commenter'} */ now)}
	<fieldset class="d-stamps">
		<legend class="d-hidden">What they can see</legend>
		{#each SEES as [role, kind, what, and] (role)}
			<label class="d-pick"><input type="radio" name="role" value={role} checked={role === now} /><span><Stamp {kind} w={44} quiet /><span><b>{what}</b><small>{and}</small></span></span></label>
		{/each}
	</fieldset>
{/snippet}

{#snippet row(/** @type {Contact} */ c)}
	<li class="d-row who" class:gone={c.status === 'banned'}>
		<Stamp kind={c.status === 'banned' ? 'draft' : c.role === 'member' ? 'private' : 'public'} w={44} quiet />
		<div class="t">
			<b>{c.displayName}</b>
			<span class="d-fact">{c.status === 'banned' ? 'Shut out. Can’t sign in' : `${c.role === 'member' ? 'Sees members’ stories' : 'Sees what everyone sees, can comment'}, ${seen(c)}`}</span>
			{#if c.note}<p class="d-hand">{c.note}</p>{/if}
		</div>
		<div class="d-acts">
			{#if c.status === 'banned'}
				<button type="button" class="d-link" disabled={sending} onclick={() => letBack(c)}>Let them back in</button>
				<button type="button" class="d-link" onclick={() => open({ what: 'remove', who: c })}>Take them off the list</button>
			{:else}
				<button type="button" class="d-link" disabled={sending} onclick={() => setRole(c, c.role === 'member' ? 'commenter' : 'member')}>{c.role === 'member' ? 'Everyone’s stories only' : 'Make a member'}</button>
				<button type="button" class="d-link" onclick={() => open({ what: 'link', who: c })}>New link</button>
				<button type="button" class="d-link" onclick={() => open({ what: 'details', who: c })}>Change</button>
				<button type="button" class="d-link" onclick={() => open({ what: 'out', who: c })}>Shut out</button>
			{/if}
		</div>
	</li>
{/snippet}

<div class="d-room">
	<h1>Who’s let in</h1>
	<div class="top"><button type="button" class="d-btn go" onclick={() => open({ what: 'invite' })}>Let someone in</button></div>
	{#if inside.length}
		<ul class="d-board">{#each inside as c (c.id)}{@render row(c)}{/each}</ul>
	{:else}
		<p class="d-none">Nobody yet. Make someone a link and send it however you usually talk.</p>
	{/if}
	{#if out.length}
		<h2>Shut out</h2>
		<ul class="d-board">{#each out as c (c.id)}{@render row(c)}{/each}</ul>
	{/if}
</div>

{#snippet wrong()}{#if problem}<p class="bad" role="alert">{problem}</p>{/if}{/snippet}

{#if sheet && made}
	<Sheet title="{made.name}’s way in" onclose={close}>
		<p>Send this to {made.name} however you two usually talk. It works once, until {until(made.expiresAt)}, and you won’t see it again.</p>
		<div class="linkbox">
			<input readonly value={made.url} aria-label="Their link" onfocus={(e) => e.currentTarget.select()} />
			<button type="button" class="d-btn" data-first onclick={copy}>Copy</button>
		</div>
		<p class="d-small" role="status">{copied}</p>
		{#snippet foot()}<button type="button" class="d-btn go" onclick={close}>Done</button>{/snippet}
	</Sheet>
{:else if sheet?.what === 'invite'}
	<Sheet title="Let someone in" onclose={close}>
		<form id="card" onsubmit={submit('invite', (d, f) => (made = { name: f.displayName.trim(), ...d.link }))}>
			<label class="d-field"><span>What do you call them?</span><input name="displayName" data-first required maxlength="80" autocomplete="off" value={name} oninput={(e) => (name = e.currentTarget.value)} /></label>
			{@render roles('member')}
			{@render wrong()}
		</form>
		{#snippet foot()}<button class="d-btn go" form="card" disabled={!name.trim() || sending}>Make their link</button>{/snippet}
	</Sheet>
{:else if sheet?.what === 'link'}
	{@const c = sheet.who}
	<Sheet title="A new link for {c.displayName}" onclose={close}>
		<form id="card" onsubmit={submit('link', (d) => (made = { name: c.displayName, ...d.link }))}>
			<input type="hidden" name="id" value={c.id} />
			<p>{c.status === 'active' ? 'Once they use it, they’re signed out everywhere else and their passkeys go. Until then nothing changes for them.' : c.linkExpiresAt ? 'The one you sent before stops working now.' : 'It lets them in once. After that, their device remembers them.'}</p>
			<label class="d-field"><span>Good for</span>
				<select name="ttlHours" value={c.status === 'active' ? '24' : '168'}><option value="1">An hour</option><option value="24">A day</option><option value="168">A week</option><option value="720">A month</option></select>
			</label>
			{@render wrong()}
		</form>
		{#snippet foot()}<button class="d-btn go" form="card" data-first disabled={sending}>Make their link</button>{/snippet}
	</Sheet>
{:else if sheet?.what === 'details'}
	{@const c = sheet.who}
	<Sheet title={c.displayName} onclose={close}>
		<form id="card" onsubmit={submit('save', close)}>
			<input type="hidden" name="id" value={c.id} />
			<label class="d-field"><span>What do you call them?</span><input name="displayName" required maxlength="80" autocomplete="off" value={c.displayName} /><small>It’s on their comments too.</small></label>
			{@render roles(c.role)}
			<label class="d-field"><span>A note to yourself</span><input name="note" maxlength="500" autocomplete="off" placeholder="How you know them" value={c.note} /><small>Only you see it.</small></label>
			<label class="d-field"><span>Email</span><input name="email" type="email" autocomplete="off" value={c.email ?? ''} /><small>For your own memory. Nothing is ever sent to it.</small></label>
			{@render wrong()}
		</form>
		{#snippet foot()}
			<button type="button" class="d-btn" onclick={() => open({ what: 'remove', who: c })}>Take them off the list</button>
			<button class="d-btn go" form="card" disabled={sending}>Keep it</button>
		{/snippet}
	</Sheet>
{:else if sheet?.what === 'out'}
	{@const c = sheet.who}
	<Sheet title="Shut {c.displayName} out?" onclose={close}>
		<form id="card" onsubmit={submit('ban', () => { close(); slip.show(`${c.displayName} can’t get in any more.`); })}>
			<input type="hidden" name="id" value={c.id} />
			<p>They’re signed out everywhere and any link you sent them stops working. You can let them back in later, with a new link.</p>
			<label class="tick"><input type="checkbox" name="hideComments" /><span>Hide everything they’ve said, too</span></label>
			{@render wrong()}
		</form>
		{#snippet foot()}
			<button type="button" class="d-btn" data-first onclick={close}>Leave them be</button>
			<button class="d-btn go" form="card" disabled={sending}>Shut them out</button>
		{/snippet}
	</Sheet>
{:else if sheet?.what === 'remove'}
	{@const c = sheet.who}
	<Sheet title="Take {c.displayName} off the list?" onclose={close}>
		<form id="card" onsubmit={submit('remove', () => { close(); slip.show(`${c.displayName} is off the list.`); })}>
			<input type="hidden" name="id" value={c.id} />
			<p>They can’t get in any more, and your note about them goes. This can’t be undone.</p>
			<label class="d-field"><span>What they’ve said</span>
				<select name="comments"><option value="placeholder">Blank it out, and keep other people’s replies</option><option value="delete">Delete it, and every reply to it</option></select>
			</label>
			{@render wrong()}
		</form>
		{#snippet foot()}
			<button type="button" class="d-btn" data-first onclick={close}>Keep them</button>
			<button class="d-btn go" form="card" disabled={sending}>Take them off</button>
		{/snippet}
	</Sheet>
{/if}
<Slip {slip} />

<style>
	.top { padding-bottom: 16px; }
	h2 { padding: 30px 0 12px; color: var(--cream); font-weight: 500; font-size: 25px; }
	.who { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 15px; }
	.who > :global(svg) { color: var(--color-pencil); }
	.t { flex: 1 1 260px; min-width: 0; }
	.who b { display: block; font-size: 19px; font-weight: 600; overflow-wrap: anywhere; }
	.who .d-hand { padding-top: 3px; overflow-wrap: anywhere; }
	.gone .t { opacity: 0.8; }
	.linkbox { display: flex; gap: 8px; padding: 14px 0 8px; }
	.linkbox input { flex: 1; min-width: 0; min-height: 46px; padding: 0 12px; border: 1.5px solid var(--rule); border-radius: 7px; background: var(--color-paper-deep); color: var(--color-ink); font: 400 15px/1 var(--font-mono); }
	.tick { display: flex; align-items: center; gap: 12px; min-height: 48px; margin-top: 8px; font-size: 18px; cursor: pointer; }
	.tick input { width: 22px; height: 22px; flex: none; accent-color: var(--color-wax); }
	@media (max-width: 699px) { .who .d-acts { flex-basis: 100%; } }
</style>
