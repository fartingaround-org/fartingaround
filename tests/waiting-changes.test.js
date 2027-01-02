/**
 * Changes to a posted story that wait for Update. Each test is named after the
 * property in docs/models/waiting-changes.als it holds the code to, and runs
 * the real repository (src/lib/server/stories.js) on a real database.
 */
import assert from 'node:assert/strict';
import { mkdtempSync } from 'node:fs';
import { registerHooks } from 'node:module';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { after, test } from 'node:test';

// The site's settings come from SvelteKit. Here: nothing set, and a folder of our own.
const settings = { DATA_DIR: mkdtempSync(path.join(tmpdir(), 'fa-waiting-')), DATABASE_URL: '' };
const names = ['ADMIN_PASSWORD', 'CAPTURE_API_TOKEN', 'DATABASE_URL', 'DATA_DIR', 'ELEVENLABS_API_KEY', 'ELEVENLABS_MODEL', 'NAV_LINKS', 'UPLOAD_ORIGIN', 'UPLOAD_SECRET'];
const source = names.map((k) => `export const ${k} = ${JSON.stringify(/** @type {any} */ (settings)[k] ?? '')};`).join('\n');
registerHooks({
	resolve: (specifier, context, next) =>
		specifier === '$app/env/private' ? { url: `data:text/javascript,${encodeURIComponent(source)}`, shortCircuit: true } : next(specifier, context)
});
const { getDb } = await import('../src/lib/server/db.js');
const stories = await import('../src/lib/server/stories.js');
const { imageFlags } = await import('../src/lib/media-access.js');
const { storyMediaRefs } = await import('../src/lib/story-media-refs.js');
const { getStoryAndWaiting, getStory, getStoryFor, listStoriesFor, listWaiting, putStory, saveWaiting, stampStory, StoryConflict, StoryGone } = stories;
after(async () => /** @type {any} */ (await getDb()).close?.());

const photo = (/** @type {string} */ id) => ({ type: 'photo', id: `b-${id}`, imageId: id });
/** @param {string} title @param {any[]} [blocks] @returns {any} */
const words = (title, blocks = []) => ({ title, date: '2026-04-01', location: '', summary: '', coverImageId: '', tags: [], blocks });
let n = 0;
/** A story that is out. @param {any} [over] */
async function posted(over = {}) {
	const slug = `s${++n}`;
	return putStory({ ...words('Posted', [photo(`${slug}-old`)]), slug, draft: false, visibility: 'public', createdAt: '', updatedAt: '', ...over });
}
const both = async (/** @type {string} */ slug) => /** @type {import('../src/lib/server/stories.js').StoryAndWaiting} */ (await getStoryAndWaiting(slug));
const version = async (/** @type {string} */ slug) => { const b = await both(slug); return (b.waiting ?? b.story).updatedAt; };
const readers = async (/** @type {string} */ slug) => (await getStoryFor(slug, {}))?.title;

test('OnlyPressed: words that wait reach no reader, by any read a visitor’s page uses', async () => {
	const s = await posted();
	await saveWaiting(s.slug, { ...s, ...words('Half a sen') }, s.updatedAt);
	assert.equal(await readers(s.slug), 'Posted');
	const everywhere = JSON.stringify([await getStory(s.slug), await stories.listStories(), await listStoriesFor({})]);
	assert.ok(!everywhere.includes('Half a sen'));
	assert.equal((await both(s.slug)).waiting?.title, 'Half a sen');

	// Update is what sends them, and then nothing waits.
	await putStory({ ...s, ...words('The whole sentence') }, { ifUpdatedAt: await version(s.slug) });
	assert.equal(await readers(s.slug), 'The whole sentence');
	assert.equal((await both(s.slug)).waiting, null);
});

test('OnlyPressed: waiting words can’t post, take back or restamp the story, whatever they say', async () => {
	const s = await posted({ visibility: 'private' });
	const { waiting, story } = await saveWaiting(s.slug, { ...s, ...words('New'), draft: true, visibility: 'public', slug: 'elsewhere' }, s.updatedAt);
	assert.equal(story.visibility, 'private');
	const read = await both(s.slug);
	for (const b of [waiting, read.waiting]) assert.ok(b);
	assert.deepEqual([read.waiting?.draft, read.waiting?.visibility, read.waiting?.slug], [false, 'private', s.slug]);
	assert.deepEqual([read.story.draft, read.story.visibility], [false, 'private']);
});

test('WaitingFilesStayPrivate: a photo only in waiting changes is restricted until Update', async () => {
	const s = await posted();
	const pic = `${s.slug}-new`;
	await saveWaiting(s.slug, { ...s, ...words('Posted', [photo(pic)]) }, s.updatedAt);
	assert.deepEqual(imageFlags(await stories.getMediaIndex(), pic), { public: false, member: false });
	assert.equal(imageFlags(await stories.getMediaIndex(), `${s.slug}-old`).public, true, 'readers still have the old one');
	await putStory({ ...s, ...words('Posted', [photo(pic)]) }, { ifUpdatedAt: await version(s.slug) });
	assert.equal(imageFlags(await stories.getMediaIndex(), pic).public, true);
	assert.equal(imageFlags(await stories.getMediaIndex(), `${s.slug}-old`).public, false);
});

test('OneWaiting: phone and laptop share it, and the second to save has to look first', async () => {
	const s = await posted();
	const laptop = await saveWaiting(s.slug, { ...s, ...words('From the laptop') }, s.updatedAt);
	await assert.rejects(saveWaiting(s.slug, { ...s, ...words('From the phone') }, s.updatedAt), (/** @type {any} */ e) => {
		assert.ok(e instanceof StoryConflict);
		assert.equal(e.current.title, 'From the laptop');
		assert.equal(e.posted?.title, 'Posted');
		return true;
	});
	// It picks up what was waiting and goes on with that.
	await saveWaiting(s.slug, { ...s, ...words('From both') }, /** @type {any} */ (laptop.waiting).updatedAt);
	assert.equal((await both(s.slug)).waiting?.title, 'From both');
	assert.deepEqual([...(await listWaiting()).keys()].filter((k) => k === s.slug), [s.slug]);
	assert.equal(await readers(s.slug), 'Posted');
});

test('UpdateSawEverything: Update from a device that hasn’t seen the waiting words is refused', async () => {
	const s = await posted();
	await saveWaiting(s.slug, { ...s, ...words('From the laptop') }, s.updatedAt);
	await assert.rejects(putStory({ ...s, ...words('From the phone') }, { ifUpdatedAt: s.updatedAt }), StoryConflict);
	await assert.rejects(stampStory(s.slug, 'draft', s.updatedAt), StoryConflict);
	assert.equal(await readers(s.slug), 'Posted');
	assert.equal((await both(s.slug)).waiting?.title, 'From the laptop');
});

test('DraftsHaveNoWaiting: a draft is itself the newest, and nothing can wait beside it', async () => {
	const s = await posted({ draft: true });
	await assert.rejects(saveWaiting(s.slug, { ...s, ...words('New') }, s.updatedAt), StoryConflict);
	await assert.rejects(stampStory(s.slug, 'public', s.updatedAt), StoryConflict, 'posting needs its words');
	assert.equal((await both(s.slug)).waiting, null);
});

test('TakeBackKeepsWords: the draft that comes back has the newest words', async () => {
	const s = await posted({ visibility: 'private' });
	await saveWaiting(s.slug, { ...s, ...words('The newest') }, s.updatedAt);
	await stampStory(s.slug, 'draft', await version(s.slug));
	const now = await both(s.slug);
	assert.deepEqual([now.story.title, now.story.draft, now.story.visibility, now.waiting], ['The newest', true, 'private', null]);
	assert.equal(/** @type {any} */ (now.story).publishedAt, /** @type {any} */ (s).publishedAt);
	assert.equal(await getStoryFor(s.slug, {}), null);
});

test('the stamp changes alone: the waiting words go on waiting', async () => {
	const s = await posted();
	await saveWaiting(s.slug, { ...s, ...words('Not yet') }, s.updatedAt);
	const before = await version(s.slug);
	const answer = await stampStory(s.slug, 'private', before);
	const now = await both(s.slug);
	assert.deepEqual(answer, now, 'the answer is what is stored');
	assert.deepEqual([now.story.title, now.story.visibility, now.waiting?.title, now.waiting?.visibility], ['Posted', 'private', 'Not yet', 'private']);
	// The other device's copy is out of date now, and hears so.
	assert.notEqual(await version(s.slug), before);
	await assert.rejects(putStory({ ...s, ...words('Later') }, { ifUpdatedAt: before }), StoryConflict);
});

test('putting it back leaves nothing waiting', async () => {
	const s = await posted();
	await saveWaiting(s.slug, { ...s, ...words('Changed') }, s.updatedAt);
	const now = await saveWaiting(s.slug, s, await version(s.slug));
	assert.equal(now.waiting, null);
	assert.equal(await version(s.slug), s.updatedAt, 'readers have had nothing new');
	assert.equal((await listWaiting()).has(s.slug), false);
});

test('a save sent twice, because its answer got lost, is not a conflict', async () => {
	const s = await posted();
	const once = await saveWaiting(s.slug, { ...s, ...words('New') }, s.updatedAt);
	const twice = await saveWaiting(s.slug, { ...s, ...words('New') }, s.updatedAt);
	assert.equal(twice.waiting?.updatedAt, once.waiting?.updatedAt);
});

test('every version has its own time, however fast they come', async () => {
	const s = await posted();
	const seen = new Set([s.updatedAt]);
	for (let i = 0; i < 20; i++) {
		await saveWaiting(s.slug, { ...s, ...words(`v${i}`) }, await version(s.slug));
		seen.add(await version(s.slug));
	}
	assert.equal(seen.size, 21);
});

test('of two saves at the same moment, one is refused and none is lost unseen', async () => {
	const s = await posted();
	const results = await Promise.allSettled([
		saveWaiting(s.slug, { ...s, ...words('One') }, s.updatedAt),
		putStory({ ...s, ...words('Two') }, { ifUpdatedAt: s.updatedAt }),
		stampStory(s.slug, 'private', s.updatedAt)
	]);
	assert.equal(results.filter((r) => r.status === 'fulfilled').length, 1);
	for (const r of results) if (r.status === 'rejected') assert.ok(r.reason instanceof StoryConflict);
});

test('a tool that mends stories leaves the waiting words, and an open editor hears of it', async () => {
	const s = await posted();
	await saveWaiting(s.slug, { ...s, ...words('Mine') }, s.updatedAt);
	const before = await version(s.slug);
	await putStory({ ...s, coords: { lat: 1, lon: 2 } }, { keepWaiting: true });
	const now = await both(s.slug);
	assert.deepEqual([now.story.coords, now.waiting?.title], [{ lat: 1, lon: 2 }, 'Mine']);
	assert.notEqual(await version(s.slug), before);
});

test('a story thrown away takes its waiting words with it, and a late save doesn’t bring it back', async () => {
	const s = await posted();
	await saveWaiting(s.slug, { ...s, ...words('Mine', [photo('lost')]) }, s.updatedAt);
	const b = await both(s.slug);
	assert.deepEqual([b.story, b.waiting].flatMap((x) => (x ? storyMediaRefs(x).imageIds : [])), [`${s.slug}-old`, 'lost'], 'both lists of files are there to clear');
	await stories.deleteStory(s.slug);
	assert.equal(await getStoryAndWaiting(s.slug), null);
	await assert.rejects(saveWaiting(s.slug, s, s.updatedAt), StoryGone);
});
