import test from 'node:test';
import assert from 'node:assert/strict';
import { MAX_CACHED_VARIANTS, variantsToEvict } from '../src/lib/variant-cache.js';

const files = (/** @type {number} */ n) => Array.from({ length: n }, (_, i) => ({ name: `v${i}.jpg`, mtimeMs: 1000 + i }));

test('nothing is dropped at or under the cap', () => {
	assert.deepEqual(variantsToEvict(files(MAX_CACHED_VARIANTS)), []);
	assert.deepEqual(variantsToEvict([]), []);
});

test('the oldest go first, down to the cap', () => {
	assert.deepEqual(variantsToEvict(files(5), undefined, 3), ['v0.jpg', 'v1.jpg']);
});

test('the variant just written is never dropped, even if its clock is oldest', () => {
	const list = [{ name: 'new.jpg', mtimeMs: 1 }, ...files(3)];
	assert.deepEqual(variantsToEvict(list, 'new.jpg', 3), ['v0.jpg']);
});
