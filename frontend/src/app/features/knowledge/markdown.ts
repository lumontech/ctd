/**
 * Markdown minimale e sicuro per le note: prima si fa l'escape di tutto l'HTML,
 * poi si applicano solo titoli, elenchi, grassetto, corsivo, [[collegamenti]] e link http(s).
 * I collegamenti interni diventano <a class="wikilink" href="#nota/<titolo>">.
 */
function esc(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}

function inline(s: string, exists: (title: string) => boolean): string {
  let out = esc(s);
  out = out.replace(/\[\[([^\]|#]+)(?:[|#]([^\]]*))?\]\]/g, (_m, title: string, alias?: string) => {
    const t = title.trim();
    const cls = exists(t) ? 'wikilink' : 'wikilink missing';
    return `<a class="${cls}" href="#nota/${encodeURIComponent(t)}">${alias ? alias.trim() : t}</a>`;
  });
  out = out.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
  out = out.replace(/(^|[^*])\*([^*\s][^*]*)\*/g, '$1<em>$2</em>');
  out = out.replace(/(^|[\s(])(https?:\/\/[^\s<)]+)/g, '$1<a href="$2" target="_blank" rel="noopener noreferrer">$2</a>');
  return out;
}

export function renderMarkdown(md: string, exists: (title: string) => boolean): string {
  const lines = (md ?? '').replace(/\r\n/g, '\n').split('\n');
  const html: string[] = [];
  let list = false;
  let para: string[] = [];
  const flush = () => {
    if (para.length) html.push(`<p>${para.map((l) => inline(l, exists)).join('<br>')}</p>`);
    para = [];
  };
  for (const raw of lines) {
    const line = raw.trimEnd();
    const h = /^(#{1,4})\s+(.*)$/.exec(line);
    const li = /^\s*[-*]\s+(.*)$/.exec(line);
    if (h) {
      flush();
      if (list) { html.push('</ul>'); list = false; }
      const lvl = Math.min(4, h[1].length + 1);
      html.push(`<h${lvl}>${inline(h[2], exists)}</h${lvl}>`);
    } else if (li) {
      flush();
      if (!list) { html.push('<ul>'); list = true; }
      html.push(`<li>${inline(li[1], exists)}</li>`);
    } else if (!line.trim()) {
      flush();
      if (list) { html.push('</ul>'); list = false; }
    } else {
      if (list) { html.push('</ul>'); list = false; }
      para.push(line);
    }
  }
  flush();
  if (list) html.push('</ul>');
  return html.join('\n');
}
