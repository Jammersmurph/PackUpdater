import {readFileSync as read, writeFileSync, mkdirSync, cpSync, rmSync} from 'node:fs';
import {marked} from 'marked';
import sanitize from 'sanitize-html';

const repo = 'https://github.com/Jammersmurph/PackUpdater';
const version = process.env.RELEASE_TAG || 'v' + read('../gradle.properties', 'utf8').match(/^mod_version=(.+)$/m)[1].trim();
if (!/^v\d+\.\d+\.\d+$/.test(version)) throw Error('Invalid release tag');
const files = `${repo}/releases/latest/download`;
const pages = [
  ['Getting-started', 'Getting started', 'rocket', 'Essentials', 'start.md'],
  ['Compatibility', 'Compatibility', 'blocks'],
  ['Configuration', 'Configuration', 'settings-2'],
  ['Troubleshooting-and-recovery', 'Troubleshooting', 'life-buoy'],
  ['Optional-mod-groups', 'Optional mods', 'list-checks', 'Pack authors'],
  ['Installer-and-branding', 'Installer & branding', 'palette'],
  ['Restricted-platforms', 'Restricted platforms', 'smartphone'],
  ['How-it-works', 'How it works', 'workflow', 'Development'],
  ['Building', 'Building', 'hammer'],
  ['Changelog', 'Changelog', 'history', null, '../CHANGELOG.md']
].map(([id, name, icon, group, file]) => ({
  id, name, icon, group, file: file || `wiki/${id}.md`,
  path: id === 'Getting-started' ? 'docs/' : id === 'Changelog' ? 'changelog/' : `docs/${id.toLowerCase()}/`
}));
const docs = pages[0].path;
const changelog = pages.at(-1).path;
const searchIndex = [];
const out = (name, content) => writeFileSync(`dist/${name}`, content);
rmSync('dist', {recursive:true, force:true});
cpSync('assets', 'dist/assets', {recursive:true});
for (const font of ['space-grotesk', 'inter']) {
  const folder = `node_modules/@fontsource-variable/${font}`;
  cpSync(`${folder}/files/${font}-latin-wght-normal.woff2`, `dist/assets/${font}.woff2`);
  cpSync(`${folder}/LICENSE`, `dist/assets/${font}-license.txt`);
}
cpSync('node_modules/lucide-static/LICENSE','dist/assets/lucide-license.txt');
const icon = name => read(`node_modules/lucide-static/icons/${name}.svg`, 'utf8')
  .replace('<svg','<svg aria-hidden="true"');
const github = `<svg aria-hidden="true" viewBox="0 0 16 16" fill="currentColor"><path d="M8 0a8 8 0 0 0-2.53 15.59c.4.07.55-.17.55-.38v-1.49c-2.23.49-2.7-.94-2.7-.94-.36-.92-.89-1.17-.89-1.17-.73-.5.06-.49.06-.49.8.06 1.22.83 1.22.83.72 1.22 1.87.87 2.33.67.07-.52.28-.87.51-1.07-1.78-.2-3.64-.89-3.64-3.96 0-.87.31-1.59.82-2.15-.08-.2-.36-1.02.08-2.12 0 0 .67-.22 2.2.82a7.66 7.66 0 0 1 4 0c1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82 1.28.82 2.15 0 3.08-1.87 3.76-3.65 3.96.29.25.54.74.54 1.49v2.17c0 .21.14.46.55.38A8 8 0 0 0 8 0Z"/></svg>`;
function render(path, title, content, description) {
  const root = '../'.repeat(path.split('/').length - 1) || './';
  const logo = `${root}assets/packupdater.png`;
  const brand = `<a class="brand" href="${root}"><img src="${logo}" width="42" height="42" alt="">PackUpdater</a>`;
  const nav = [['','Home'],[docs,'Documentation'],[changelog,'Changelog']].map(([url,text]) =>
    `<a href="${root}${url}" ${url === path || (url === docs && path.startsWith(docs)) ? 'aria-current="page"' : ''}>${text}</a>`).join('');
  mkdirSync(`dist/${path}`, {recursive:true});
  out(`${path}index.html`,`<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>${title} · PackUpdater</title>
<meta name="description" content="${description}">
<meta name="theme-color" content="#0c0b16">
<link rel="icon" type="image/png" href="${logo}">
<link rel="stylesheet" href="${root}assets/style.css">
<script src="${root}assets/site.js" defer></script>
</head><body data-root="${root}">
<a href="#main" class="skip">Skip to content</a>
<header><div class="wrap bar">${brand}<nav id="main-nav">${nav}</nav>
<button class="search" aria-label="Search documentation">${icon('search')}<span>Search docs</span><kbd>/</kbd></button>
<a class="github" href="${repo}" aria-label="PackUpdater on GitHub">${github}<span>GitHub</span>${icon('arrow-up-right')}</a>
<button class="menu" aria-label="Menu" aria-controls="main-nav" aria-expanded="false">${icon('menu')}</button>
</div></header>
<main id="main">${content}</main>
<footer><div class="wrap">${brand}<span>Open source · MIT license</span>
<a href="${root}docs/troubleshooting-and-recovery/">Get help</a><a href="${repo}/issues">Report an issue</a><a href="${repo}">GitHub ${icon('arrow-up-right')}</a></div></footer>
<dialog aria-label="Search documentation"><form method="dialog">${icon('search')}<input type="search" aria-label="Search docs" placeholder="Search the documentation…" autocomplete="off"><button aria-label="Close search">${icon('x')}</button></form><div id="results" aria-live="polite"></div></dialog>
<template id="copy">${icon('copy')}</template>
</body></html>`);
}

const features = [
  ['bolt','Updates on launch','New mods, fixes, and config changes arrive before Minecraft loads.'],
  ['sliders','Optional mods','Pick individual mods or entire groups. Your choices carry over to the next launch.'],
  ['shield','Safe installs','Files are verified before installation. Interrupted updates can roll back on the next launch.']
];
render('', 'Automatic NeoForge modpack updates', `
<section class="hero">
  <div class="landscape"></div>
  <div class="wrap hero-inner">
    <div class="intro">
      <a class="release" href="${changelog}"><i></i>${version} released ${icon('arrow-right')}</a>
      <h1>Pack<span>Updater</span></h1>
      <p>Keep your Minecraft modpack in sync. Automatic Packwiz updates for NeoForge, right at launch.</p>
      <div class="actions"><a class="btn primary" href="${files}/packupdater.jar">${icon('download')}Download JAR</a>
      <a class="btn" href="${docs}">${icon('book-open')}Documentation</a></div>
      <a class="compat" href="docs/compatibility/">${icon('box')} Minecraft 1.20.1 – 26.3 <b>·</b> NeoForge</a>
    </div>
    <div class="art"><img src="assets/packupdater.png" alt="" width="210" height="210"></div>
  </div>
</section>
<section class="wrap features" aria-label="Features">
${features.map(([img,name,text])=>`<div><img src="assets/${img}.svg" alt="" width="40" height="40"><h2>${name}</h2><p>${text}</p></div>`).join('')}
</section>
<section class="wrap setup">
  <div><div class="eyebrow">Quick start</div><h2>Set up your pack</h2>
  <p>Already playing a pack that includes PackUpdater? Just launch Minecraft.</p>
  <a class="text-link" href="${docs}">Read the setup guide ${icon('arrow-right')}</a></div>
  <ol><li>Drop <a href="${files}/packupdater.jar">packupdater.jar</a> into <code>mods/</code>.</li>
  <li>Save <a href="${files}/packupdater.properties">packupdater.properties</a> in <code>config/</code>.</li>
  <li>Set <code>packupdater.url</code> to your trusted pack’s direct <code>pack.toml</code> URL, then launch.</li></ol>
</section>
<section class="wrap guides"><h2>Explore the docs</h2><div>
${[2,4,3].map(i=>`<a href="${pages[i].path}">${icon(pages[i].icon)}${pages[i].name}${icon('arrow-up-right')}</a>`).join('')}
</div></section>`, 'Keep your Minecraft modpack in sync with automatic Packwiz updates for NeoForge. Download PackUpdater and browse the setup and recovery guides.');

const plain = html => sanitize(html,{allowedTags:[],allowedAttributes:{}}).replaceAll('&amp;','&').replaceAll('&#39;',"'");
for (const [idx,page] of pages.entries()) {
  const root = '../'.repeat(page.path.split('/').length-1);
  const headings = [];
  const md = read(page.file,'utf8')
    .replaceAll('](docs/Compatibility.md)', '](Compatibility)')
    .replaceAll(`](${repo}/wiki/`, '](')
    .replace(/\]\(([\w-]+)(#[^)]*)?\)/g,(_,id,hash='')=>{
    const target = pages.find(p=>p.id === id);
    if (!target && id !== 'Home') throw Error(`Unknown wiki link ${id}`);
    return `](${root}${target?.path || ''}${hash})`;
  });
  const article = sanitize(marked.parse(md),{
    allowedTags: [...sanitize.defaults.allowedTags, 'h1','h2'],
    allowedSchemes:['https','http'],allowProtocolRelative:false,
    allowedAttributes:{a:['href'],code:['class']}
  }).replace(/<h([23])>(.*?)<\/h\1>/g,(_,level,text)=>{
    const id = plain(text).toLowerCase().replace(/[^\w -]/g,'').replace(/\s+/g,'-');
    if(level==='2') headings.push(`<a href="#${id}">${text}</a>`);
    return `<h${level} id="${id}">${text}</h${level}>`;
  });
  for(const part of article.split(/(?=<h[123][ >])/)) {
    const heading = part.match(/^<h[123](?: id="([^"]*)")?>(.*?)<\/h[123]>/);
    if (!heading) continue;
    searchIndex.push({page:page.name,title:plain(heading[2]),url:page.path+(heading[1]?'#'+heading[1]:''),
      body:plain(part.slice(heading[0].length)).replace(/\s+/g,' ').trim()});
  }
  const sidebar = pages.map(p=>`${p.group?`<div class="group">${p.group}</div>`:''}
    <a href="${root}${p.path}" ${p===page?'aria-current="page"':''}>${icon(p.icon)}${p.name}</a>`).join('');
  const source = page.file.startsWith('wiki/') ? `${repo}/wiki/${page.id}` : `${repo}/blob/main/${page.file === 'start.md'?'website/start.md':'CHANGELOG.md'}`;
  render(page.path,page.name,`<div class="wrap layout">
    <aside class="sidebar"><button aria-expanded="false" aria-controls="pages">${icon('book-open')} Browse guides ${icon('chevron-down')}</button><nav id="pages" aria-label="Documentation">${sidebar}</nav></aside>
    <article><div class="eyebrow">${page.path === changelog ? 'Releases' : 'Documentation'}</div>${article.replaceAll('<table>','<div class="table"><table>').replaceAll('</table>','</table></div>')}
    <div class="after"><a href="${source}">View source ${icon('arrow-up-right')}</a>${pages[idx+1]?`<a href="${root}${pages[idx+1].path}">${pages[idx+1].name} ${icon('arrow-right')}</a>`:''}</div></article>
    <aside class="toc"><div class="group">On this page</div>${headings.join('')}</aside>
  </div>`,`${page.name} — PackUpdater guides for Minecraft players and NeoForge pack authors.`);
}
out('assets/search.json',JSON.stringify(searchIndex));

// Check relative links under a project subpath, including in-page wiki references.
const base = 'https://example.org/PackUpdater/';
const built = new Map(['', ...pages.map(p => p.path)].map(path =>
  [base + path, read(`dist/${path}index.html`, 'utf8')]));
for (const [url, html] of built) {
  for (const [,link] of html.matchAll(/<a [^>]*href="([^"]+)"/g)) {
    const target = new URL(link, url);
    if (target.origin !== new URL(base).origin) continue;
    const [path, anchor] = target.href.split('#');
    if (!built.has(path) || (anchor && !built.get(path).includes(`id="${anchor}"`))) {
      throw Error(`Broken link on ${url}: ${link}`);
    }
  }
}
console.log(`Built and checked ${built.size} pages for ${version}.`);
