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
