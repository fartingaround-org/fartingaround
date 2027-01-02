<script>
	/**
	 * A question the page has to have answered before it goes on: only for
	 * things that can't be undone. (What can be undone just happens, with an
	 * Undo.) The safe answer comes first and has the focus, so Enter and
	 * Escape both choose it.
	 *
	 *   if (await asker.ask({ title, body, yes: 'Delete it' })) …
	 *
	 * @typedef {{ title: string, body: string, yes: string, no?: string, danger?: boolean }} Question
	 */
	import { flushSync } from 'svelte';

	/** @type {HTMLDialogElement | undefined} */
	let dialog = $state();
	/** @type {Question | null} */
	let question = $state(null);
	/** @type {((yes: boolean) => void) | null} */
	let answer = null;

	/** @param {Question} q @returns {Promise<boolean>} */
	export function ask(q) {
		settle(false);
		return new Promise((resolve) => {
			answer = resolve;
			flushSync(() => (question = q));
			if (!dialog?.open) dialog?.showModal();
		});
	}

	/** @param {boolean} yes */
	function settle(yes) {
		const resolve = answer;
		answer = null;
		if (dialog?.open) dialog.close();
		resolve?.(yes);
	}
</script>

<!-- The close event arrives later; by then another question may be open. -->
<dialog bind:this={dialog} aria-labelledby="ask-title" aria-describedby="ask-body" onclose={() => { if (!dialog?.open) settle(false); }}>
	{#if question}
		<h2 id="ask-title">{question.title}</h2>
		<p id="ask-body">{question.body}</p>
		<div class="answers">
			<button type="button" class="a-btn" onclick={() => settle(false)}>{question.no ?? 'Cancel'}</button>
			<button type="button" class="a-btn" class:primary={!question.danger} class:danger={question.danger} onclick={() => settle(true)}>{question.yes}</button>
		</div>
	{/if}
</dialog>

<style>
	dialog {
		margin: auto;
		width: min(30rem, calc(100vw - 2rem));
		padding: 1.5rem;
		border: 1px solid var(--color-pencil-soft);
		border-radius: 4px;
		background: var(--color-paper);
		color: var(--color-ink);
	}
	dialog::backdrop { background: rgba(27, 26, 22, 0.55); }
	h2 {
		margin: 0 0 0.5rem;
		font-family: var(--font-display);
		font-style: italic;
		font-weight: 500;
		font-size: 1.5rem;
		line-height: 1.2;
	}
	p { margin: 0 0 1.3rem; line-height: 1.5; }
	.answers { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 0.6rem; }
	.answers button { min-height: 2.6rem; }
</style>
