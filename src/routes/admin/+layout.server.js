import { redirect } from '@sveltejs/kit';
import { newComments } from '#lib/server/comments.js';
import { getDb } from '#lib/server/db.js';

/**
 * NOT the admin check. hooks.server.js is (lib/admin-guard.js): form actions
 * run before this, and a data request can skip it. This stays only as a
 * second line for ordinary page views.
 */
/** @type {import('./$types').LayoutServerLoad} */
export const load = async ({ locals, url, depends }) => {
	if (!locals.isAdmin) {
		throw redirect(303, `/login?next=${encodeURIComponent(url.pathname)}`);
	}
	// The comments page asks for this again once it has been looked at.
	depends('admin:comments');
	return { newComments: await newComments(await getDb()) };
};
