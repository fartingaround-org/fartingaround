/**
 * Every stored file a story refers to, and how to remove them all. Used by
 * the admin's Delete action and DELETE /api/v1/stories/:slug. Best-effort:
 * a missing object is not an error.
 */
import { deleteImage } from './images.js';
import { deleteObject, deletePrefix } from './objects.js';
import { storyMediaRefs } from '../story-media-refs.js';

export { storyMediaRefs };

/** A story's files, and those only its waiting changes use. @param {import('./stories.js').StoryAndWaiting} both */
export async function deleteStoryMedia({ story, waiting }) {
	const refs = [story, ...(waiting ? [waiting] : [])].map(storyMediaRefs);
	/** @param {'imageIds' | 'objectKeys' | 'objectPrefixes'} kind */
	const all = (kind) => [...new Set(refs.flatMap((r) => r[kind]))];
	await Promise.allSettled([
		...all('imageIds').map((id) => deleteImage(id)),
		...all('objectKeys').map((k) => deleteObject(k)),
		...all('objectPrefixes').map((p) => deletePrefix(p))
	]);
}
