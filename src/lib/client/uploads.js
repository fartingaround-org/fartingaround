/**
 * Lets the editor page know a photo or recording is still on its way up,
 * however deep the component sending it is, so leaving can wait or warn.
 * Outside the editor there is nobody listening and it does nothing.
 */
import { getContext, setContext } from 'svelte';

const KEY = Symbol('uploads');

/** For the page: called with +1 when an upload starts and -1 when it ends. */
export function listenForUploads(/** @type {(change: 1 | -1) => void} */ onChange) {
	setContext(KEY, onChange);
}

/**
 * For a component that uploads. Call it while the component is being set up;
 * it returns a wrapper to put around each upload.
 * @returns {<T>(upload: Promise<T>) => Promise<T>}
 */
export function uploadTracker() {
	/** @type {((change: 1 | -1) => void) | undefined} */
	const onChange = getContext(KEY);
	return (upload) => {
		onChange?.(1);
		return upload.finally(() => onChange?.(-1));
	};
}
