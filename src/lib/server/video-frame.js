/**
 * One still frame from a video file, as a JPEG, with ffmpeg. This is the
 * poster a video shows before it plays: feed readers and the phone app show
 * it in place of the player's stock placeholder.
 *
 * Plain Node (no SvelteKit imports), so the tests can run it directly.
 * The image installs ffmpeg (Dockerfile); elsewhere, set FFMPEG_PATH or have
 * `ffmpeg` on the PATH. Without it, no poster is made and the caller says so.
 */

import { spawn } from 'node:child_process';
import { rename, stat, unlink } from 'node:fs/promises';

/** The longest side of a poster, in pixels: the feed's own image size. */
export const POSTER_MAX = 1200;

/**
 * Write one frame of `input` to `output` as a JPEG no larger than
 * POSTER_MAX on its longest side. Takes the frame one second in (the very
 * first frame of a phone clip is often dark or blurred), or the first frame
 * of a clip shorter than that. The file appears under `output` only once it
 * is complete.
 *
 * @param {string} input   path of the video
 * @param {string} output  path for the JPEG
 * @param {{ ffmpeg?: string, timeoutMs?: number }} [opts]
 * @returns {Promise<boolean>}  false when no frame could be made
 */
export async function extractPosterFrame(input, output, opts = {}) {
	const ffmpeg = opts.ffmpeg || process.env.FFMPEG_PATH || 'ffmpeg';
	const timeoutMs = opts.timeoutMs ?? 30_000;
	const tmp = `${output}.${process.pid}.${Date.now()}.part.jpg`;
	try {
		for (const at of ['1', '0']) {
			await run(ffmpeg, [
				'-hide_banner', '-loglevel', 'error', '-nostdin',
				// -ss before -i: a fast seek to the nearest keyframe, then decode forward.
				'-ss', at, '-i', input,
				'-frames:v', '1', '-an',
				// Fit inside POSTER_MAX x POSTER_MAX, never upscaled. ffmpeg applies a
				// phone clip's rotation first, so portrait clips come out portrait.
				'-vf', `scale='min(${POSTER_MAX},iw)':'min(${POSTER_MAX},ih)':force_original_aspect_ratio=decrease`,
				'-q:v', '4', '-f', 'image2', '-y', tmp
			], timeoutMs).catch(() => {});
			// Seeking past the end of a short clip "succeeds" with no frame written.
			if ((await stat(tmp).catch(() => null))?.size) {
				await rename(tmp, output);
				return true;
			}
		}
		return false;
	} finally {
		await unlink(tmp).catch(() => {});
	}
}

/** Run a command to completion; reject on a non-zero exit, a spawn error or the timeout. */
function run(/** @type {string} */ cmd, /** @type {string[]} */ args, /** @type {number} */ timeoutMs) {
	return new Promise((resolve, reject) => {
		const child = spawn(cmd, args, { stdio: ['ignore', 'ignore', 'pipe'] });
		let err = '';
		child.stderr.on('data', (d) => {
			if (err.length < 2000) err += d;
		});
		const timer = setTimeout(() => child.kill('SIGKILL'), timeoutMs);
		child.on('error', (e) => {
			clearTimeout(timer);
			reject(e);
		});
		child.on('close', (code) => {
			clearTimeout(timer);
			if (code === 0) resolve(undefined);
			else reject(new Error(`${cmd} exited ${code}: ${err.trim()}`));
		});
	});
}
