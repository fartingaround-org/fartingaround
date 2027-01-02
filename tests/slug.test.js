import test from 'node:test';
import assert from 'node:assert/strict';
import { addressOnPosting, toSlug } from '../src/lib/slug.js';

const draft = { slug: '2026-12-31-2', draft: true };
const out = { title: 'The Snail on the Kerb', draft: false };

test('a draft that began as a date takes its title for an address when it is first posted', () => {
	assert.equal(addressOnPosting(draft, out), 'the-snail-on-the-kerb');
});

test('an address never changes once the story has been out', () => {
	assert.equal(addressOnPosting({ ...draft, draft: false }, out), '', 'it is out');
	assert.equal(addressOnPosting({ ...draft, publishedAt: '2026-12-31T10:00:00Z' }, out), '', 'it was out, and was taken back');
});

test('it stays where it is while it is a draft, without a title, or with an address of its own', () => {
	assert.equal(addressOnPosting(draft, { ...out, draft: true }), '');
	assert.equal(addressOnPosting(draft, { ...out, title: '  ' }), '');
	assert.equal(addressOnPosting(draft, { ...out, title: 'Untitled' }), '');
	assert.equal(addressOnPosting(draft, { ...out, title: '東京' }), '', 'nothing in it an address can hold');
	assert.equal(addressOnPosting({ ...draft, slug: 'picked-by-hand' }, out), '');
});

test('accents and punctuation', () => assert.equal(toSlug('Café, encore!'), 'cafe-encore'));
