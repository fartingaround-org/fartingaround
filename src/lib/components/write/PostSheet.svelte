<script>
	/** Who gets it? Choosing the stamp is choosing who sees the story. */
	import Icon from '#lib/components/desk/Icon.svelte';
	import Sheet from '#lib/components/desk/Sheet.svelte';
	import Stamp from '#lib/components/desk/Stamp.svelte';
	import { publicCoords } from '#lib/location-privacy.js';
	import { isNote } from '#lib/story-label.js';
	import { useEditor } from './editor.svelte.js';

	/**
	 * @type {{
	 *   stored: { draft: boolean, visibility: 'public' | 'private' }, start: 'public' | 'private', members: number,
	 *   changed: boolean, address: string, onpost: (to: 'public' | 'private' | 'draft', along?: boolean) => void
	 * }}
	 *   stored: who sees it now. start: the stamp a new story starts with. changed: readers don't have the latest. address: where it will live
	 */
	let { stored, start, members, changed, address, onpost } = $props();
	const editor = useEditor();
	const story = editor.story;
	// The sheet asks once about the story as it is when it opens.
	// svelte-ignore state_referenced_locally
	const was = !stored.draft;
	// A draft already marked for members keeps that; otherwise the site's own choice.
	// svelte-ignore state_referenced_locally
	let to = $state(/** @type {'public' | 'private' | 'draft'} */ (was ? stored.visibility : stored.visibility === 'private' ? 'private' : start));

	const rows = $derived(/** @type {['public' | 'private' | 'draft', string, string][]} */ ([
		['public', 'Everyone', 'Anyone with the address, plus your home page and feeds'],
		['private', 'Members', members === 0 ? 'Nobody yet. You haven’t let a member in' : `The ${members === 1 ? 'one person' : `${members} people`} you’ve let in as members, signed in`],
		['draft', was ? 'Take it back' : 'Just me for now', was ? 'Off the site. It goes back on your desk' : 'It stays on your desk']
	]));

	const jobs = $derived(editor.uploads.jobs);
	const left = $derived(jobs.length);
	const failed = $derived(jobs.filter((j) => j.state === 'failed').length);
	/** Photos with nothing said for someone who can't see them. */
	const silent = $derived.by(() => {
		/** @type {import('./editor.svelte.js').PhotoRef[]} */
		const out = [];
		for (const b of /** @type {any[]} */ (story.blocks)) {
			if (b.type === 'photo' && !b.alt?.trim()) out.push({ block: b.id });
			if (b.type === 'dump') b.photos.forEach((/** @type {any} */ p, /** @type {number} */ i) => { if (!p.alt?.trim()) out.push({ block: b.id, at: i }); });
			if (b.type === 'diptych') for (const at of /** @type {const} */ (['left', 'right'])) if (!b[at]?.alt?.trim()) out.push({ block: b.id, at });
		}
		return out;
	});
	const onMap = $derived(!!publicCoords(story.coords, editor.precision));
	/** A new stamp on a posted story, which goes on without the changes that wait. */
	const alone = $derived(was && (changed || left > 0) && to !== 'draft' && to !== stored.visibility);
	const word = $derived.by(() => {
		if (to === 'draft') return was ? 'Take it back' : 'Leave it on the desk';
		if (alone) return `Give it to ${to === 'public' ? 'everyone' : 'members'}`;
		if (left) return 'Post it when it’s all up';
		const who = to === 'public' ? 'everyone' : 'members';
		if (!was) return `Post to ${who}`;
		return changed ? `Update for ${who}` : to === stored.visibility ? 'Leave it as it is' : `Give it to ${who}`;
	});
</script>

{#snippet foot()}
	<button type="button" class="d-btn go" onclick={() => { editor.close(); onpost(to); }}>{word}</button>
{/snippet}

<Sheet title={was ? 'Who gets it now?' : 'Who gets this one?'} onclose={editor.close} {foot}>
	<fieldset class="d-stamps">
		<legend class="d-hidden">Who can see it</legend>
		{#each rows as [kind, name, what]}
			<label class="d-pick">
				<input type="radio" name="stamp" value={kind} checked={to === kind} data-first={to === kind ? true : undefined} onchange={() => (to = kind)} />
				<span><Stamp {kind} w={54} quiet /><span><b>{name}</b><small>{what}</small></span></span>
			</label>
		{/each}
	</fieldset>
	{#if to === 'draft' && was && changed}
		<ul><li><Icon n="words" /><span>The draft keeps your newest words, not the ones readers had.</span></li></ul>
	{:else if to !== 'draft'}
		<ul>
			{#if alone}
				<li><Icon n="words" /><span>Only who sees it changes. What you’ve written since you posted still waits for Update.
					<button type="button" class="d-link" onclick={() => { editor.close(); onpost(to, true); }}>Send that too</button></span></li>
			{:else if left}
				<li><Icon n="warn" /><span>
					{#if failed}{failed} of {left} {left === 1 ? 'file' : 'files'} didn’t go up. I’ll try again, and it posts itself after that.
					{:else}{left === 1 ? 'One file is' : `${left} files are`} still on the way up. It posts itself after that.{/if}
					Keep this page open until then.</span></li>
			{/if}
			{#if address}<li><Icon n="site" /><span>It will live at <span class="d-fact">{address}</span></span></li>{/if}
			{#if isNote(story) && !was}<li><Icon n="words" /><span>No title, so it goes out as a short note. That’s allowed.</span></li>{/if}
			<li><Icon n="pin" /><span>
				{#if onMap}On your map{story.location ? ` near ${story.location}` : ''}, {editor.precision === 'exact' ? 'on the exact spot' : 'to about a kilometre'}.
				{:else}It won’t be on your map.{/if}
				<button type="button" class="d-link" onclick={() => editor.open('details')}>Change</button></span></li>
			{#if silent.length}
				<li><Icon n="eye" /><span>{silent.length === 1 ? 'One photo has' : `${silent.length} photos have`} no words for someone who can’t see {silent.length === 1 ? 'it' : 'them'}.
					<button type="button" class="d-link" onclick={() => editor.open('photo', { at: silent[0] })}>Add some</button></span></li>
			{/if}
			{#if to === 'public' && (stored.draft || stored.visibility !== 'public')}
				<li><Icon n="feed" /><span>You can take it back later, but copies people have already loaded can linger for a while.</span></li>
			{/if}
		</ul>
	{/if}
</Sheet>

<style>
	ul { display: grid; gap: 9px; padding: 14px 2px 4px; list-style: none; }
	li { display: grid; grid-template-columns: 26px 1fr; gap: 9px; line-height: 1.42; }
	li > :global(svg) { color: var(--color-pencil); margin-top: 2px; }
	li .d-link { min-height: 0; display: inline; }
	li .d-fact { overflow-wrap: anywhere; }
</style>
