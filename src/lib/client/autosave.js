/**
 * Saves a document by itself while it is being edited. Knows nothing about
 * stories or the page: it is handed a way to read the document and a way to
 * send it, and keeps these promises (tests/autosave.test.js):
 *
 *  - one save at a time, so an older version never lands after a newer one;
 *  - what counts as saved is what was sent, not what is on screen when the
 *    answer comes back, so words typed meanwhile are saved next;
 *  - someone who never stops typing is still saved every `maxWait`;
 *  - when a save may or may not have arrived, the same thing is sent again
 *    before anything newer, so a lost answer can't look like someone else's
 *    edit;
 *  - when the server refuses, it stops until it is told to go on.
 *
 * @typedef {'saved' | 'waiting' | 'saving' | 'retrying' | 'paused'} Phase
 * @typedef {{ ok: true } | { ok: false, retry: boolean }} SendResult
 *
 * @param {{
 *   read: () => string,
 *   send: (doc: string) => Promise<SendResult>,
 *   onPhase?: (phase: Phase) => void,
 *   paused?: boolean,
 *   wait?: number,
 *   maxWait?: number,
 *   retryMin?: number,
 *   retryMax?: number
 * }} options  times in milliseconds
 */
export function createAutosave({
	read,
	send,
	onPhase = () => {},
	paused = false,
	wait = 1200,
	maxWait = 8000,
	retryMin = 2000,
	retryMax = 30000
}) {
	let saved = read();
	/** Sent, but we never heard back. @type {string | null} */
	let inDoubt = null;
	/** @type {Promise<boolean> | null} */
	let inFlight = null;
	/** @type {ReturnType<typeof setTimeout> | undefined} */
	let timer;
	let waitingSince = 0;
	let failures = 0;

	const clean = () => inDoubt === null && read() === saved;

	/** @param {number} ms */
	function schedule(ms) {
		clearTimeout(timer);
		timer = setTimeout(run, ms);
	}

	/** Something may have changed. Call it as often as you like. */
	function touch() {
		if (paused || inFlight || failures) return; // looked at again when that ends
		if (clean()) {
			clearTimeout(timer);
			waitingSince = 0;
			onPhase('saved');
			return;
		}
		const now = Date.now();
		waitingSince ||= now;
		schedule(Math.max(0, Math.min(wait, waitingSince + maxWait - now)));
		onPhase('waiting');
	}

	/** One attempt. Resolves to whether it was saved. */
	function run() {
		clearTimeout(timer);
		waitingSince = 0;
		const doc = inDoubt ?? read();
		onPhase('saving');
		inFlight = attempt(doc).then((result) => {
			inFlight = null;
			if (result.ok) {
				saved = doc;
				inDoubt = null;
				failures = 0;
				if (paused) onPhase('paused');
				else touch();
				return true;
			}
			if (result.retry) {
				inDoubt = doc;
				failures++;
				if (!paused) {
					schedule(Math.min(retryMax, retryMin * 2 ** (failures - 1)));
					onPhase('retrying');
				}
			} else {
				inDoubt = null;
				failures = 0;
				paused = true;
			}
			if (paused) onPhase('paused');
			return false;
		});
		return inFlight;
	}

	/** @param {string} doc @returns {Promise<SendResult>} */
	async function attempt(doc) {
		try {
			return await send(doc);
		} catch {
			return { ok: false, retry: true };
		}
	}

	return {
		touch,

		/**
		 * Save now rather than in a moment. Resolves to true once everything is
		 * saved, or to false at the first failure (retries go on by themselves).
		 */
		async flush() {
			for (;;) {
				if (inFlight) {
					if (!(await inFlight)) return false;
					continue;
				}
				if (clean()) return true;
				if (paused) return false;
				if (!(await run())) return false;
			}
		},

		/** Stop saving, and wait for a save that is already on its way. */
		async pause() {
			paused = true;
			clearTimeout(timer);
			waitingSince = 0;
			await inFlight;
			onPhase('paused');
		},

		/**
		 * Go on after a pause or a refusal.
		 * @param {string} [nowSaved]  what the server has, if that changed meanwhile
		 */
		resume(nowSaved) {
			paused = false;
			failures = 0;
			if (nowSaved !== undefined) {
				saved = nowSaved;
				inDoubt = null;
			}
			touch();
		},

		/** Don't sit out the wait before the next retry: the connection is back. */
		retryNow() {
			if (failures && !paused && !inFlight) run();
		},

		/** The page is going away. */
		stop() {
			paused = true;
			clearTimeout(timer);
		}
	};
}
