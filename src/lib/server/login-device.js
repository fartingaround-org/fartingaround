/**
 * Remembers browsers the owner has signed in on, so a flood of wrong
 * passwords from strangers cannot lock the owner out (lib/login-throttle.js).
 *
 * After a correct password the browser gets a signed cookie: a random id plus
 * an HMAC of it. Only this server can make one, so a guesser has none, and a
 * guesser who copies the owner's address still has none. The cookie lets its
 * browser *try* a password; it never signs anyone in by itself. Signing out
 * leaves it in place, so the next sign-in on that browser is still trusted.
 *
 * Pure (the key is passed in): tested in tests/login-device.test.js.
 */
import { createHmac, randomBytes, timingSafeEqual } from 'node:crypto';

export const DEVICE_COOKIE = 'admin_device';
const DEVICE_DAYS = 365;

/** @param {string} key @param {string} id */
const sign = (key, id) => createHmac('sha256', key).update(`login-device:${id}`).digest('base64url');

/** A new cookie value for a browser that just signed in. @param {string} key */
export function newDeviceCookie(key) {
	const id = randomBytes(16).toString('base64url');
	return `${id}.${sign(key, id)}`;
}

/**
 * The device id in a cookie value, or null if it is missing, malformed or
 * was not signed with this key.
 * @param {string | undefined} value @param {string} key
 * @returns {string | null}
 */
export function verifyDeviceCookie(value, key) {
	if (!key || typeof value !== 'string' || value.length > 200) return null;
	const dot = value.indexOf('.');
	if (dot < 1) return null;
	const id = value.slice(0, dot);
	const given = Buffer.from(value.slice(dot + 1));
	const expected = Buffer.from(sign(key, id));
	if (given.length !== expected.length || !timingSafeEqual(given, expected)) return null;
	return id;
}

/** Only sent to /login, and only by this site's own pages. */
export function deviceCookieOptions() {
	return {
		path: '/login',
		httpOnly: true,
		secure: true,
		sameSite: /** @type {const} */ ('strict'),
		maxAge: DEVICE_DAYS * 24 * 60 * 60
	};
}
