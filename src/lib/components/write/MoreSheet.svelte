<script>
	/** Everything that can go in a story, in plain words. */
	import Icon from '#lib/components/desk/Icon.svelte';
	import Sheet from '#lib/components/desk/Sheet.svelte';
	import { newBlock, useEditor } from './editor.svelte.js';

	const editor = useEditor();
	/** @param {string} type */
	function add(type) {
		editor.close();
		editor.insert([newBlock(type)], 'write');
	}
	/** @param {(files: File[]) => void} then */
	const files = (then) => (/** @type {Event & { currentTarget: HTMLInputElement }} */ e) => {
		const list = [...(e.currentTarget.files ?? [])];
		if (!list.length) return;
		editor.close();
		then(list);
	};
	/** @typedef {import('#lib/components/desk/Icon.svelte').IconName} IconName */
	const rows = /** @type {{ icon: IconName, name: string, what: string, go?: () => void, accept?: string, many?: boolean, take?: (files: File[]) => void }[]} */ ([
		{ icon: 'words', name: 'Words', what: 'A paragraph, or forty', go: () => add('text') },
		{ icon: 'photo', name: 'Photos', what: 'One, two, or the whole trip', accept: 'image/*', many: true, take: (f) => editor.addPhotos(f) },
		{ icon: 'voice', name: 'Voice', what: editor.canListen ? 'Say it, and get the words too' : 'Say it instead of typing it', go: () => editor.open('voice') },
		{ icon: 'film', name: 'Film', what: 'A clip from your phone or this computer', accept: 'video/*,.mp4,.m4v,.mov,.webm', take: (f) => editor.addFilm(f[0]) },
		{ icon: 'head', name: 'Heading', what: 'Starts a new part of the story', go: () => add('heading') },
		{ icon: 'quote', name: 'Pulled quote', what: 'The one line worth making big', go: () => add('pull') },
		{ icon: 'aside', name: 'Scribble', what: 'A note in the margin, in handwriting', go: () => add('aside') },
		{ icon: 'pair', name: 'Two side by side', what: 'Before and after, here and there', accept: 'image/*', many: true, take: (f) => editor.addPair(f) },
		{ icon: 'mark', name: 'Somewhere else', what: 'A postmark: new place, new day', go: () => add('divider') },
		{ icon: 'code', name: 'Exactly as typed', what: 'Code, recipes, a ransom note', go: () => add('code') }
	]);
</script>

<Sheet title="Put something here" onclose={editor.close}>
	<ul>
		{#each rows as row, i}
			<li>
				{#if row.take}
					<label>
						<Icon n={row.icon} s={24} /><span><b>{row.name}</b><small>{row.what}</small></span>
						<input type="file" accept={row.accept} multiple={row.many} aria-label={row.name} onchange={files(row.take)} />
					</label>
				{:else}
					<button type="button" data-first={i === 0 ? true : undefined} onclick={row.go}><Icon n={row.icon} s={24} /><span><b>{row.name}</b><small>{row.what}</small></span></button>
				{/if}
			</li>
		{/each}
	</ul>
</Sheet>

<style>
	ul { list-style: none; margin: 0; padding: 0; }
	li :is(button, label) {
		position: relative; display: grid; grid-template-columns: 44px 1fr; align-items: center; width: 100%; min-height: 60px;
		padding: 7px 0; border: 0; border-bottom: 1px solid var(--rule); background: none; text-align: left; cursor: pointer; color: inherit;
	}
	li:last-child :is(button, label) { border: 0; }
	li :global(svg) { color: var(--color-wax); }
	b { display: block; font-weight: 600; }
	small { display: block; font-size: 15px; line-height: 1.35; color: var(--color-pencil); }
	li :is(button, label):hover b { color: var(--color-wax); }
	input { position: absolute; inset: 0; width: 100%; height: 100%; opacity: 0; cursor: pointer; font-size: 0; }
	label:focus-within { outline: 3px solid var(--focus); outline-offset: 2px; border-radius: 4px; }
</style>
