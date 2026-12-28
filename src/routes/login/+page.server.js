import { fail, redirect } from '@sveltejs/kit';
import { ADMIN_COOKIE, adminCookieOptions, passwordMatches, startAdminSession } from '#lib/server/admin-session.js';
import { config } from '#lib/server/config.js';
import { getDb } from '#lib/server/db.js';
import { DEVICE_COOKIE, deviceCookieOptions, newDeviceCookie, verifyDeviceCookie } from '#lib/server/login-device.js';
import { createLoginThrottle } from '#lib/login-throttle.js';

// Wrong passwords are counted per address and overall, or per browser for a
// browser that has signed in before (lib/login-throttle.js, lib/server/login-device.js).
const throttle = createLoginThrottle();

/** @type {import('./$types').Actions} */
export const actions = {
	default: async ({ request, cookies, getClientAddress }) => {
		// Behind a proxy this is the proxy's address unless ADDRESS_HEADER is set
		// (see the Dockerfile); the overall limit still applies either way.
		let address = 'unknown';
		try {
			address = getClientAddress();
		} catch {
			/* no address available: everyone shares one count */
		}
		// Read the whole form before touching the count. From here to the
		// throttle's answer nothing is awaited, so attempts that arrive
		// together are judged one at a time.
		const form = await request.formData();
		const password = String(form.get('password') || '');
		const device = verifyDeviceCookie(cookies.get(DEVICE_COOKIE), config.uploadSecret);
		const result = throttle.attempt({ address, device, correct: passwordMatches(password, config.adminPassword) });
		if (!result.ok) {
			if ('wrong' in result) return fail(401, { error: 'Wrong password.' });
			const minutes = Math.ceil(result.retryAfter / 60);
			return fail(429, { error: `Too many wrong passwords. Try again in ${minutes} minute${minutes === 1 ? '' : 's'}.` });
		}
		// The cookie holds a random session token, not the password.
		cookies.set(ADMIN_COOKIE, await startAdminSession(await getDb()), adminCookieOptions());
		// Trust this browser from now on (or for another year, if it already was).
		const deviceValue = device ? /** @type {string} */ (cookies.get(DEVICE_COOKIE)) : newDeviceCookie(config.uploadSecret);
		cookies.set(DEVICE_COOKIE, deviceValue, deviceCookieOptions());
		throw redirect(303, '/admin');
	}
};
