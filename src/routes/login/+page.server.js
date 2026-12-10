import { fail, redirect } from '@sveltejs/kit';
import { ADMIN_COOKIE, adminCookieOptions, passwordMatches, startAdminSession } from '#lib/server/admin-session.js';
import { config } from '#lib/server/config.js';
import { getDb } from '#lib/server/db.js';
import { createLoginThrottle } from '#lib/login-throttle.js';

// Wrong passwords are counted per address and overall (lib/login-throttle.js).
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
		const allowed = throttle.check(address);
		if (!allowed.ok) {
			const minutes = Math.ceil(allowed.retryAfter / 60);
			return fail(429, { error: `Too many wrong passwords. Try again in ${minutes} minute${minutes === 1 ? '' : 's'}.` });
		}

		const form = await request.formData();
		const password = String(form.get('password') || '');

		if (!passwordMatches(password, config.adminPassword)) {
			throttle.fail(address);
			return fail(401, { error: 'Wrong password.' });
		}
		throttle.succeed(address);

		// The cookie holds a random session token, not the password.
		cookies.set(ADMIN_COOKIE, await startAdminSession(await getDb()), adminCookieOptions());

		throw redirect(303, '/admin');
	}
};
