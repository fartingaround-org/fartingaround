/**
 * Everything on its way up from the editor: photos, recordings, films.
 *
 * Adding a file answers at once with a job; the story holds its place with
 * the job's id (lib/pending.js) and goes on. Jobs run a few at a time, try
 * again by themselves when the server can't be reached, and wait for the
 * connection when there is none. One that the server refuses stops and says so.
 */
import { onDestroy } from 'svelte';
import { readPhotoExif } from './photo-exif.js';
import { Unreachable, sendFile } from './send-file.js';
import { audioType, filmStill, mediaLength, preparePhoto, videoType } from './media-files.js';

/** @typedef {'photo' | 'audio' | 'video'} Kind */
/**
 * @typedef {Object} Job
 * @property {string} id
 * @property {Kind} kind
 * @property {string} name
 * @property {'waiting' | 'going' | 'failed'} state
 * @property {number} part       0 to 1
 * @property {string} error      why it failed, when it did
 * @property {string} preview    an address this page can show it from until it is up
 */

const AT_ONCE = 3;
const TRY_AGAIN_MS = [1500, 4000, 10_000, 20_000];
const PHOTO_NAME = /\.(jpe?g|png|webp|gif|avif|heic|heif)$/i;

/** @param {File} file */
export const isPhoto = (file) => file.type.startsWith('image/') || PHOTO_NAME.test(file.name);

const byName = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });
/** Photos in the order they were taken, which for phones and cameras is the order of their names. @param {Iterable<File>} files */
export const photosFrom = (files) => [...files].filter(isPhoto).sort((a, b) => byName.compare(a.name, b.name));

/**
 * Call while the page component is being set up.
 * @param {{
 *   onLanded: (id: string, fields: Record<string, unknown>, kind: Kind) => void,
 *   onMeasured?: (id: string, size: { w: number, h: number }) => void
 * }} on
 */
export function createUploads({ onLanded, onMeasured }) {
	/** @type {Job[]} */
	let jobs = $state([]);
	/** @type {Map<string, { file: Blob, tries: number, extra: Record<string, any> }>} */
	const behind = new Map();
	/** @type {Set<ReturnType<typeof setTimeout>>} */
	const timers = new Set();
	const stop = new AbortController();
	let going = 0;
	let nth = 0;
	const stamp = Math.random().toString(36).slice(2, 8);

	/**
	 * @param {Blob} file @param {Kind} kind
	 * @param {{ name?: string, durationMs?: number }} [extra]
	 * @returns {Job}
	 */
	function add(file, kind, extra = {}) {
		const id = `up-${stamp}-${++nth}`;
		behind.set(id, { file, tries: 0, extra });
		jobs.push({
			id,
			kind,
			name: extra.name || (file instanceof File ? file.name : ''),
			state: 'waiting',
			part: 0,
			error: '',
			preview: URL.createObjectURL(file)
		});
		pump();
		return jobs[jobs.length - 1];
	}

	function pump() {
		if (stop.signal.aborted || globalThis.navigator?.onLine === false) return;
		while (going < AT_ONCE) {
			const job = jobs.find((j) => j.state === 'waiting' && !resting.has(j.id));
			if (!job) return;
			run(job);
		}
	}
	/** Jobs taking a breath before they try again. @type {Set<string>} */
	const resting = new Set();

	/** @param {Job} job */
	async function run(job) {
		const own = behind.get(job.id);
		if (!own) return;
		going++;
		job.state = 'going';
		job.part = 0;
		try {
			const fields = await SEND[job.kind](job, own.file, own.extra);
			forget(job.id);
			onLanded(job.id, fields, job.kind);
		} catch (e) {
			if (stop.signal.aborted || !behind.has(job.id)) return;
			if (e instanceof Unreachable && own.tries < TRY_AGAIN_MS.length) {
				job.state = 'waiting';
				rest(job.id, TRY_AGAIN_MS[own.tries++]);
			} else {
				job.state = 'failed';
				job.error = e instanceof Error ? e.message : String(e);
			}
		} finally {
			going--;
			pump();
		}
	}

	/** @param {string} id @param {number} ms */
	function rest(id, ms) {
		resting.add(id);
		const t = setTimeout(() => {
			timers.delete(t);
			resting.delete(id);
			pump();
		}, ms);
		timers.add(t);
	}

	/** Done with a job, one way or the other. @param {string} id */
	function forget(id) {
		const job = jobs.find((j) => j.id === id);
		behind.delete(id);
		resting.delete(id);
		jobs = jobs.filter((j) => j.id !== id);
		// The page may still be showing the preview for a moment.
		if (job) setTimeout(() => URL.revokeObjectURL(job.preview), 60_000);
	}

	/** Try the ones that stopped again. @param {string} [id] just this one */
	function retry(id) {
		for (const job of jobs) {
			if (job.state !== 'failed' || (id && job.id !== id)) continue;
			const own = behind.get(job.id);
			if (own) own.tries = 0;
			job.state = 'waiting';
			job.error = '';
		}
		pump();
	}

	/** The connection is back. */
	function online() {
		resting.clear();
		for (const own of behind.values()) own.tries = 0;
		pump();
	}

	/** @type {Record<Kind, (job: Job, file: any, extra: Record<string, any>) => Promise<Record<string, unknown>>>} */
	const SEND = {
		async photo(job, file) {
			// Where and when it was taken is read from the untouched file: making it smaller loses that.
			const exif = await readPhotoExif(file);
			const ready = await preparePhoto(file);
			if (ready.w && ready.h) onMeasured?.(job.id, { w: ready.w, h: ready.h });
			const fd = new FormData();
			fd.append('file', ready.blob, job.name || 'photo.jpg');
			const answer = await sendFile('/admin/api/upload', fd, { onProgress: (p) => (job.part = p), signal: stop.signal });
			if (!answer?.imageId) throw new Unreachable('No answer from the server.');
			const w = ready.w || answer.w || undefined;
			const h = ready.h || answer.h || undefined;
			return {
				imageId: answer.imageId,
				...(w && h ? { w, h } : {}),
				...(exif?.takenAt ? { takenAt: exif.takenAt } : {}),
				// Private: the server keeps it from readers until a place is chosen on purpose.
				...(exif ? { exif } : {})
			};
		},
		async audio(job, file, extra) {
			const mimeType = audioType(file);
			if (!mimeType) throw new Error("That isn't a sound file this site can play.");
			const durationMs = extra.durationMs || (await mediaLength(job.preview, 'audio'))?.durationMs;
			const { id, key } = await sendMedia(job, file, 'audio', mimeType);
			return { id, key, mimeType, ...(durationMs ? { durationMs } : {}) };
		},
		async video(job, file) {
			const mimeType = videoType(file);
			if (!mimeType) throw new Error('This site plays MP4, WebM and MOV films. Save it as an MP4 first.');
			const about = await mediaLength(job.preview, 'video');
			const still = about ? await filmStill(job.preview).catch(() => null) : null;
			const { key } = await sendMedia(job, file, 'video', mimeType);
			let posterImageId;
			if (still) {
				const fd = new FormData();
				fd.append('file', still, 'still.jpg');
				posterImageId = (await sendFile('/admin/api/upload', fd, { signal: stop.signal }).catch(() => null))?.imageId;
			}
			return {
				r2Key: key,
				mimeType,
				...(about?.durationMs ? { durationMs: about.durationMs } : {}),
				...(about?.w && about?.h ? { aspect: `${about.w}/${about.h}` } : {}),
				...(posterImageId ? { posterImageId } : {})
			};
		}
	};

	/**
	 * Recordings and films can be hundreds of megabytes: they go straight to
	 * the store, to an address the server signs for this one file.
	 * @param {Job} job @param {Blob} file @param {'audio' | 'video'} kind @param {string} mimeType
	 * @returns {Promise<{ id: string, key: string }>}
	 */
	async function sendMedia(job, file, kind, mimeType) {
		const json = (/** @type {unknown} */ body) => new Blob([JSON.stringify(body)], { type: 'application/json' });
		const to = await sendFile('/api/v1/media/sign', json({ kind, mimeType }), { type: 'application/json', signal: stop.signal });
		if (!to?.url || !to.key) throw new Unreachable('No answer from the server.');
		await sendFile(to.url, file, { method: 'PUT', type: mimeType, onProgress: (p) => (job.part = p), signal: stop.signal });
		await sendFile('/api/v1/media/confirm', json({ key: to.key }), { type: 'application/json', signal: stop.signal });
		return { id: to.id, key: to.key };
	}

	onDestroy(() => {
		stop.abort();
		for (const t of timers) clearTimeout(t);
		for (const j of jobs) URL.revokeObjectURL(j.preview);
	});

	return {
		get jobs() { return jobs; },
		/** @param {string | undefined} id */
		job: (id) => (id ? jobs.find((j) => j.id === id) : undefined),
		add, retry, forget, online
	};
}

/** @typedef {ReturnType<typeof createUploads>} Uploads */
