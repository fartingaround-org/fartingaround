import test from 'node:test';
import assert from 'node:assert/strict';
import { isBlankCard } from '../src/lib/blank-card.js';

const blank = { slug: 'x', title: '', draft: true, blocks: [], tags: [], location: '', summary: '' };

test('a card with nothing on it can be put back', () => {
	assert.ok(isBlankCard(blank));
	assert.ok(isBlankCard({ ...blank, title: '  ', blocks: [{ type: 'text', id: 'a', body: ' \n' }] }));
});

test('anything at all on it keeps it', () => {
	for (const some of [
		{ title: 'A' }, { summary: 'b' }, { location: 'Reno' }, { coverImageId: 'c' }, { tags: ['d'] }, { coords: { lat: 1, lon: 2 } },
		{ blocks: [{ type: 'text', id: 'a', body: 'hi' }] }, { blocks: [{ type: 'divider', id: 'a' }] }, { blocks: [{ type: 'photo', id: 'a', imageId: '' }] }
	]) assert.equal(isBlankCard({ ...blank, ...some }), false, JSON.stringify(some));
});

test('a story that is out, or ever was, is never one', () => {
	assert.equal(isBlankCard({ ...blank, draft: false }), false);
	assert.equal(isBlankCard({ ...blank, publishedAt: '2026-12-31T00:00:00Z' }), false);
	assert.equal(isBlankCard(null), false);
});
