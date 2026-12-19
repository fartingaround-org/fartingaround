/**
 * Extra links for the top of the site, beside Stories, Map and Following: a
 * sister site, an Atlas on a subdomain, a page of the owner's.
 *
 * They are the server operator's to set (`fa links`, or Settings in `fa ui`),
 * kept as NAV_LINKS in .env: `Name|address` pairs with `;` between them, e.g.
 *
 *   NAV_LINKS="Atlas|https://atlas.example.org;Notes|/stories?tag=notes"
 *
 * An address is a web address (http or https) or a path on this site. Anything
 * else is dropped here, so a bad line in .env costs a link, never the header.
 * tools/fa/internal/cmd/links.go writes this format; keep the two in step.
 */

/** More than this and the header is a sitemap; the rest are ignored. */
export const MAX_NAV_LINKS = 12;
/** Longest name shown. */
export const MAX_NAV_LABEL = 30;

/** @typedef {{ label: string, href: string, external: boolean }} NavLink */

/** @param {string} href */
function hrefOf(href) {
	if (/^https?:\/\/[^\s/]+\S*$/i.test(href)) return href;
	// A path on this site. `//host` would leave it, so that is not a path.
	if (/^\/(?!\/)\S*$/.test(href)) return href;
	return '';
}

/**
 * @param {string | null | undefined} raw  NAV_LINKS as it stands in .env
 * @returns {NavLink[]}
 */
export function parseNavLinks(raw) {
	/** @type {NavLink[]} */
	const links = [];
	const seen = new Set();
	for (const part of String(raw ?? '').split(';')) {
		const bar = part.indexOf('|');
		if (bar < 1) continue;
		const label = part.slice(0, bar).trim().replace(/\s+/g, ' ').slice(0, MAX_NAV_LABEL).trim();
		const href = hrefOf(part.slice(bar + 1).trim());
		const key = label.toLowerCase();
		if (!label || !href || seen.has(key)) continue;
		seen.add(key);
		links.push({ label, href, external: !href.startsWith('/') });
		if (links.length === MAX_NAV_LINKS) break;
	}
	return links;
}
