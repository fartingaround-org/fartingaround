/** Everything the owner can choose about their site. Each choice is kept as it is made. */
import { error, fail } from '@sveltejs/kit';
import {
	authorName,
	commentsMode,
	defaultVisibility,
	emailish,
	followingPublic,
	locationPrecision,
	setAuthorName,
	setCommentsMode,
	setDefaultVisibility,
	setFollowingPublic,
	setLocationPrecision,
	setSiteIdentity,
	setSitePicture,
	siteIdentity,
	SITE_DEFAULTS,
	sitePicture,
	webUrl
} from '#lib/server/settings.js';
import { commentsModeOf, visibilityOf } from '#lib/story-access.js';
import { locationPrecisionOf } from '#lib/location-privacy.js';
import { config } from '#lib/server/config.js';
import { deleteImage, getImage, uploadImage } from '#lib/server/images.js';
import { qrSvg } from '#lib/server/qr.js';
import { appConnectLink } from '#lib/app-link.js';

/** @type {import('./$types').PageServerLoad} */
export const load = async ({ url }) => ({
	// What the site shows now, the words it falls back to, and the address it is named after until it has a name.
	site: await siteIdentity(url.host),
	siteDefaults: SITE_DEFAULTS,
	host: url.host,
	authorName: await authorName(),
	defaultVisibility: await defaultVisibility(),
	locationPrecision: await locationPrecision(),
	followingPublic: await followingPublic(),
	commentsMode: await commentsMode(),
	// The code that connects the phone app. It carries the site's token, so it
	// is only made when asked for (?phone=1), never on an ordinary visit to
	// this page, and it is drawn here on the server.
	phone: {
		available: Boolean(config.captureApiToken),
		qr: url.searchParams.get('phone') === '1' && config.captureApiToken ? await qrSvg(appConnectLink(url.origin, config.captureApiToken)) : null
	}
});

/** What each choice is called in the form, and how it is kept. Answers what is wrong with it, or nothing. */
const CHOICES = /** @type {Record<string, (v: string) => Promise<string | void>>} */ ({
	authorName: setAuthorName,
	visibility: async (v) => (visibilityOf(v) ? setDefaultVisibility(v) : 'Choose everyone or members.'),
	locationPrecision: async (v) => (locationPrecisionOf(v) ? setLocationPrecision(v) : 'Choose how close the map gets.'),
	mode: async (v) => (commentsModeOf(v) ? setCommentsMode(v) : 'Choose who sees comments.'),
	following: async (v) => setFollowingPublic(v !== 'hidden')
});
const WORDS = /** @type {const} */ (['name', 'tagline', 'ownerName', 'ownerUrl', 'contactEmail', 'supportUrl', 'supportLabel', 'homeEyebrow', 'homeHeadline', 'homeIntro', 'aboutHeadline', 'about']);

const MAX_PICTURE = 20 * 1024 * 1024;

/** @type {import('./$types').Actions} */
export const actions = {
	/** Keep whatever was sent, one choice or all of them. Anything not sent stays as it is. */
	keep: async ({ request }) => {
		const f = await request.formData();
		for (const [key, value] of f) {
			const v = String(value).trim();
			if ((key === 'ownerUrl' || key === 'supportUrl') && v && !webUrl(v)) return fail(400, { field: key, error: 'A link starts with https:// and has no spaces.' });
			if (key === 'contactEmail' && v && !emailish(v)) return fail(400, { field: key, error: 'That doesn’t look like an email address.' });
			if (WORDS.includes(/** @type {any} */ (key))) await setSiteIdentity({ [key]: v });
			else if (Object.hasOwn(CHOICES, key)) {
				const wrong = await CHOICES[key](v);
				if (wrong) return fail(400, { field: key, error: wrong });
			}
		}
		return { saved: true };
	},

	/** A new picture, or none (the project's own comes back). The one before it is deleted. */
	picture: async ({ request, locals }) => {
		if (!locals.isAdmin) throw error(401, 'Unauthorized');
		const file = (await request.formData()).get('file');
		const old = await sitePicture();
		if (!(file instanceof File) || !file.size) {
			await setSitePicture('');
		} else {
			if (file.size > MAX_PICTURE) return fail(400, { field: 'picture', error: 'That one is over 20 MB. Pick a smaller one.' });
			let id;
			try {
				id = (await uploadImage(file, { filename: file.name })).id;
			} catch (e) {
				console.error('[site picture] upload failed', e);
				return fail(400, { field: 'picture', error: 'That file can’t be opened as a picture.' });
			}
			const size = await getImage(id);
			if (!size?.width || !size.height) {
				await deleteImage(id);
				return fail(400, { field: 'picture', error: 'That file can’t be opened as a picture.' });
			}
			await setSitePicture(id);
		}
		if (old) await deleteImage(old);
		return { saved: true };
	}
};
