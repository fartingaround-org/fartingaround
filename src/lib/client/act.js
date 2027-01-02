/** Press a form action's button from a script, for pages where there is no form to submit. */
import { deserialize } from '$app/forms';

/**
 * @param {string} action  e.g. '/admin/readers?/role'
 * @param {Record<string, string | Blob>} fields
 * @returns {Promise<{ ok: true, data: any } | { ok: false, error: string }>}
 */
export async function act(action, fields) {
	const body = new FormData();
	for (const [k, v] of Object.entries(fields)) body.set(k, v);
	try {
		const res = await fetch(action, { method: 'POST', body, headers: { accept: 'application/json', 'x-sveltekit-action': 'true' } });
		const result = deserialize(await res.text());
		if (result.type === 'success') return { ok: true, data: result.data };
		return { ok: false, error: String((result.type === 'failure' && result.data?.error) || 'That didn’t work. Try again in a moment.') };
	} catch {
		return { ok: false, error: 'The server can’t be reached. Try again in a moment.' };
	}
}
