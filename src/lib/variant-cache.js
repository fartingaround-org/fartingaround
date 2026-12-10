/**
 * How many rendered sizes of one image are kept on disk, and which to drop
 * when there are more. See src/lib/server/images.js.
 *
 * The site itself asks for a couple of dozen sizes of a photo at most (grid
 * tiles, the lightbox, covers, feed images, the app's thumbnails), so the cap
 * is far above ordinary use; it exists so requests for made-up sizes cannot
 * grow the cache without end. A dropped size is simply rendered again if it
 * is asked for.
 *
 * Pure: tested in tests/variant-cache.test.js.
 */

export const MAX_CACHED_VARIANTS = 64;

/**
 * The cached files to delete so that at most `max` remain: the oldest first,
 * and never `keep` (the one just written).
 * @param {{ name: string, mtimeMs: number }[]} entries
 * @param {string} [keep]
 * @param {number} [max]
 * @returns {string[]} file names to delete
 */
export function variantsToEvict(entries, keep, max = MAX_CACHED_VARIANTS) {
	const over = entries.length - max;
	if (over <= 0) return [];
	return entries
		.filter((e) => e.name !== keep)
		.sort((a, b) => a.mtimeMs - b.mtimeMs || a.name.localeCompare(b.name))
		.slice(0, over)
		.map((e) => e.name);
}
