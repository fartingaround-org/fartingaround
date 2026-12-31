/** Tests for src/lib/client/autosave.js, one per promise in its header. */
import assert from 'node:assert/strict';
import { beforeEach, mock, test } from 'node:test';
import { createAutosave } from '../src/lib/client/autosave.js';

/** @type {any} */
let world;

/** Let promises settle without moving the clock. */
const settle = async () => {
	for (let i = 0; i < 20; i++) await Promise.resolve();
};
const pass = async (/** @type {number} */ ms) => {
	mock.timers.tick(ms);
	await settle();
};

beforeEach(() => {
	mock.timers.reset();
	mock.timers.enable({ apis: ['setTimeout', 'Date'], now: 1_000_000 });
	const w = { doc: 'a', sent: /** @type {string[]} */ ([]), phases: /** @type {string[]} */ ([]), answers: /** @type {((r: any) => void)[]} */ ([]), hold: false, next: /** @type {any} */ ({ ok: true }) };
	world = {
		w,
		make: (options = {}) =>
			createAutosave({
				read: () => w.doc,
				send: (doc) => {
					w.sent.push(doc);
					if (w.hold) return new Promise((r) => w.answers.push(r));
					return Promise.resolve(w.next);
				},
				onPhase: (p) => w.phases.push(p),
				...options
			})
	};
});

test('nothing is sent until something changes, or when a change is undone', async () => {
	const { w, make } = world;
	const s = make();
	s.touch();
	await pass(60_000);
	w.doc = 'ab';
	s.touch();
	w.doc = 'a';
	s.touch();
	await pass(60_000);
	assert.deepEqual(w.sent, []);
	assert.equal(w.phases.at(-1), 'saved');
});

test('a pause in typing saves once', async () => {
	const { w, make } = world;
	const s = make();
	for (const d of ['ab', 'abc', 'abcd']) {
		w.doc = d;
		s.touch();
		await pass(300);
	}
	assert.deepEqual(w.sent, []);
	await pass(1200);
	assert.deepEqual(w.sent, ['abcd']);
	assert.equal(w.phases.at(-1), 'saved');
	await pass(60_000);
	assert.equal(w.sent.length, 1);
});

test('someone who never stops typing is still saved', async () => {
	const { w, make } = world;
	const s = make();
	for (let i = 0; i < 40; i++) {
		w.doc += 'x';
		s.touch();
		await pass(500);
	}
	assert.ok(w.sent.length >= 2, `saved ${w.sent.length} times in 20 seconds`);
});

test('one save at a time, and words typed meanwhile are saved next', async () => {
	const { w, make } = world;
	const s = make();
	w.hold = true;
	w.doc = 'ab';
	s.touch();
	await pass(1200);
	w.doc = 'abc';
	s.touch();
	await pass(60_000);
	assert.deepEqual(w.sent, ['ab'], 'the second waits for the first');
	w.answers.shift()({ ok: true });
	await settle();
	assert.equal(w.phases.at(-1), 'waiting', 'not called saved while something is unsaved');
	await pass(1200);
	assert.deepEqual(w.sent, ['ab', 'abc']);
	w.answers.shift()({ ok: true });
	await settle();
	assert.equal(w.phases.at(-1), 'saved');
});

test('after a lost answer the same thing is sent again before anything newer', async () => {
	const { w, make } = world;
	const s = make();
	w.next = { ok: false, retry: true };
	w.doc = 'ab';
	s.touch();
	await pass(1200);
	assert.equal(w.phases.at(-1), 'retrying');
	w.doc = 'abc';
	s.touch();
	w.next = { ok: true };
	await pass(2000);
	await pass(1200);
	assert.deepEqual(w.sent, ['ab', 'ab', 'abc']);
	assert.equal(w.phases.at(-1), 'saved');
});

test('retries wait longer each time, up to a limit, and never give up', async () => {
	const { w, make } = world;
	const s = make();
	w.next = { ok: false, retry: true };
	w.doc = 'ab';
	s.touch();
	await pass(1200);
	for (const ms of [2000, 4000, 8000, 16000, 30000, 30000, 30000]) {
		const before = w.sent.length;
		await pass(ms - 1);
		assert.equal(w.sent.length, before, `not before ${ms}`);
		await pass(1);
		assert.equal(w.sent.length, before + 1, `at ${ms}`);
	}
	s.retryNow();
	await settle();
	assert.equal(w.sent.length, 9);
});

test('a send that throws counts as a lost answer', async () => {
	const { w } = world;
	let tries = 0;
	const s = createAutosave({ read: () => w.doc, send: async () => { if (!tries++) throw new Error('offline'); return { ok: true }; } });
	w.doc = 'ab';
	assert.equal(await s.flush(), false);
	await pass(2000);
	assert.equal(tries, 2);
	assert.equal(await s.flush(), true);
});

test('when the server refuses, it stops until told to go on', async () => {
	const { w, make } = world;
	const s = make();
	w.next = { ok: false, retry: false };
	w.doc = 'ab';
	s.touch();
	await pass(1200);
	assert.equal(w.phases.at(-1), 'paused');
	w.doc = 'abc';
	s.touch();
	s.retryNow();
	await pass(120_000);
	assert.equal(await s.flush(), false);
	assert.deepEqual(w.sent, ['ab']);
	w.next = { ok: true };
	s.resume();
	await pass(1200);
	assert.deepEqual(w.sent, ['ab', 'abc']);
});

test('flush saves everything now, including what was typed while saving', async () => {
	const { w, make } = world;
	const s = make();
	w.hold = true;
	w.doc = 'ab';
	const done = s.flush();
	await settle();
	w.doc = 'abc';
	w.answers.shift()({ ok: true });
	await settle();
	assert.deepEqual(w.sent, ['ab', 'abc']);
	w.answers.shift()({ ok: true });
	assert.equal(await done, true);
	await pass(60_000);
	assert.equal(w.sent.length, 2, 'no leftover timer');
});

test('pause waits for a save on its way, then nothing more is sent', async () => {
	const { w, make } = world;
	const s = make();
	w.hold = true;
	w.doc = 'ab';
	s.touch();
	await pass(1200);
	let over = false;
	const paused = s.pause().then(() => (over = true));
	await settle();
	assert.equal(over, false);
	w.answers.shift()({ ok: true });
	await paused;
	w.doc = 'abc';
	s.touch();
	await pass(60_000);
	assert.deepEqual(w.sent, ['ab']);
	assert.equal(w.phases.at(-1), 'paused');
});

test('a pause during a failing save ends the retries', async () => {
	const { w, make } = world;
	const s = make();
	w.hold = true;
	w.doc = 'ab';
	s.touch();
	await pass(1200);
	const paused = s.pause();
	w.answers.shift()({ ok: false, retry: true });
	await paused;
	await pass(120_000);
	assert.equal(w.sent.length, 1);
});

test('started paused, it does nothing until resumed; resume can say what is stored', async () => {
	const { w, make } = world;
	const s = make({ paused: true });
	w.doc = 'posted text';
	s.touch();
	await pass(60_000);
	assert.deepEqual(w.sent, []);
	s.resume('posted text');
	await pass(60_000);
	assert.deepEqual(w.sent, []);
	s.resume('something older');
	await pass(1200);
	assert.deepEqual(w.sent, ['posted text']);
});
