/**
 * Who may reach /admin. This is the ONE gate for the whole admin area: every
 * page, every form action and every endpoint under it. hooks.server.js calls
 * it before anything in the route runs.
 *
 * It has to live in the hook. A check in a layout's `load` protects nothing
 * but an ordinary page view: SvelteKit runs a form action before any `load`,
 * and a data request can ask for a page's own `load` without its layout's.
 *
 * Pure function, no imports: tested in tests/admin-guard.test.js.
 */

/** @param {string | null | undefined} s */
const underAdmin = (s) => typeof s === 'string' && (s === '/admin' || s.startsWith('/admin/'));

/**
 * True when a request is for the admin area. The route id is what SvelteKit
 * actually matched (after decoding the path), so `/%61dmin` is caught too;
 * the path is checked as well so an address that matches no route is still
 * refused rather than described.
 * @param {string | null | undefined} routeId  event.route.id
 * @param {string} pathname                    event.url.pathname
 */
export function isAdminArea(routeId, pathname) {
	if (underAdmin(routeId)) return true;
	let decoded = pathname;
	try {
		decoded = decodeURIComponent(pathname);
	} catch {
		/* not valid encoding: judge it as written */
	}
	return underAdmin(pathname) || underAdmin(decoded);
}

/**
 * What to do with a request.
 *  - 'allow': not the admin area, or the owner is signed in.
 *  - 'login': a page view by someone who is not signed in; send them to /login.
 *  - 'deny': anything else (a form action, an endpoint, an upload); answer 401.
 *
 * @param {{ routeId?: string | null, pathname: string, method: string, isAdmin: boolean }} req
 * @returns {'allow' | 'login' | 'deny'}
 */
export function adminGate({ routeId, pathname, method, isAdmin }) {
	if (!isAdminArea(routeId, pathname)) return 'allow';
	if (isAdmin) return 'allow';
	const reading = method === 'GET' || method === 'HEAD';
	const endpoint = underAdmin(routeId) ? /^\/admin\/api(\/|$)/.test(String(routeId)) : /^\/admin\/api(\/|$)/.test(pathname);
	return reading && !endpoint ? 'login' : 'deny';
}
