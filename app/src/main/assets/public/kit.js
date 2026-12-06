/* Mini DJ — the one DOM helper the player uses.
     h('div', { class: 'x', text: 'safe text', onclick: fn, style: 'css' }, ...children)
   `text` and string children always go in as text (textContent / text nodes), never as markup. */
export const h = (tag, props, ...kids) => {
  const e = document.createElement(tag);
  if (props) for (const k in props) { const v = props[k]; if (v == null || v === false) continue;
    if (k === 'class') e.className = v; else if (k === 'text') e.textContent = v; else if (k === 'style') e.style.cssText = v;
    else if (k.startsWith('on')) e.addEventListener(k.slice(2), v); else if (k === 'dataset') Object.assign(e.dataset, v); else e.setAttribute(k, v === true ? '' : v); }
  for (const c of kids.flat(Infinity)) if (c != null && c !== false) e.appendChild(typeof c === 'string' || typeof c === 'number' ? document.createTextNode(String(c)) : c);
  return e;
};
