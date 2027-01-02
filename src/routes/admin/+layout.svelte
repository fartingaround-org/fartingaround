<script>
	import { page } from '$app/state';
	import Icon from '#lib/components/desk/Icon.svelte';
	import Stamp from '#lib/components/desk/Stamp.svelte';
	import '#lib/components/desk/desk.css';
	import './admin.css';

	let { children, data } = $props();

	const sections = /** @type {const} */ ([
		{ href: '/admin', label: 'Desk', icon: 'desk' },
		{ href: '/admin/comments', label: 'Comments', icon: 'talk' },
		{ href: '/admin/readers', label: 'People', icon: 'people' },
		{ href: '/admin/settings', label: 'Your site', icon: 'site' }
	]);
	// Everything that is not one of the other sections (the old phone drafts) belongs to the desk.
	let current = $derived(
		sections.slice(1).find((s) => page.url.pathname === s.href || page.url.pathname.startsWith(s.href + '/'))?.href ?? '/admin'
	);
	// Writing takes the whole desk: that page has its own bar.
	let writing = $derived(page.route.id === '/admin/[slug]' && !page.error);
	const fresh = $derived(current === '/admin/comments' ? 0 : data.newComments);
</script>

{#snippet tabs(/** @type {boolean} */ foot)}
	<nav class="tabs" class:foot aria-label={foot ? 'Main, bottom' : 'Main'}>
		{#each sections as s}
			<a href={s.href} aria-current={current === s.href ? 'page' : undefined}>
				<Icon n={s.icon} />{s.label}
				{#if s.icon === 'talk' && fresh > 0}<span class="n" aria-label={`${fresh} new`}>{fresh > 99 ? '99+' : fresh}</span>{/if}
			</a>
		{/each}
	</nav>
{/snippet}

<div class="desk-shell" class:writing>
	{#if writing}
		{@render children?.()}
	{:else}
		<header class="head">
			<div class="wrap">
				<a class="brand" href="/admin"><Stamp kind="public" w={38} quiet /><span>{page.data.site.name}</span></a>
				{@render tabs(false)}
			</div>
		</header>
		<main class="wrap">{@render children?.()}</main>
		<footer class="wrap low">
			<a href="/">See your site</a>
			<form method="POST" action="/admin/logout"><button type="submit">Log out</button></form>
		</footer>
		{@render tabs(true)}
	{/if}
</div>

<style>
	.desk-shell { min-height: 100dvh; display: flex; flex-direction: column; }
	.wrap { width: 100%; max-width: 1160px; margin: 0 auto; padding: 0 18px; }
	main.wrap { flex: 1; }
	.head { color: var(--cream); }
	.head .wrap { display: flex; align-items: center; gap: 12px; min-height: 64px; }
	.brand {
		flex: 1; min-width: 0; display: flex; align-items: center; gap: 11px; min-height: 48px; color: inherit; text-decoration: none;
		font-family: var(--font-display); font-style: italic; font-weight: 500; font-size: 22px; letter-spacing: -0.01em;
	}
	.brand span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
	.tabs { display: flex; }
	.tabs a {
		position: relative; display: flex; align-items: center; justify-content: center; gap: 7px; min-height: 48px; padding: 0 13px;
		color: var(--cream-2); text-decoration: none; white-space: nowrap;
	}
	.tabs a:hover { color: var(--cream); }
	.tabs a[aria-current='page'] { color: var(--cream); font-weight: 600; }
	.tabs a[aria-current='page']::after { content: ''; position: absolute; left: 13px; right: 13px; bottom: 8px; height: 3px; background: #d9b96a; border-radius: 2px; }
	.tabs:not(.foot) a :global(svg) { display: none; }
	.n { min-width: 20px; padding: 0 5px; text-align: center; background: #d9b96a; color: #1b1a16; font: 600 13px/20px var(--font-mono); border-radius: 10px; }
	.tabs.foot { display: none; }
	.low { display: flex; flex-wrap: wrap; gap: 4px 24px; align-items: center; padding-block: 26px; color: var(--cream-2); font-size: 16px; }
	.low :is(a, button) { display: inline-flex; align-items: center; min-height: 44px; padding: 0; border: 0; background: none; color: inherit; cursor: pointer; text-decoration: underline; text-decoration-color: var(--desk-line); text-underline-offset: 4px; }
	.low :is(a, button):hover { color: var(--cream); text-decoration-color: #d9b96a; }

	@media (max-width: 699px) {
		.tabs:not(.foot) { display: none; }
		.tabs.foot {
			display: flex; position: sticky; bottom: 0; z-index: 10; padding: 0 6px env(safe-area-inset-bottom);
			background: var(--desk-2); border-top: 1px solid var(--desk-line);
		}
		.tabs.foot a { flex: 1; flex-direction: column; gap: 2px; min-height: 60px; padding: 0 2px; font-size: 14px; }
		.tabs.foot a[aria-current='page']::after { top: 0; bottom: auto; left: 26%; right: 26%; }
		.tabs.foot .n { position: absolute; top: 5px; left: calc(50% + 7px); }
	}
</style>
