/**
 * Tests for src/lib/story-save.js and the conditional write in
 * src/lib/server/stories.js: what an autosave may never do, and that two
 * editors can't write over each other unseen.
 */
import assert from 'node:assert/strict';
import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { test } from 'node:test';
import { migrate, openSqlite } from '../src/lib/server/db.js';
import { writeStoryRow } from '../src/lib/server/stories.js';
import { changesNothing, contentOf, mergeSave } from '../src/lib/story-save.js';

/** @returns {any} */
const story = (over = {}) => ({
	slug: 's', title: 'Old', date: '2026-04-01', location: 'Lisbon', summary: '', coverImageId: '', tags: ['a'],
	blocks: [{ type: 'text', id: 'b1', body: 'hi' }], draft: true, visibility: 'private',
	createdAt: '2026-04-01T00:00:00.000Z', updatedAt: '2026-04-02T00:00:00.000Z', astro: { moon: 1 }, ...over
});

test('an autosave keeps a draft a draft, a posted story posted, and who can see it as it was, whatever it asks for', () => {
	for (const draft of [false, true, undefined, 0]) {
		for (const visibility of ['public', 'private', undefined, 'nonsense']) {
			const next = mergeSave(story(), { ...contentOf(story({ title: 'New' })), autosave: true, draft, visibility });
			assert.equal(next.draft, true);
			assert.equal(next.visibility, 'private');
			assert.equal(next.title, 'New');
			const posted = mergeSave(story({ draft: false }), { ...contentOf(story({ title: 'New' })), autosave: true, draft, visibility });
			assert.equal(posted.draft, false);
			assert.equal(posted.visibility, 'private');
		}
	}
});

test('an ordinary save sets both', () => {
	const next = mergeSave(story(), { ...contentOf(story()), draft: false, visibility: 'public' });
	assert.equal(next.draft, false);
	assert.equal(next.visibility, 'public');
	assert.equal(mergeSave(story(), { ...contentOf(story()), draft: false }).visibility, 'private');
});

test('what the editor does not show is kept', () => {
	const next = /** @type {any} */ (mergeSave(story({ publishedAt: 'x' }), { ...contentOf(story()), autosave: true }));
	assert.deepEqual(next.astro, { moon: 1 });
	assert.equal(next.publishedAt, 'x');
	assert.equal(next.createdAt, story().createdAt);
});

test('a half-typed date keeps the last good one', () => {
	for (const date of ['', '2026-4', undefined, null]) assert.equal(mergeSave(story(), { ...contentOf(story()), date }).date, '2026-04-01');
	assert.equal(mergeSave(story(), { ...contentOf(story()), date: '2026-05-06' }).date, '2026-05-06');
});

test('coords: unmentioned stays, null clears, a pair sets, nonsense is ignored', () => {
	const at = { lat: 1, lon: 2 };
	const { coords: _c, ...rest } = contentOf(story());
	assert.deepEqual(mergeSave(story({ coords: at }), rest).coords, at);
	assert.equal(mergeSave(story({ coords: at }), { ...rest, coords: null }).coords, undefined);
	assert.deepEqual(mergeSave(story({ coords: at }), { ...rest, coords: { lat: 3, lon: 4 } }).coords, { lat: 3, lon: 4 });
	assert.deepEqual(mergeSave(story({ coords: at }), { ...rest, coords: { lat: 300, lon: 4 } }).coords, at);
});

test('sending the same save twice changes nothing the second time', () => {
	const body = JSON.parse(JSON.stringify({ ...contentOf(story({ title: 'New', coords: { lat: 1, lon: 2 } })), autosave: true }));
	const once = JSON.parse(JSON.stringify(mergeSave(story(), body)));
	assert.equal(changesNothing(story(), once), false);
	assert.equal(changesNothing(once, mergeSave(once, body)), true);
	assert.equal(changesNothing(once, mergeSave(once, { ...body, title: 'Newer' })), false);
	// posting is a change even when no word of the story is
	assert.equal(changesNothing(once, mergeSave(once, { ...body, autosave: false, draft: false })), false);
});

test('a conditional write only lands on the version it was based on, and never brings a story back', async () => {
	const db = await openSqlite(path.join(mkdtempSync(path.join(tmpdir(), 'fa-save-')), 'test.db'));
	await migrate(db);
	const stored = async () => JSON.parse((await db.get('SELECT doc FROM stories WHERE slug = ?', ['s']))?.doc ?? 'null');
	const v = (/** @type {number} */ n, over = {}) => story({ updatedAt: `2026-04-0${n}T00:00:00.000Z`, title: `v${n}`, ...over });

	assert.equal(await writeStoryRow(db, v(1)), true);
	assert.equal(await writeStoryRow(db, v(9)), false, 'a new story never lands on one that is there');
	// laptop and phone both started from version 1; the phone posts first
	assert.equal(await writeStoryRow(db, v(2, { draft: false }), { updatedAt: v(1).updatedAt }), true);
	assert.equal(await writeStoryRow(db, v(3), { updatedAt: v(1).updatedAt }), false);
	assert.equal((await stored()).title, 'v2');
	assert.equal((await stored()).draft, false);
	assert.equal((await db.get('SELECT draft FROM stories'))?.draft, 0);

	assert.equal(await writeStoryRow(db, v(3, { date: '2027-01-01' }), { updatedAt: v(2).updatedAt }), true);
	assert.equal((await db.get('SELECT date FROM stories'))?.date, '2027-01-01');

	await db.run('DELETE FROM stories WHERE slug = ?', ['s']);
	assert.equal(await writeStoryRow(db, v(4), { updatedAt: v(3).updatedAt }), false);
	assert.equal(await stored(), null);
});
