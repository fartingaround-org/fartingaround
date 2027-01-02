/** What the editor works out about a file before sending it. Browser only. */

const MAX_BYTES = 45 * 1024 * 1024; // the server takes 50 MB in one go
const MAX_SIDE = 4096; // longest edge, when a photo has to be made smaller

/** A photo's own shape, as a frame. Close to a familiar one, it is that one. */
const FRAMES = ['2/3', '3/4', '4/5', '1/1', '4/3', '3/2', '16/9', '21/9'];
/** @param {{ w?: unknown, h?: unknown } | null | undefined} size */
export function ownFrame(size) {
	const w = Number(size?.w);
	const h = Number(size?.h);
	if (!(w > 0 && h > 0)) return undefined;
	const near = FRAMES.find((f) => {
		const [a, b] = f.split('/').map(Number);
		return Math.abs(Math.log(w / h / (a / b))) < 0.015;
	});
	return near ?? `${w}/${h}`;
}

/**
 * Decode a photo once for its size (turned the right way up), and make it
 * smaller only if the server would refuse it. Otherwise the original goes up
 * untouched.
 * @param {Blob} file
 * @returns {Promise<{ blob: Blob, w?: number, h?: number }>}
 */
export async function preparePhoto(file) {
	/** @type {ImageBitmap} */
	let bitmap;
	try {
		bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' });
	} catch {
		// Not something this browser can open (HEIC in Chrome). The server may.
		if (file.size > MAX_BYTES) throw new Error("It's too big, and this browser can't open it to make it smaller. Save it as a JPEG first.");
		return { blob: file };
	}
	try {
		const { width: w, height: h } = bitmap;
		if (file.size <= MAX_BYTES) return { blob: file, w, h };
		const scale = Math.min(1, MAX_SIDE / Math.max(w, h));
		const canvas = document.createElement('canvas');
		canvas.width = Math.max(1, Math.round(w * scale));
		canvas.height = Math.max(1, Math.round(h * scale));
		const ctx = canvas.getContext('2d');
		if (!ctx) throw new Error("This browser can't make it smaller. Save a smaller copy first.");
		ctx.imageSmoothingQuality = 'high';
		ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
		for (const quality of [0.88, 0.8, 0.7]) {
			const blob = await jpeg(canvas, quality);
			if (blob && blob.size <= MAX_BYTES) return { blob, w: canvas.width, h: canvas.height };
		}
		throw new Error("It's still too big after making it smaller.");
	} finally {
		bitmap.close?.();
	}
}

/** @param {HTMLCanvasElement} canvas @param {number} quality @returns {Promise<Blob | null>} */
const jpeg = (canvas, quality) => new Promise((done) => canvas.toBlob(done, 'image/jpeg', quality));

const AUDIO_BY_NAME = /** @type {[RegExp, string][]} */ ([
	[/\.(m4a|mp4|aac)$/i, 'audio/mp4'],
	[/\.mp3$/i, 'audio/mpeg'],
	[/\.(ogg|oga|opus)$/i, 'audio/ogg'],
	[/\.wav$/i, 'audio/wav'],
	[/\.(webm|weba)$/i, 'audio/webm']
]);
const AUDIO = ['audio/mp4', 'audio/mpeg', 'audio/ogg', 'audio/wav', 'audio/webm'];
const VIDEO_BY_NAME = /** @type {[RegExp, string][]} */ ([
	[/\.(mp4|m4v)$/i, 'video/mp4'],
	[/\.mov$/i, 'video/quicktime'],
	[/\.webm$/i, 'video/webm']
]);
const VIDEO = ['video/mp4', 'video/quicktime', 'video/webm'];

/** @param {Blob} file @param {string[]} known @param {[RegExp, string][]} byName */
function typeOf(file, known, byName) {
	const said = (file.type || '').split(';')[0].trim().toLowerCase();
	if (known.includes(said)) return said;
	const name = file instanceof File ? file.name : '';
	return byName.find(([re]) => re.test(name))?.[1] ?? '';
}
/** The type to store a recording as; empty if it isn't one the site plays. @param {Blob} file */
export const audioType = (file) => typeOf(file, AUDIO, AUDIO_BY_NAME);
/** @param {Blob} file */
export const videoType = (file) => typeOf(file, VIDEO, VIDEO_BY_NAME);

/**
 * How long a recording or film is, and the film's size. Null when this
 * browser can't read it; that doesn't stop it going up.
 * @param {string} url @param {'audio' | 'video'} kind
 * @returns {Promise<{ durationMs?: number, w?: number, h?: number } | null>}
 */
export function mediaLength(url, kind) {
	return new Promise((resolve) => {
		const el = document.createElement(kind);
		const done = (/** @type {{ durationMs?: number, w?: number, h?: number } | null} */ v) => {
			clearTimeout(slow);
			el.onloadedmetadata = el.onerror = null;
			el.removeAttribute('src');
			resolve(v);
		};
		const slow = setTimeout(() => done(null), 8000);
		el.preload = 'metadata';
		el.onloadedmetadata = () =>
			done({
				...(Number.isFinite(el.duration) && el.duration > 0 ? { durationMs: Math.round(el.duration * 1000) } : {}),
				...(el instanceof HTMLVideoElement && el.videoWidth ? { w: el.videoWidth, h: el.videoHeight } : {})
			});
		el.onerror = () => done(null);
		el.src = url;
	});
}

/**
 * One frame of a film, to show before it plays.
 * @param {string} url @returns {Promise<Blob | null>}
 */
export function filmStill(url) {
	return new Promise((resolve) => {
		const el = document.createElement('video');
		const done = (/** @type {Blob | null} */ v) => {
			clearTimeout(slow);
			el.onloadeddata = el.onseeked = el.onerror = null;
			el.removeAttribute('src');
			resolve(v);
		};
		const slow = setTimeout(() => done(null), 10_000);
		el.muted = true;
		el.playsInline = true;
		el.preload = 'auto';
		el.onerror = () => done(null);
		// A little way in: the very first frame is often black.
		el.onloadeddata = () => { el.currentTime = Math.min(0.5, (el.duration || 1) / 4); };
		el.onseeked = async () => {
			const scale = Math.min(1, 1600 / Math.max(el.videoWidth, el.videoHeight, 1));
			const canvas = document.createElement('canvas');
			canvas.width = Math.round(el.videoWidth * scale);
			canvas.height = Math.round(el.videoHeight * scale);
			if (!canvas.width || !canvas.height) return done(null);
			canvas.getContext('2d')?.drawImage(el, 0, 0, canvas.width, canvas.height);
			done(await jpeg(canvas, 0.82));
		};
		el.src = url;
	});
}

/** 1:07 @param {number | undefined} ms */
export function clock(ms) {
	const s = Math.max(0, Math.round((ms || 0) / 1000));
	return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
}
