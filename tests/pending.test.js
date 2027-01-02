import test from 'node:test';
import assert from 'node:assert/strict';
import { giveUp, land, pendingIds, withoutPending } from '../src/lib/pending.js';

const text = { type: 'text', id: 't', body: 'hi' };
const photo = (o = {}) => ({ type: 'photo', id: 'p', imageId: '', pending: 'u1', caption: 'a dog', ...o });
const dump = (...photos) => ({ type: 'dump', id: 'd', photos });
const landed = (id, fields) => new Map([[id, fields]]);

test('what is saved holds nothing that has not landed', () => {
	const blocks = [text, photo(), dump({ imageId: 'x' }, { imageId: '', pending: 'u2' }), dump({ imageId: '', pending: 'u3' })];
	const saved = withoutPending(blocks);
	assert.deepEqual(saved, [text, dump({ imageId: 'x' })]);
	assert.ok(!JSON.stringify(saved).includes('pending'));
});

test('a story with nothing waiting is saved exactly as it is', () => {
	const blocks = [text, photo({ pending: undefined, imageId: 'a' }), dump({ imageId: 'x' })];
	assert.equal(JSON.stringify(withoutPending(blocks)), JSON.stringify(blocks));
	assert.equal(withoutPending(blocks)[0], text);
});

test('a photo being replaced keeps its old file until the new one lands', () => {
	const b = photo({ imageId: 'old' });
	assert.deepEqual(withoutPending([b]), [{ type: 'photo', id: 'p', imageId: 'old', caption: 'a dog' }]);
	assert.equal(land([b], landed('u1', { imageId: 'new' }))[0].imageId, 'new');
	assert.equal(giveUp([b], 'u1')[0].imageId, 'old');
});

test('half a pair waits for the other half', () => {
	const pair = { type: 'diptych', id: 'x', left: { imageId: 'l' }, right: { imageId: '', pending: 'u1' } };
	assert.deepEqual(withoutPending([pair]), []);
	assert.equal(land([pair], landed('u1', { imageId: 'r' }))[0].right.imageId, 'r');
});

test('landing keeps what was written meanwhile, wherever the photo is by then', () => {
	const moved = [dump({ imageId: 'a' }, { imageId: '', pending: 'u1', caption: 'typed while it went up', section: 'Later' }), text];
	const [d] = land(moved, landed('u1', { imageId: 'z', w: 4, h: 3 }));
	assert.deepEqual(d.photos[1], { imageId: 'z', w: 4, h: 3, caption: 'typed while it went up', section: 'Later' });
	assert.equal(land(moved, landed('someone-else', { imageId: 'q' }))[1], text);
});

test('a spoken caption waits without holding its photo back', () => {
	const d = dump({ imageId: 'a', audio: { pending: 'u5' } });
	assert.deepEqual(withoutPending([d]), [dump({ imageId: 'a' })]);
	assert.deepEqual(pendingIds([d]), new Set(['u5']));
	assert.deepEqual(land([d], landed('u5', { id: 's', key: 'audio/s.webm' }))[0].photos[0].audio, { id: 's', key: 'audio/s.webm' });
});

test('recordings and films wait the same way', () => {
	const v = { type: 'video', id: 'v', r2Key: '', pending: 'u9', caption: 'gulls' };
	assert.deepEqual(withoutPending([v]), []);
	assert.deepEqual(land([v], landed('u9', { r2Key: 'video/x.mp4', mimeType: 'video/mp4' })), [
		{ type: 'video', id: 'v', r2Key: 'video/x.mp4', caption: 'gulls', mimeType: 'video/mp4' }
	]);
	assert.deepEqual(giveUp([v, text], 'u9'), [text]);

	const a = { type: 'audio', id: 'a', r2Key: '', mimeType: '', pending: 'u8', caption: 'wind' };
	assert.deepEqual(land([a], landed('u8', { id: 's', key: 'audio/s.webm', mimeType: 'audio/webm', durationMs: 9 })), [
		{ type: 'audio', id: 'a', r2Key: 'audio/s.webm', caption: 'wind', mimeType: 'audio/webm', durationMs: 9 }
	]);
});

test('giving up on the only photo of a pile takes the pile with it', () => {
	assert.deepEqual(giveUp([dump({ imageId: '', pending: 'u1' })], 'u1'), []);
	assert.equal(giveUp([dump({ imageId: 'a' }, { imageId: '', pending: 'u1' })], 'u1')[0].photos.length, 1);
});
