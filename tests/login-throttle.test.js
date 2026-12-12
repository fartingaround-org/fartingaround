import test from 'node:test';
import assert from 'node:assert/strict';
import { createLoginThrottle } from '../src/lib/login-throttle.js';

const MIN = 60_000;

test('a few wrong guesses are allowed, then the address must wait', () => {
	const t = createLoginThrottle({ windowMs: 15 * MIN, perAddress: 5, overall: 50 });
	for (let i = 0; i < 5; i++) {
		assert.deepEqual(t.check('a', i * 1000), { ok: true });
		t.fail('a', i * 1000);
	}
	const blocked = t.check('a', 5000);
	assert.equal(blocked.ok, false);
	// free again when the oldest failure leaves the window
	assert.equal(/** @type {any} */ (blocked).retryAfter, (15 * MIN - 5000) / 1000);
	assert.deepEqual(t.check('a', 15 * MIN + 1), { ok: true });
});

test("one address's failures do not block another", () => {
	const t = createLoginThrottle({ perAddress: 2, overall: 50 });
	t.fail('a', 0);
	t.fail('a', 1);
	assert.equal(t.check('a', 2).ok, false);
	assert.equal(t.check('b', 2).ok, true);
});

test('a correct password clears the address', () => {
	const t = createLoginThrottle({ perAddress: 2, overall: 50 });
	t.fail('a', 0);
	t.succeed('a');
	t.fail('a', 1);
	assert.equal(t.check('a', 2).ok, true);
});

test('many addresses together hit the overall ceiling', () => {
	const t = createLoginThrottle({ windowMs: 15 * MIN, perAddress: 5, overall: 10 });
	for (let i = 0; i < 10; i++) t.fail('addr' + i, i);
	assert.equal(t.check('fresh', 20).ok, false);
	assert.equal(t.check('fresh', 15 * MIN + 10).ok, true);
});

// attempt() checks, judges and records in one step, so a burst of guesses that
// all arrive before any is answered is still counted one at a time.
test('a burst of simultaneous guesses gets only the per-address allowance', () => {
	const t = createLoginThrottle({ perAddress: 5, overall: 50 });
	const now = 1_000_000;
	const results = Array.from({ length: 30 }, () => t.attempt({ address: 'a', correct: false, now }));
	assert.equal(results.filter((r) => 'wrong' in r).length, 5, 'five are judged');
	assert.equal(results.filter((r) => 'retryAfter' in r).length, 25, 'the rest are refused unjudged');
	assert.equal(t.attempt({ address: 'a', correct: true, now }).ok, false, 'even the right password waits');
});

test('a browser that signed in before can sign in while strangers fill the overall ceiling', () => {
	const t = createLoginThrottle({ perAddress: 5, overall: 10 });
	const now = 1_000_000;
	for (let i = 0; i < 10; i++) t.attempt({ address: `guesser-${i}`, correct: false, now });
	assert.equal(t.attempt({ address: 'owner', correct: true, now }).ok, false, 'a new browser is refused');
	assert.deepEqual(t.attempt({ address: 'owner', device: 'dev1', correct: true, now }), { ok: true });
	assert.deepEqual(
		t.attempt({ address: 'guesser-0', device: 'dev1', correct: true, now }),
		{ ok: true },
		'sharing a guesser\'s address does not matter either'
	);
});

test('a trusted browser still gets only a few wrong guesses', () => {
	const t = createLoginThrottle({ perAddress: 5, overall: 50, perDevice: 5 });
	const now = 1_000_000;
	for (let i = 0; i < 5; i++) assert.ok('wrong' in t.attempt({ address: 'a', device: 'dev1', correct: false, now }));
	const blocked = t.attempt({ address: 'a', device: 'dev1', correct: true, now: now + MIN });
	assert.equal(blocked.ok, false);
	assert.equal('retryAfter' in blocked && blocked.retryAfter, 14 * 60);
	assert.deepEqual(t.attempt({ address: 'a', device: 'dev1', correct: true, now: now + 15 * MIN }), { ok: true });
});

test('a trusted browser\'s wrong guesses do not count against its address or the ceiling', () => {
	const t = createLoginThrottle({ perAddress: 5, overall: 5, perDevice: 5 });
	const now = 1_000_000;
	for (let i = 0; i < 5; i++) t.attempt({ address: 'a', device: 'dev1', correct: false, now });
	assert.deepEqual(t.check('a', now), { ok: true });
	assert.deepEqual(t.attempt({ address: 'b', correct: true, now }), { ok: true });
});

test('a right password on a trusted browser clears that browser\'s count', () => {
	const t = createLoginThrottle({ perDevice: 5 });
	const now = 1_000_000;
	for (let i = 0; i < 4; i++) t.attempt({ address: 'a', device: 'dev1', correct: false, now });
	assert.deepEqual(t.attempt({ address: 'a', device: 'dev1', correct: true, now }), { ok: true });
	for (let i = 0; i < 5; i++) assert.ok('wrong' in t.attempt({ address: 'a', device: 'dev1', correct: false, now }));
});
