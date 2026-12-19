import {
	ADMIN_PASSWORD,
	CAPTURE_API_TOKEN,
	DATABASE_URL,
	DATA_DIR,
	ELEVENLABS_API_KEY,
	ELEVENLABS_MODEL,
	NAV_LINKS,
	UPLOAD_ORIGIN,
	UPLOAD_SECRET
} from '$app/env/private';
import { randomBytes } from 'node:crypto';
import { chmodSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { parseNavLinks } from '../nav-links.js';

/**
 * The key signed upload URLs are made with, when UPLOAD_SECRET is not set:
 * random, made once and kept in DATA_DIR/upload-secret. (It used to be a hash
 * of ADMIN_PASSWORD, which let anyone who saw one signed URL test password
 * guesses against it offline.) If the folder cannot be written, a key that
 * lasts until the next restart is used: uploads still work, and a URL signed
 * before a restart simply has to be asked for again.
 * @param {string} dataDir
 */
function storedUploadSecret(dataDir) {
	const file = path.join(dataDir, 'upload-secret');
	try {
		const saved = readFileSync(file, 'utf8').trim();
		if (saved.length >= 32) return saved;
	} catch {
		/* not made yet */
	}
	const secret = randomBytes(32).toString('hex');
	try {
		mkdirSync(dataDir, { recursive: true });
		// `wx`: if another process got there first, use what it wrote.
		writeFileSync(file, secret + '\n', { mode: 0o600, flag: 'wx' });
		chmodSync(file, 0o600);
	} catch {
		try {
			const saved = readFileSync(file, 'utf8').trim();
			if (saved.length >= 32) return saved;
		} catch {
			/* fall through to the in-memory key */
		}
	}
	return secret;
}

/**
 * Runtime configuration, resolved once. Paths are absolute so the rest of the
 * server never has to think about the working directory.
 */
export const config = Object.freeze({
	dataDir: path.resolve(DATA_DIR || './data'),
	/** DATA_DIR/objects — every stored file (originals, derivatives, audio, video). */
	objectsDir: path.resolve(DATA_DIR || './data', 'objects'),
	/** DATA_DIR/site.db — only used when DATABASE_URL is unset. */
	sqlitePath: path.resolve(DATA_DIR || './data', 'site.db'),
	databaseUrl: DATABASE_URL || '',
	adminPassword: ADMIN_PASSWORD || '',
	captureApiToken: CAPTURE_API_TOKEN || '',
	uploadSecret: UPLOAD_SECRET || storedUploadSecret(path.resolve(DATA_DIR || './data')),
	/** Origin for signed upload URLs; empty means "same as the request". */
	uploadOrigin: (UPLOAD_ORIGIN || '').replace(/\/+$/, ''),
	/** Empty → transcription is disabled in the admin. */
	elevenLabsApiKey: ELEVENLABS_API_KEY || '',
	elevenLabsModel: ELEVENLABS_MODEL || 'scribe_v1',
	/** Extra header links the operator set with `fa links`. */
	navLinks: Object.freeze(parseNavLinks(NAV_LINKS))
});
