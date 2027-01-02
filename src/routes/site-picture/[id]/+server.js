/**
 * The site's own picture: the one the owner chose in "Your site", and no
 * other image, whatever id is asked for. Public, like the pages it is on. A
 * new picture has a new id, so this address never changes what it shows.
 */
import { serveImage } from '#lib/server/image-serve.js';
import { sitePicture } from '#lib/server/settings.js';

/** @type {import('./$types').RequestHandler} */
export async function GET({ params, request }) {
	const id = await sitePicture();
	if (!id || params.id !== id) return new Response('not found', { status: 404 });
	return serveImage(request, id, 'w=800,q=90,fit=scale-down,format=auto');
}

export const HEAD = GET;
