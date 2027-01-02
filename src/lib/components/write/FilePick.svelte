<script>
	/** A button that opens the computer's (or phone's) own file picker. */
	/** @type {{ accept: string, multiple?: boolean, class?: string, onfiles: (files: File[]) => void, onclick?: () => void, children: import('svelte').Snippet }} */
	let { accept, multiple = false, class: look = 'd-btn', onfiles, onclick, children } = $props();
</script>

<label class={look}>
	{@render children()}
	<input
		type="file" {accept} {multiple} {onclick}
		onchange={(e) => {
			const files = [...(e.currentTarget.files ?? [])];
			e.currentTarget.value = ''; // so the same file can be picked again
			if (files.length) onfiles(files);
		}}
	/>
</label>

<style>
	label { position: relative; cursor: pointer; }
	input { position: absolute; inset: 0; width: 100%; height: 100%; opacity: 0; cursor: pointer; font-size: 0; }
	label:focus-within { outline: 3px solid var(--focus); outline-offset: 2px; }
</style>
