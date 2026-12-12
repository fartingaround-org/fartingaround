/** The trusted-browser cookie for /login (src/lib/server/login-device.js). */
import assert from 'node:assert/strict';
import test from 'node:test';
import { deviceCookieOptions, newDeviceCookie, verifyDeviceCookie } from '../src/lib/server/login-device.js';

const KEY = 'k'.repeat(64);

test('a cookie this server made is recognised, with a fresh id each time', () => {
	const a = newDeviceCookie(KEY);
	const b = newDeviceCookie(KEY);
	assert.notEqual(a, b);
	assert.equal(typeof verifyDeviceCookie(a, KEY), 'string');
	assert.notEqual(verifyDeviceCookie(a, KEY), verifyDeviceCookie(b, KEY));
});

test('tampered, foreign and junk cookies are not', () => {
	const good = newDeviceCookie(KEY);
	const [id, sig] = good.split('.');
	assert.equal(verifyDeviceCookie(`${id}x.${sig}`, KEY), null, 'changed id');
	assert.equal(verifyDeviceCookie(`${id}.${sig.slice(0, -1)}A`, KEY), null, 'changed signature');
	assert.equal(verifyDeviceCookie(good, 'another key'), null, 'signed with another key');
	assert.equal(verifyDeviceCookie(newDeviceCookie('another key'), KEY), null);
	for (const junk of [undefined, '', '.', 'abc', '.abc', 'abc.', 'x'.repeat(500)]) {
		assert.equal(verifyDeviceCookie(junk, KEY), null, String(junk));
	}
	assert.equal(verifyDeviceCookie(good, ''), null, 'no key, no trust');
});

test('the cookie only goes to /login, from this site, out of reach of scripts', () => {
	const o = deviceCookieOptions();
	assert.equal(o.path, '/login');
	assert.equal(o.httpOnly, true);
	assert.equal(o.secure, true);
	assert.equal(o.sameSite, 'strict');
});
