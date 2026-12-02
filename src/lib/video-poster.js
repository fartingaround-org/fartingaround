/**
 * Where a video's poster lives. A video block without a chosen poster
 * (`posterImageId`) gets one made from the clip itself, on first request,
 * and kept next to the clip. Pure, so the feed, the server and the tests
 * agree on both names.
 */

/** Object key of the poster made from the clip stored at `r2Key`. */
export function videoPosterKey(/** @type {string} */ r2Key) {
	return `${r2Key}.poster.jpg`;
}

/** Path of a video block's poster on the site: the playback URL plus `/poster`. */
export function videoPosterPath(/** @type {string} */ slug, /** @type {string} */ blockId) {
	return `/api/stories/${slug}/video/${blockId}/poster`;
}
