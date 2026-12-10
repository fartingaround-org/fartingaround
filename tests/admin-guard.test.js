import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';
import { adminGate, isAdminArea } from '../src/lib/admin-guard.js';

const anon = (/** @type {Partial<Parameters<typeof adminGate>[0]>} */ r) =>
	adminGate({ routeId: null, pathname: '/', method: 'GET', isAdmin: false, ...r });

test('everything under /admin is the admin area', () => {
	assert.equal(isAdminArea('/admin', '/admin'), true);
	assert.equal(isAdminArea('/admin/[slug]', '/admin/a-story'), true);
	assert.equal(isAdminArea('/admin/api/upload', '/admin/api/upload'), true);
	// matched by route even when the address is written another way
	assert.equal(isAdminArea('/admin/readers', '/%61dmin/readers'), true);
	// no route matched: still judged by the address
	assert.equal(isAdminArea(null, '/admin/nope/deeper'), true);
	assert.equal(isAdminArea(null, '/%61dmin/nope'), true);
});

test('the rest of the site is not', () => {
	for (const p of ['/', '/login', '/stories/x', '/administer', '/api/v1/stories', '/account']) {
		assert.equal(isAdminArea(p, p), false, p);
	}
});

test('a signed-in owner is let through', () => {
	assert.equal(adminGate({ routeId: '/admin/readers', pathname: '/admin/readers', method: 'POST', isAdmin: true }), 'allow');
});

test('a stranger viewing an admin page is sent to sign in', () => {
	assert.equal(anon({ routeId: '/admin', pathname: '/admin' }), 'login');
	assert.equal(anon({ routeId: '/admin/[slug]', pathname: '/admin/x', method: 'HEAD' }), 'login');
});

test("a stranger's form action is refused, whatever the page", () => {
	for (const id of ['/admin', '/admin/[slug]', '/admin/readers', '/admin/settings', '/admin/comments', '/admin/drafts/[id]', '/admin/logout']) {
		assert.equal(anon({ routeId: id, pathname: id, method: 'POST' }), 'deny', id);
	}
});

test("a stranger's call to an admin endpoint is refused, reads included", () => {
	assert.equal(anon({ routeId: '/admin/api/diag', pathname: '/admin/api/diag' }), 'deny');
	assert.equal(anon({ routeId: '/admin/api/upload', pathname: '/admin/api/upload', method: 'POST' }), 'deny');
	assert.equal(anon({ routeId: '/admin/[slug]/save', pathname: '/admin/x/save', method: 'POST' }), 'deny');
	for (const method of ['PUT', 'PATCH', 'DELETE']) assert.equal(anon({ routeId: '/admin/[slug]', pathname: '/admin/x', method }), 'deny', method);
});

test('strangers are not gated anywhere else', () => {
	assert.equal(anon({ routeId: '/login', pathname: '/login', method: 'POST' }), 'allow');
	assert.equal(anon({ routeId: '/stories/[slug]', pathname: '/stories/x', method: 'POST' }), 'allow');
});

// The gate is by address, so every route that is the owner's must sit under
// /admin (or check for itself, as /api/v1 does). This walks the routes and
// fails if the admin area is ever reachable from a route file outside it.
test('every admin route file is under src/routes/admin and the hook calls the gate', () => {
	const hook = readFileSync(new URL('../src/hooks.server.js', import.meta.url), 'utf8');
	assert.match(hook, /adminGate\(/, 'hooks.server.js must call adminGate');
	const root = new URL('../src/routes/admin', import.meta.url).pathname;
	/** @type {string[]} */
	const files = [];
	const walk = (/** @type {string} */ dir) => {
		for (const name of readdirSync(dir)) {
			const f = path.join(dir, name);
			if (statSync(f).isDirectory()) walk(f);
			else if (/^\+(page\.server|server)\.js$/.test(name)) files.push(f);
		}
	};
	walk(root);
	assert.ok(files.length > 10, 'expected the admin routes to be found');
	for (const f of files) {
		const id = '/admin' + f.slice(root.length).replace(/\/\+[^/]+$/, '');
		assert.equal(anon({ routeId: id, pathname: id, method: 'POST' }), 'deny', id);
	}
});
