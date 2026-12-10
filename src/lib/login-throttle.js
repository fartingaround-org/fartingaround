/**
 * Slows down guessing at the owner's password. /login has one password and
 * no username, so without this anyone could try as fast as the server answers.
 *
 * Two limits over a sliding window, both counting FAILED attempts only:
 *  - per address: a handful, so one guesser is stopped early;
 *  - overall: a larger ceiling, for a guesser who comes from many addresses
 *    (or when the server cannot tell addresses apart behind its proxy).
 * A correct password clears that address's count. Sessions already signed in
 * are not affected, so the owner is never thrown out, only made to wait.
 *
 * Kept in memory: a restart forgets it, which is fine for a limit this short.
 * Pure (time is passed in): tested in tests/login-throttle.test.js.
 */

export const WINDOW_MS = 15 * 60 * 1000;
export const PER_ADDRESS = 5;
export const OVERALL = 50;
/** Never remember more addresses than this; the oldest are dropped. */
const MAX_ADDRESSES = 5000;

export function createLoginThrottle({ windowMs = WINDOW_MS, perAddress = PER_ADDRESS, overall = OVERALL } = {}) {
	/** @type {Map<string, number[]>} address → times of recent failures */
	const byAddress = new Map();
	/** @type {number[]} */
	let all = [];

	/** @param {number[]} times @param {number} now */
	const recent = (times, now) => times.filter((t) => now - t < windowMs);

	return {
		/**
		 * May this address try now? `retryAfter` is in seconds when it may not.
		 * @param {string} address @param {number} [now]
		 * @returns {{ ok: true } | { ok: false, retryAfter: number }}
		 */
		check(address, now = Date.now()) {
			all = recent(all, now);
			const mine = recent(byAddress.get(address) ?? [], now);
			if (mine.length) byAddress.set(address, mine);
			else byAddress.delete(address);
			/** @type {number | null} */
			let freeAt = null;
			if (mine.length >= perAddress) freeAt = mine[mine.length - perAddress] + windowMs;
			if (all.length >= overall) freeAt = Math.max(freeAt ?? 0, all[all.length - overall] + windowMs);
			return freeAt === null ? { ok: true } : { ok: false, retryAfter: Math.max(1, Math.ceil((freeAt - now) / 1000)) };
		},
		/** @param {string} address @param {number} [now] */
		fail(address, now = Date.now()) {
			all.push(now);
			const mine = byAddress.get(address) ?? [];
			mine.push(now);
			byAddress.delete(address); // re-insert, so the map stays ordered by last failure
			byAddress.set(address, mine);
			while (byAddress.size > MAX_ADDRESSES) byAddress.delete(/** @type {string} */ (byAddress.keys().next().value));
		},
		/** @param {string} address */
		succeed(address) {
			byAddress.delete(address);
		}
	};
}
