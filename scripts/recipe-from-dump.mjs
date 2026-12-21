#!/usr/bin/env node
// Draft a calm-ports recipe from inspector dumps. Usage: node scripts/recipe-from-dump.mjs [--json] <dump.json> [more...]
// Prints an outline (stderr-free, stdout) then a DRAFT recipe array. --json prints only the recipe array.
import { readFileSync } from 'node:fs';

const args = process.argv.slice(2), jsonOnly = args.includes('--json');
const files = args.filter(a => !a.startsWith('--'));
if (!files.length) { console.error('usage: node scripts/recipe-from-dump.mjs [--json] <dump.json> [more...]'); process.exit(1); }

// ---- load: flatten tree, parse bounds/flags
function load(file) {
  const d = JSON.parse(readFileSync(file, 'utf8')), all = [];
  const walk = (o, parent, depth) => {
    const [l, t, r, b] = (o.bounds || '0,0,0,0').split(',').map(Number);
    const n = { o, parent, depth, class: o.class || '', id: o.id || null, text: o.text ?? null, desc: o.desc ?? null,
      flags: new Set((o.flags || '').split(',').filter(Boolean)), l, t, r, b, area: Math.max(0, r - l) * Math.max(0, b - t), kids: [] };
    n.idName = n.id ? n.id.slice(n.id.lastIndexOf('/') + 1) : null;
    n.short = n.class.slice(n.class.lastIndexOf('.') + 1);
    all.push(n);
    n.kids = (o.children || []).map(c => walk(c, n, depth + 1));
    return n;
  };
  const root = walk(d.root, null, 0);
  return { file, pkg: d.package, screen: d.screen, root, all };
}
const sub = n => [n, ...n.kids.flatMap(sub)];
const inside = (n, anc) => { for (let p = n; p; p = p.parent) if (p === anc) return true; return false; };
// Text-hidden dumps replace letters with x/X and digits with 9, so such strings carry no information.
const masked = s => !s || /^[xX9\s\p{P}\p{S}]*$/u.test(s);

// ---- selector grammar (mirrors Recipe.kt Selector) + evaluator
const KINDS = new Set(['id', 'text', 'text~', 'desc', 'desc~', 'class']);
function validSelector(s) {
  const parts = s.split(' & ').map(p => p.trim()).filter(Boolean);
  return parts.length > 0 && parts.every(p => { const i = p.indexOf(':'); return i > 0 && KINDS.has(p.slice(0, i)) && p.length > i + 1; });
}
function matcher(s) {
  const tests = s.split(' & ').map(p => {
    const i = p.indexOf(':'), k = p.slice(0, i), v = p.slice(i + 1), lc = v.toLowerCase();
    const eq = x => (x ?? '').trim().toLowerCase() === lc, has = x => (x ?? '').toLowerCase().includes(lc);
    switch (k) {
      case 'id': return n => v.includes('/') ? n.id === v : n.idName === v;
      case 'text': return n => eq(n.text) || (!(n.text || '').trim() && eq(n.desc));
      case 'text~': return n => has(n.text ?? n.desc);
      case 'desc': return n => eq(n.desc);
      case 'desc~': return n => has(n.desc);
      default: return n => n.class.endsWith(v);
    }
  });
  return n => tests.every(t => t(n));
}
const exists = (d, sel) => validSelector(sel) && d.all.some(matcher(sel));

// ---- analysis
function scrollables(d) { return d.all.filter(n => n.flags.has('scroll') || n.flags.has('collection')).sort((a, b) => b.area - a.area); }
function rowShape(row) { const ids = [...new Set(sub(row).map(n => n.idName).filter(Boolean))].sort(); return ids.length ? ids.join(',') : sub(row).map(n => n.short).join('>'); }
function rowStats(list) {
  const rows = list.kids, shapes = new Map();
  rows.forEach(r => { const s = rowShape(r); shapes.set(s, (shapes.get(s) || 0) + 1); });
  const [shape, count] = [...shapes].sort((a, b) => b[1] - a[1])[0] || ['', 0];
  const common = rows.filter(r => rowShape(r) === shape);
  const ids = new Map();
  rows.forEach(r => { const seen = new Map(); sub(r).filter(n => n.idName).forEach(n => { if (!seen.has(n.idName)) seen.set(n.idName, n); });
    seen.forEach((n, k) => { const e = ids.get(k) || { rows: 0, len: 0, top: 0, click: 0, texts: 0 };
      e.rows++; e.len += (n.text || '').length; e.top += n.t - r.t; e.click += n.flags.has('click') ? 1 : 0; e.texts += n.text ? 1 : 0; ids.set(k, e); }); });
  return { rows, shape, count, common, ids };
}
const mainList = d => scrollables(d).find(n => n.kids.length > 1) || scrollables(d)[0];

function draft(d) {
  const r = { name: `DRAFT ${d.pkg}`, package: d.pkg };
  if (d.screen) r.screen = d.screen.slice(d.screen.lastIndexOf('.') + 1);
  const list = mainList(d), outside = n => !list || !inside(n, list);
  if (list?.id) r.list = `id:${list.idName}`;
  const titles = d.all.filter(n => n.idName && outside(n) && n.text && (n.flags.has('heading') || /title|toolbar_?text|header/i.test(n.idName))).sort((a, b) => a.t - b.t);
  if (titles[0]) r.title = `id:${titles[0].idName}`;
  if (list) {
    const st = rowStats(list);
    // Stable ids: present in >=60% of rows, not clickable-only controls. Title = highest and shortest-leaning text; secondary = next lower text.
    const cand = [...st.ids].filter(([, e]) => e.rows >= 0.6 * st.rows.length && e.texts > 0 && e.click < e.rows)
      .map(([k, e]) => ({ k, top: e.top / e.rows, len: e.len / e.rows })).sort((a, b) => a.top - b.top || a.len - b.len);
    const named = cand.find(c => /title|name|sender|subject|header/i.test(c.k)) || cand[0];
    if (named) r.itemTitle = `id:${named.k}`;
    const sec = cand.filter(c => c.k !== named?.k).find(c => c.top >= (named?.top ?? 0) && /summary|subtitle|message|snippet|preview|body|text|desc/i.test(c.k)) || cand.find(c => c.k !== named?.k && c.top >= (named?.top ?? 0));
    if (sec) r.itemSecondary = `id:${sec.k}`;
  }
  const actionRe = /send|search|compose|attach|mic|camera|call|add|new|back|nav|up\b|close|more|menu/i, actions = [], seen = new Set();
  for (const n of d.all.filter(n => (n.flags.has('click') || n.flags.has('edit')) && outside(n) && !n.flags.has('disabled')).sort((a, b) => b.t - a.t || a.l - b.l)) {
    const sel = n.idName && actionRe.test(n.idName) ? `id:${n.idName}` : (!masked(n.desc) && actionRe.test(n.desc || '') ? `desc:${n.desc}` : null);
    if (sel && !seen.has(sel) && !n.flags.has('edit')) { seen.add(sel); actions.push(sel); }
  }
  if (actions.length) r.actions = actions;
  const adRe = /(^|_)(ad|ads|advert\w*|promo\w*|banner|sponsor\w*|upsell|offer)(_|$)/i;
  const hide = [...new Set(d.all.filter(n => n.idName && adRe.test(n.idName)).map(n => `id:${n.idName}`))];
  if (hide.length) r.hide = hide;
  return r;
}

// ---- outline
function outline(d) {
  const out = [`== ${d.file}`, `package: ${d.pkg}`, `screen: ${d.screen}`, `nodes: ${d.all.length}`];
  const sc = scrollables(d);
  out.push('scrollable containers:');
  sc.slice(0, 6).forEach(n => out.push(`  ${n.short} id=${n.id ?? '-'} children=${n.kids.length} area=${n.area}${n === mainList(d) ? '  <- main list' : ''}`));
  const list = mainList(d);
  if (list) {
    const st = rowStats(list);
    out.push(`repeated row shape: ${st.count}/${st.rows.length} rows share [${st.shape}]`);
    [...st.ids].sort((a, b) => b[1].rows - a[1].rows).forEach(([k, e]) => out.push(`  ${k}  in ${e.rows}/${st.rows.length} rows, avg text len ${(e.len / e.rows).toFixed(0)}, avg top offset ${(e.top / e.rows).toFixed(0)}${e.click ? ', clickable' : ''}`));
  }
  out.push('clickable / editable:');
  d.all.filter(n => n.flags.has('click') || n.flags.has('edit')).forEach(n =>
    out.push(`  ${n.flags.has('edit') ? 'edit ' : 'click'} ${n.short} id=${n.idName ?? '-'} desc=${n.desc ? JSON.stringify(n.desc) : '-'}${list && inside(n, list) ? ' (in list)' : ''}`));
  return out.join('\n');
}

// ---- main: group dumps by package|screen, keep only selectors present in every dump of the group
const dumps = files.map(load), groups = new Map();
dumps.forEach(d => { const k = `${d.pkg}|${d.screen}`; groups.set(k, [...(groups.get(k) || []), d]); });
if (!jsonOnly) dumps.forEach(d => console.log(outline(d) + '\n'));
const recipes = [], notes = [];
for (const ds of groups.values()) {
  const r = draft(ds[0]), keep = sel => ds.every(d => exists(d, sel));
  const filter = (key, sel) => { if (keep(sel)) return true; notes.push(`dropped ${key} ${sel}: not valid or not in all ${ds.length} dump(s)`); return false; };
  for (const k of ['list', 'title', 'itemTitle', 'itemSecondary']) if (r[k] && !filter(k, r[k])) delete r[k];
  for (const k of ['actions', 'hide']) if (r[k]) { r[k] = r[k].filter(s => filter(k, s)); if (!r[k].length) delete r[k]; }
  if (r.itemTitle === r.itemSecondary) delete r.itemSecondary;
  if (r.actions) r.actions = r.actions.slice(0, 4);
  recipes.push(r);
}
if (!jsonOnly) console.log('== DRAFT recipe (review before use; copy to calmports/recipes/*.json)');
console.log(JSON.stringify(recipes.length === 1 ? recipes : recipes, null, 2));
if (!jsonOnly && notes.length) console.log('\nvalidation notes:\n' + notes.map(n => '  ' + n).join('\n'));
if (!jsonOnly) console.log(`\nvalidation: ${recipes.length} recipe(s); every selector matches the grammar and a node in each input dump.`);
