import test from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, writeFileSync, existsSync, readdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { storyToHtml, withReaderToken } from '../src/lib/server/feed-html.js';
import { extractPosterFrame, POSTER_MAX } from '../src/lib/server/video-frame.js';
import { videoPosterKey, videoPosterPath } from '../src/lib/video-poster.js';

const origin = 'https://example.org';
const story = (/** @type {object} */ video) => ({ slug: 'trip', title: 'T', date: '2026-12-02', blocks: [{ type: 'video', id: 'v1', r2Key: 'video/v1.mp4', mimeType: 'video/mp4', ...video }] });

test('a feed video without a chosen poster gets a frame of the clip as its poster', () => {
	const html = storyToHtml(story({}), origin);
	assert.match(html, /<video [^>]*poster="https:\/\/example\.org\/api\/stories\/trip\/video\/v1\/poster"/, html);
	assert.equal(videoPosterPath('trip', 'v1'), '/api/stories/trip/video/v1/poster');
});

test('a chosen poster still wins', () => {
	const html = storyToHtml(story({ posterImageId: 'abc123abc123' }), origin);
	assert.match(html, /poster="https:\/\/example\.org\/img\/abc123abc123\//, html);
	assert.ok(!html.includes('/poster"'), html);
});

test("a member's personal feed carries the token on the poster too", () => {
	const html = withReaderToken(storyToHtml(story({}), origin), origin, 'tok');
	assert.ok(html.includes('poster="https://example.org/api/stories/trip/video/v1/poster?token=tok"'), html);
});

test('the poster sits next to its clip, under a name no clip has', () => {
	assert.equal(videoPosterKey('video/v1.mp4'), 'video/v1.mp4.poster.jpg');
	assert.equal(videoPosterKey('drafts/d/a.mov'), 'drafts/d/a.mov.poster.jpg');
});

// ── the frame itself, with a real ffmpeg (skipped where there is none) ──────

const hasFfmpeg = spawnSync('ffmpeg', ['-version']).status === 0;
const dir = mkdtempSync(path.join(tmpdir(), 'fa-poster-'));

/** Make a test clip; returns its path, or null when this ffmpeg can't. */
function clip(/** @type {string} */ name, /** @type {string} */ size, /** @type {number} */ seconds, /** @type {string[]} */ extra = []) {
	const out = path.join(dir, name);
	const r = spawnSync('ffmpeg', ['-hide_banner', '-loglevel', 'error', '-f', 'lavfi', '-i', `testsrc=size=${size}:rate=25:duration=${seconds}`, '-c:v', 'mpeg4', '-q:v', '5', ...extra, '-y', out]);
	return r.status === 0 ? out : null;
}

/** Width and height from a JPEG's frame header. */
function jpegSize(/** @type {string} */ file) {
	const b = readFileSync(file);
	assert.equal(b.readUInt16BE(0), 0xffd8, 'a JPEG');
	let i = 2;
	while (i < b.length) {
		const marker = b.readUInt16BE(i);
		const len = b.readUInt16BE(i + 2);
		if (marker >= 0xffc0 && marker <= 0xffcf && ![0xffc4, 0xffc8, 0xffcc].includes(marker)) {
			return { h: b.readUInt16BE(i + 5), w: b.readUInt16BE(i + 7) };
		}
		i += 2 + len;
	}
	throw new Error('no frame header');
}

test('a landscape clip gives a JPEG no wider than the cap, in its own shape', { skip: !hasFfmpeg && 'no ffmpeg here' }, async () => {
	const input = clip('land.mp4', '1920x1080', 3);
	assert.ok(input);
	const out = path.join(dir, 'land.poster.jpg');
	assert.equal(await extractPosterFrame(input, out), true);
	assert.deepEqual(jpegSize(out), { w: POSTER_MAX, h: 675 });
	assert.deepEqual(readdirSync(dir).filter((f) => f.includes('.part')), [], 'no temp file left behind');
});

test('a small clip is not blown up', { skip: !hasFfmpeg && 'no ffmpeg here' }, async () => {
	const input = clip('small.mp4', '320x240', 2);
	assert.ok(input);
	const out = path.join(dir, 'small.poster.jpg');
	assert.equal(await extractPosterFrame(input, out), true);
	assert.deepEqual(jpegSize(out), { w: 320, h: 240 });
});

test('a clip shorter than a second still gets its first frame', { skip: !hasFfmpeg && 'no ffmpeg here' }, async () => {
	const input = clip('short.mp4', '640x360', 0.4);
	assert.ok(input);
	const out = path.join(dir, 'short.poster.jpg');
	assert.equal(await extractPosterFrame(input, out), true);
	assert.deepEqual(jpegSize(out), { w: 640, h: 360 });
});

test("a phone clip filmed upright comes out upright", { skip: !hasFfmpeg && 'no ffmpeg here' }, async (t) => {
	const land = clip('rot-src.mp4', '1280x720', 2);
	assert.ok(land);
	// How phones store portrait video: landscape pixels plus a rotation.
	const rotated = path.join(dir, 'rot.mp4');
	if (spawnSync('ffmpeg', ['-hide_banner', '-loglevel', 'error', '-display_rotation', '90', '-i', land, '-c', 'copy', '-y', rotated]).status !== 0) {
		t.skip('this ffmpeg cannot write a rotation');
		return;
	}
	const out = path.join(dir, 'rot.poster.jpg');
	assert.equal(await extractPosterFrame(rotated, out), true);
	assert.deepEqual(jpegSize(out), { w: 675, h: POSTER_MAX });
});

test('a file that is not a video gives no poster and leaves nothing behind', { skip: !hasFfmpeg && 'no ffmpeg here' }, async () => {
	const input = path.join(dir, 'not-a-video.mp4');
	writeFileSync(input, 'hello');
	const out = path.join(dir, 'bad.poster.jpg');
	assert.equal(await extractPosterFrame(input, out), false);
	assert.equal(existsSync(out), false);
});

test('without ffmpeg there is simply no poster', async () => {
	const out = path.join(dir, 'none.poster.jpg');
	assert.equal(await extractPosterFrame(path.join(dir, 'whatever.mp4'), out, { ffmpeg: path.join(dir, 'no-such-ffmpeg') }), false);
	assert.equal(existsSync(out), false);
});
