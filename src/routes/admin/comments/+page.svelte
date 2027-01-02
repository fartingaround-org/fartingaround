<script>
	import { onMount, tick, untrack } from 'svelte';
	import { enhance } from '$app/forms';
	import { invalidate, refreshAll } from '$app/navigation';
	import { page } from '$app/state';
	import { act } from '#lib/client/act.js';
	import Ask from '#lib/components/admin/Ask.svelte';
	import Grow from '#lib/components/desk/Grow.svelte';
	import Slip, { createSlip } from '#lib/components/desk/Slip.svelte';
	import { ago } from '#lib/format.js';
	import { imageUrl } from '#lib/image.js';

	/** @type {{ data: import('./$types').PageData }} */
	let { data } = $props();
	/** @typedef {import('#lib/server/comments.js').Said} Said */

	// ?hidden shows what has been put out of sight.
	const hidden = $derived(page.url.searchParams.has('hidden'));
	/** Hidden ones on their own: a whole conversation if its first comment is hidden, else just the reply. */
	const away = $derived(
		data.talks.flatMap((t) => (t.hidden ? [{ ...t, under: '' }] : t.replies.filter((r) => r.hidden).map((r) => ({ ...t, ...r, replies: [], photoId: null, under: t.name || 'you' }))))
	);
	const showing = $derived(data.talks.filter((t) => !t.hidden).map((t) => ({ ...t, under: '', replies: t.replies.filter((r) => !r.hidden) })));
	const list = $derived(hidden ? away : showing);

	/** What was new when the page was opened stays marked while it is open. */
	const seen = untrack(() => data.seen);
	const fresh = (/** @type {Said} */ c) => !c.byOwner && !c.hidden && c.createdAt > seen;
	onMount(async () => {
		const latest = data.talks.flatMap((t) => [t, ...t.replies]).reduce((max, c) => (c.createdAt > max ? c.createdAt : max), '');
		if (latest <= seen) return;
		if (await send('seen', { latest })) await invalidate('admin:comments');
	});

	const slip = createSlip();
	/** @type {Ask | undefined} */
	let asker = $state();
	let answering = $state('');
	let words = $state('');
	let sending = $state(false);
	/** @type {{ id: string, say: string }} */
	let problem = $state({ id: '', say: '' });

	/** @param {string} action @param {Record<string, string>} fields */
	async function send(action, fields) {
		const sent = await act(`/admin/comments?/${action}`, fields);
		if (!sent.ok) problem = { id: fields.id ?? '', say: sent.error };
		return sent.ok;
	}
	/** @param {string} id @param {'hide' | 'show'} to */
	async function put(id, to) {
		problem = { id: '', say: '' };
		if (!(await send(to, { id }))) return;
		await refreshAll();
		slip.show(to === 'hide' ? 'Hidden. Only you and whoever wrote it can see it.' : 'Showing again.', () => put(id, to === 'hide' ? 'show' : 'hide'));
	}
	/** @param {Said} c @param {number} [replies] */
	async function remove(c, replies = 0) {
		const go = await asker?.ask({
			title: 'Delete it for good?',
			body: `${replies ? `The ${replies === 1 ? 'reply' : `${replies} replies`} under it ${replies === 1 ? 'goes' : 'go'} too. ` : ''}This can’t be undone. Hiding it can.`,
			yes: 'Delete it', no: 'Keep it', danger: true
		});
		if (go && (await send('delete', { id: c.id }))) await refreshAll();
	}
	/** @param {string} id */
	async function answer(id) {
		answering = id;
		words = '';
		problem = { id: '', say: '' };
		await tick();
		/** @type {HTMLElement | null} */ (document.querySelector('.answer textarea'))?.focus();
	}
</script>

<svelte:head><title>Comments · {page.data.site.name}</title></svelte:head>

{#snippet who(/** @type {Said} */ c)}
	<b>{c.byOwner ? 'You' : c.name}</b>
	{#if fresh(c)}<span class="new">New</span>{/if}
{/snippet}

<div class="d-room">
	<h1>People said things</h1>
	<nav class="d-chips" aria-label="Show">
		<a class="d-chip" href="/admin/comments" aria-current={hidden ? undefined : 'true'}>Showing</a>
		<a class="d-chip" href="/admin/comments?hidden" aria-current={hidden ? 'true' : undefined}>Hidden{away.length ? ` (${away.length})` : ''}</a>
	</nav>
	{#if data.off}<p class="d-none off">Comments are turned off, so nobody sees these but you. <a href="/admin/settings#talking">Change that</a></p>{/if}

	{#if list.length}
		<ul class="d-board">
			{#each list as c (c.id)}
				<li class="d-row">
					<div class="said" class:pic={c.photoId}>
						<div>
							<p>{@render who(c)} <span class="d-fact">{c.under ? `answering ${c.under} on` : 'on'} <a href="/stories/{c.storySlug}#comment-{c.id}">{c.story}</a>, {ago(c.createdAt)}</span></p>
							<p class="words" class:gone={c.deleted}>{c.deleted ? 'They took this one back.' : c.body}</p>
						</div>
						{#if c.photoId}<img src={imageUrl(c.photoId, { w: 160, h: 160, fit: 'cover', q: 75 })} alt="The one it’s about" loading="lazy" />{/if}
					</div>

					{#each c.replies as r (r.id)}
						<div class="reply">
							<p>{@render who(r)} <span class="d-fact">{ago(r.createdAt)}</span></p>
							<p class="words">{r.body}</p>
							{#if !hidden}
								<div class="d-acts">
									{#if !r.byOwner}<button type="button" class="d-link" onclick={() => put(r.id, 'hide')}>Hide</button>{/if}
									<button type="button" class="d-link" onclick={() => remove(r)}>Delete</button>
								</div>
							{/if}
						</div>
					{/each}

					{#if problem.id === c.id && problem.say}<p class="d-small bad" role="alert">{problem.say}</p>{/if}
					{#if answering === c.id && !hidden}
						<form
							class="answer" method="POST" action="?/reply"
							use:enhance={() => {
								sending = true;
								problem = { id: '', say: '' };
								return async ({ result }) => {
									sending = false;
									if (result.type === 'success') {
										answering = '';
										await refreshAll();
									} else problem = { id: c.id, say: String((result.type === 'failure' && result.data?.error) || 'That didn’t go. What you wrote is still here.') };
								};
							}}
						>
							<input type="hidden" name="id" value={c.id} />
							<label class="d-field"><span class="d-hidden">Your reply to {c.byOwner ? 'this' : c.name}</span>
								<Grow name="body" value={words} maxlength={4000} placeholder={c.byOwner ? 'Say something more' : `Say something back to ${c.name}`} oninput={(v) => (words = v)}
									onkeydown={(e) => { if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) { e.preventDefault(); e.currentTarget.form?.requestSubmit(); } }} />
							</label>
							<div class="d-acts">
								<button class="d-btn go" disabled={sending || !words.trim()}>Reply</button>
								<button type="button" class="d-link" onclick={() => (answering = '')}>Never mind</button>
							</div>
						</form>
					{:else}
						<div class="d-acts">
							{#if hidden}<button type="button" class="d-link" onclick={() => put(c.id, 'show')}>Show it again</button>
							{:else}
								{#if c.out && !data.off && !c.deleted}<button type="button" class="d-link" onclick={() => answer(c.id)}>{c.replies.some((r) => r.byOwner) ? 'Say more' : 'Reply'}</button>{/if}
								{#if !c.byOwner && !c.deleted}<button type="button" class="d-link" onclick={() => put(c.id, 'hide')}>Hide</button>{/if}
							{/if}
							<button type="button" class="d-link" onclick={() => remove(c, c.replies.length)}>Delete</button>
						</div>
					{/if}
				</li>
			{/each}
		</ul>
	{:else}
		<p class="d-none">{hidden ? 'Nothing hidden.' : 'Quiet so far.'}</p>
	{/if}
	{#if data.more}<p class="rest"><a class="d-chip" href="/admin/comments?many={data.more}{hidden ? '&hidden' : ''}" data-sveltekit-reset="off">Show older ones</a></p>{/if}
</div>
<Ask bind:this={asker} />
<Slip {slip} />

<style>
	.d-chips { padding-bottom: 14px; }
	.off { padding-bottom: 16px; }
	.off a { color: #d9b96a; }
	.said { display: grid; grid-template-columns: minmax(0, 1fr); gap: 16px; align-items: start; }
	.said.pic { grid-template-columns: minmax(0, 1fr) 78px; }
	.said img { width: 78px; height: 78px; object-fit: cover; border-radius: 4px; }
	b { font-weight: 600; font-size: 19px; }
	.d-fact a { color: inherit; text-underline-offset: 3px; }
	.new { display: inline-block; margin: 0 4px; padding: 0 7px; border-radius: 4px; background: #d9b96a; color: #1b1a16; font: 600 13px/20px var(--font-mono); vertical-align: 2px; }
	.words { padding: 5px 0 2px; max-width: 42em; font-size: 19px; line-height: 1.45; white-space: pre-wrap; overflow-wrap: anywhere; }
	.words.gone { font-style: italic; color: var(--color-pencil); }
	.reply { margin: 12px 0 0; padding: 2px 0 0 16px; border-left: 2px solid var(--rule); }
	.reply .words { font-size: 18px; }
	.answer .d-acts { padding-bottom: 4px; }
	.rest { padding-top: 22px; text-align: center; }
</style>
