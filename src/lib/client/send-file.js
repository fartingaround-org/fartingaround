/**
 * Send a file and watch it go. `fetch` can't say how far an upload has got,
 * so this uses the older XMLHttpRequest, which can.
 */

/** The server was not reached, or stopped answering: worth trying again by itself. */
export class Unreachable extends Error {}

/**
 * @param {string} url
 * @param {FormData | Blob} body
 * @param {{ method?: string, type?: string, onProgress?: (part: number) => void, signal?: AbortSignal }} [opts]
 *   type: the content type of a Blob. onProgress: 0 to 1.
 * @returns {Promise<any>} the server's answer
 */
export function sendFile(url, body, { method = 'POST', type, onProgress, signal } = {}) {
	return new Promise((resolve, reject) => {
		const xhr = new XMLHttpRequest();
		xhr.open(method, url);
		if (type) xhr.setRequestHeader('content-type', type);
		xhr.setRequestHeader('accept', 'application/json');
		xhr.upload.onprogress = (e) => {
			if (e.lengthComputable && e.total) onProgress?.(e.loaded / e.total);
		};
		xhr.onload = () => {
			let answer = null;
			try { answer = JSON.parse(xhr.responseText); } catch { /* not ours: a proxy's page */ }
			if (xhr.status >= 200 && xhr.status < 300) return resolve(answer);
			if (xhr.status === 401) return reject(new Error("You've been signed out. Sign in again in another tab, then try again."));
			if (xhr.status === 413) return reject(new Error('The server says this file is too big.'));
			const why = answer?.message || `The server refused it (${xhr.status}).`;
			reject(xhr.status >= 500 || xhr.status === 408 || xhr.status === 429 ? new Unreachable(why) : new Error(why));
		};
		xhr.onerror = () => reject(new Unreachable("The server can't be reached."));
		xhr.onabort = () => reject(new DOMException('Stopped', 'AbortError'));
		signal?.addEventListener('abort', () => xhr.abort(), { once: true });
		xhr.send(body);
	});
}
