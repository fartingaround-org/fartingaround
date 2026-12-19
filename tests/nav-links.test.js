import test from 'node:test';
import assert from 'node:assert/strict';
import { MAX_NAV_LINKS, parseNavLinks } from '../src/lib/nav-links.js';

test('nothing set means no extra links', () => {
	assert.deepEqual(parseNavLinks(''), []);
	assert.deepEqual(parseNavLinks(undefined), []);
});

test('name|address pairs, in the order given', () => {
	assert.deepEqual(parseNavLinks('Atlas|https://atlas.example.org; Notes | /stories?tag=notes'), [
		{ label: 'Atlas', href: 'https://atlas.example.org', external: true },
		{ label: 'Notes', href: '/stories?tag=notes', external: false }
	]);
});

test('only web addresses and paths on this site are kept', () => {
	const kept = parseNavLinks(
		'A|javascript:alert(1);B|//evil.example;C|data:text/html,x;D|ftp://x.example;E|atlas.example.org;F|https://;G|http://ok.example/a b;H|http://ok.example/a'
	);
	assert.deepEqual(kept.map((l) => l.label), ['H']);
});

test('a pair without a name or an address is skipped, the rest stand', () => {
	assert.deepEqual(parseNavLinks(';|https://a.example;Atlas|;junk;Map 2|/map;;').map((l) => l.label), ['Map 2']);
});

test('the same name twice keeps the first', () => {
	const links = parseNavLinks('Atlas|https://one.example;atlas|https://two.example');
	assert.equal(links.length, 1);
	assert.equal(links[0].href, 'https://one.example');
});

test('long names are cut and the list is capped', () => {
	assert.equal(parseNavLinks(`${'x'.repeat(80)}|/a`)[0].label.length, 30);
	const many = Array.from({ length: 30 }, (_, i) => `L${i}|/p${i}`).join(';');
	assert.equal(parseNavLinks(many).length, MAX_NAV_LINKS);
});
