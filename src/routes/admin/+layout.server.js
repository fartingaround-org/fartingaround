import { redirect } from '@sveltejs/kit';

/**
 * NOT the admin check. hooks.server.js is (lib/admin-guard.js): form actions
 * run before this, and a data request can skip it. This stays only as a
 * second line for ordinary page views.
 */
/** @type {import('./$types').LayoutServerLoad} */
export const load = ({ locals, url }) => {
	if (!locals.isAdmin) {
		throw redirect(303, `/login?next=${encodeURIComponent(url.pathname)}`);
	}
	return {};
};
