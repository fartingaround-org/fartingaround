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
 * A browser that has signed in before carries a signed device cookie
 * (lib/server/login-device.js). Its attempts count against that device alone,
 * not against its address or the overall ceiling, so a guesser who fills the
 * overall ceiling (or shares the owner's address, as visitors behind one proxy
 * do) cannot keep the owner from signing in on their own browser.
 *
 * Use attempt() for a sign-in: it checks, judges and records in one step with
 * nothing awaited in between, so attempts that arrive together are counted
 * one at a time. (Checking, then awaiting the request body, then recording
 * let a burst of requests all pass the check before any failure was counted.)
 *
 * Kept in memory: a restart forgets it, which is fine for a limit this short.
 * Pure (time is passed in): tested in tests/login-throttle.test.js.
 */

export const WINDOW_MS = 15 * 60 * 1000;
export const PER_ADDRESS = 5;
export const OVERALL = 50;
export const PER_DEVICE = 5;
/** Never remember more addresses (or devices) than this; the oldest are dropped. */
const MAX_ADDRESSES = 5000;

export function createLoginThrottle({ windowMs = WINDOW_MS, perAddress = PER_ADDRESS, overall = OVERALL, perDevice = PER_DEVICE } = {}) {
	/** @type {Map<string, number[]>} address → times of recent failures */
	const byAddress = new Map();
	/** @type {Map<string, number[]>} trusted device → times of recent failures */
	const byDevice = new Map();
	/** @type {number[]} */
	let all = [];

	/** @param {number[]} times @param {number} now */
	const recent = (times, now) => times.filter((t) => now - t < windowMs);

	/** @param {Map<string, number[]>} map @param {string} key @param {number} now */
	const remember = (map, key, now) => {
		const times = map.get(key) ?? [];
		times.push(now);
		map.delete(key); // re-insert, so the map stays ordered by last failure
		map.set(key, times);
		while (map.size > MAX_ADDRESSES) map.delete(/** @type {string} */ (map.keys().next().value));
	};

	/** @param {string} device @param {number} now @returns {number | null} when it may try again */
	const deviceFreeAt = (device, now) => {
		const mine = recent(byDevice.get(device) ?? [], now);
		if (mine.length) byDevice.set(device, mine);
		else byDevice.delete(device);
		return mine.length >= perDevice ? mine[mine.length - perDevice] + windowMs : null;
	};

	return {
		/**
		 * One sign-in attempt, start to finish: may it be tried, was it right,
		 * and record the answer. Synchronous on purpose (see above).
		 * `device` is a verified trusted-device id, or null.
		 * @param {{ address: string, device?: string | null, correct: boolean, now?: number }} a
		 * @returns {{ ok: true } | { ok: false, retryAfter: number } | { ok: false, wrong: true }}
		 */
		attempt({ address, device = null, correct, now = Date.now() }) {
			if (device) {
				const freeAt = deviceFreeAt(device, now);
				if (freeAt !== null) return { ok: false, retryAfter: Math.max(1, Math.ceil((freeAt - now) / 1000)) };
				if (correct) {
					byDevice.delete(device);
					return { ok: true };
				}
				remember(byDevice, device, now);
				return { ok: false, wrong: true };
			}
			const allowed = this.check(address, now);
			if (!allowed.ok) return allowed;
			if (correct) {
				this.succeed(address);
				return { ok: true };
			}
			this.fail(address, now);
			return { ok: false, wrong: true };
		},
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
			remember(byAddress, address, now);
		},
		/** @param {string} address */
		succeed(address) {
			byAddress.delete(address);
		}
	};
}
