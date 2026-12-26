const $ = selector => document.querySelector(selector);
for (const button of document.querySelectorAll('[aria-controls]')) {
  button.onclick = () => {
    const expanded = button.getAttribute('aria-expanded') === 'true';
    button.setAttribute('aria-expanded', String(!expanded));
    document.getElementById(button.getAttribute('aria-controls')).classList.toggle('open', !expanded);
  };
}
for (const pre of document.querySelectorAll('pre')) {
  const container = document.createElement('div');
  container.className = 'snippet';
  pre.replaceWith(container);
  const copy = document.createElement('button');
  copy.innerHTML = $('#copy').innerHTML;
  copy.title = 'Copy code';
  copy.setAttribute('aria-label', 'Copy code');
  copy.onclick = async () => {
    try {
      await navigator.clipboard.writeText(pre.textContent.trimEnd());
      copy.textContent = 'Copied';
    } catch {
      getSelection().selectAllChildren(pre);
      copy.textContent = 'Select & copy';
    }
    setTimeout(()=>{ copy.innerHTML = $('#copy').innerHTML; },1800);
  };
  container.append(pre, copy);
}
const modal = $('dialog');
const input = $('dialog input');
const results = $('#results');
const root = document.body.dataset.root;
let index;
function updateSearch() {
  if (!index) return;
  const words = input.value.toLowerCase().trim().split(/\s+/).filter(Boolean);
  results.replaceChildren();
  const scored = index.map(item => {
    const title = item.title.toLowerCase();
    const body = item.body.toLowerCase();
    const score = words.map(w=>title.includes(w)?6:item.page.toLowerCase().includes(w)?3:body.includes(w)?1:0);
    return {item, rank:score.includes(0)?0:score.reduce((a,b)=>a+b,1)};
  }).filter(({rank,item})=>rank && (words.length || !item.url.includes('#')));
  for(const {item} of scored.sort((a,b)=>b.rank-a.rank).slice(0,12)) {
    const link = document.createElement('a');
    link.href = root + item.url;
    const heading = document.createElement('strong');
    heading.textContent = item.title;
    const label = document.createElement('small');
    label.textContent = item.url.includes('#') ? item.page : 'Guide';
    link.append(label,heading);
    link.onclick = () => modal.close();
    results.append(link);
  }
  if (!scored.length) results.textContent = 'No results. Try “install”, “optional mods” or “repair”.';
  results.scrollTop = 0;
}
async function search() {
  modal.showModal();
  input.value = '';
  input.focus();
  if (!index) {
    results.textContent = 'Loading guides…';
    try {
      index = await (await fetch(root+'assets/search.json')).json();
    } catch {
      results.textContent = 'Search is unavailable. Open Documentation to browse the guides.';
      return;
    }
  }
  updateSearch();
}
$('.search').onclick = search;
input.oninput = updateSearch;
input.onkeydown = event => {
  if (event.key === 'Enter' || event.key === 'ArrowDown') {
    event.preventDefault();
    if (event.key === 'Enter') results.firstElementChild?.click();
    else results.firstElementChild?.focus();
  }
};
results.onkeydown = event => {
  if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    event.preventDefault();
    (event.key === 'ArrowDown' ? event.target.nextElementSibling : event.target.previousElementSibling || input)?.focus();
  }
};
modal.onclick = event => { if (event.target === modal) modal.close(); };
document.addEventListener('keydown', event => {
  if (!modal.open && (event.key === '/' || ((event.ctrlKey || event.metaKey) && event.key === 'k'))) {
    event.preventDefault();
    search();
  }
});
