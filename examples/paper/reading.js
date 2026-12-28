// Runs in the extension's isolated world only on a user invocation.
(() => {
  const prior = globalThis.paperReader
  if (prior) return prior.close()
  if (!document.body || !/^https?:$/.test(location.protocol)) return

  const clean = value => value.replace(/\s+/g, ' ').trim()
  const omit = 'nav,aside,footer,form,script,style,noscript,button,dialog,' +
    '[role=navigation],[role=banner],[role=complementary],[aria-hidden=true],[hidden],[inert],' +
    '.advertisement,.comments,.post-meta,.related-posts,.share-buttons,.social-share'
  const main = 'article,main,[role=main],[itemprop=articleBody],.article-content,.entry-content,.post-content,#js_content'
  const blocks = 'p,h2,h3,h4,pre,li,blockquote,figcaption,dd,dt'
  function extract() {
    const selection = getSelection()?.toString().trim()
    if (selection) return {
      title: '选段', rows: selection.split(/\n+/).filter(Boolean).map(text => ['p', text])
    }
    const items = []
    const score = new Map()
    const candidates = document.querySelectorAll(blocks)
    // One bounded, read-only pass. No timers, mutation listeners or crawling.
    for (let i = 0; i < Math.min(candidates.length, 4500); ++i) {
      const node = candidates[i]
      if (node.closest(omit) || node.parentElement?.closest('pre,blockquote,li')) continue
      const tag = node.localName
      const text = tag === 'pre' ? node.textContent.trim() : clean(node.textContent)
      if (!text || (!/^h\d/.test(tag) && node.childElementCount &&
          node.querySelector('a') && clean(node.querySelector('a').textContent).length >= text.length * .86)) continue
      items.push([node, tag, text])
      if (text.length < 20 || /^h\d/.test(tag)) continue
      let parent = node.parentElement
      for (let depth = 0; parent && depth < 6; depth++, parent = parent.parentElement) {
        const points = Math.min(text.length, 450) + 35
        const weight = parent.matches(main) ? 2 : 1 / (1 + depth * .19)
        score.set(parent, (score.get(parent) ?? 0) + points * weight)
      }
    }
    let root, best = 0
    for (const [candidate, points] of score) {
      if (points > best) { best = points; root = candidate }
    }
    root ??= document.querySelector(main)
    if (!root) return {rows: []}
    const title = clean((root.querySelector('h1') || document.querySelector('h1'))?.textContent ||
      document.querySelector('meta[property="og:title"]')?.content || document.title || location.hostname)
    const rows = []
    let chars = 0
    for (const [node, tag, text] of items) {
      if (!root.contains(node) || text === title || rows.at(-1)?.[1] === text) continue
      // Only visible text; do not copy source markup, handlers, forms or tracking pixels.
      if (node.checkVisibility && !node.checkVisibility({visibilityProperty: true})) continue
      const value = tag === 'pre' ? text : clean(node.innerText)
      if (!value) continue
      rows.push([tag, value])
      chars += value.length
    }
    if (!rows.length && root.matches(main)) {
      for (const text of root.innerText.split(/\n+/).map(clean)) {
        if (text && text !== title) { rows.push(['p', text]); chars += text.length }
      }
    }
    return {title, rows: chars < 65 ? [] : rows}
  }

  const story = extract()
  const host = document.createElement('div')
  const shadow = host.attachShadow({mode: 'closed'})
  function add(parent, tag, text, cls) {
    const node = document.createElement(tag)
    if (text != null) node.textContent = text
    if (cls) node.className = cls
    parent.append(node)
    return node
  }
  function button(parent, text, description, click) {
    const node = add(parent, 'button', text)
    node.type = 'button'
    node.setAttribute('aria-label', description)
    node.addEventListener('click', click)
    return node
  }

  add(shadow, 'style', `
    :host { all:initial!important; color-scheme:normal; }
    * { box-sizing:border-box; }
    dialog {
      --paper:#f9faf9; --ink:#19282e; --muted:#607077; --accent:#176678; --tint:#e1edef;
      --line:#dae3e5; --size:20px; --lead:1.88; --face:system-ui,sans-serif;
      border:none; margin:0; max-width:none; max-height:none; padding:0;
      position:fixed; inset:0; width:100%; height:100%; overflow:hidden;
      background:var(--paper); color:var(--ink); text-align:start; direction:ltr;
      font:normal 16px/1.5 system-ui,sans-serif; -webkit-text-size-adjust:100%;
      letter-spacing:normal; word-spacing:normal; text-transform:none; text-shadow:none;
    }
    dialog[open] { display:flex; flex-direction:column; }
    /* Paint behind the floating dock in the very first frame. The root
       clip limits this solid fill, leaving dialog bounds and scrolling alone. */
    dialog::backdrop { inset:0 0 -100%; background:var(--paper, #f9faf9); }
    dialog[data-skin=warm] {
      --paper:#f7f0df; --ink:#393022; --muted:#786348; --accent:#80401b; --tint:#eadac2; --line:#e4d7bd;
    }
    dialog[data-skin=dark] {
      color-scheme:dark; --paper:#191f23; --ink:#e0e5e4; --muted:#9bb0b6;
      --accent:#9ad5d4; --line:#343f43; --tint:#2d484e;
    }
    .rail { display:flex; flex:none; align-items:center; gap:4px; padding:4px clamp(8px,3vw,24px); }
    .rail b { padding:0 6px; font-size:17px; font-weight:600; color:var(--accent); letter-spacing:2px; }
    .rail span { flex:1; white-space:nowrap; text-overflow:ellipsis; overflow:hidden; font-size:13px; color:var(--muted); }
    button {
      appearance:none; border:none; padding:0 12px; min-height:44px; min-width:44px;
      border-radius:15px; color:inherit; font:500 15px/1.3 system-ui,sans-serif; background:none;
      cursor:pointer; touch-action:manipulation; -webkit-tap-highlight-color:transparent;
    }
    .rail button:last-child { padding:0; font:300 27px/1 system-ui,sans-serif; }
    button:active,button[aria-pressed=true],button[aria-expanded=true] { color:var(--accent); background:var(--tint); }
    button:focus-visible { outline:2px solid var(--accent); outline-offset:-2px; }
    button:disabled { opacity:.35; }
    .track { height:2px; background:var(--line); flex:none; }
    .track div { height:100%; background:var(--accent); transform-origin:left; transform:scaleX(0); }
    .tools {
      position:absolute; z-index:1; top:58px; right:clamp(10px,3vw,24px);
      width:min(340px,calc(100% - 20px)); max-height:calc(100% - 74px);
      padding:10px; overflow:auto; overscroll-behavior:contain;
      border:1px solid var(--line); background:var(--paper); border-radius:22px;
      box-shadow:0 8px 26px #0f202618;
    }
    @media(min-width:1050px) {
      .tools { width:clamp(246px,23vw,340px); right:14px; }
      article { max-width:min(36em, 52vw); }
    }
    .tools div { display:flex; align-items:center; justify-content:space-between; gap:2px; padding:3px 0; }
    .tools div+div { border-top:1px solid var(--line); }
    .tools span { padding:0 6px; color:var(--muted); font-size:14px; }
    .tools button { flex:1; padding:0 3px; }
    .tools output { min-width:42px; text-align:center; font-variant-numeric:tabular-nums; }
    .scroll { overflow:auto; overscroll-behavior:contain; flex:1; min-height:0; outline:none; }
    .rail button:focus:not(:focus-visible) { outline:none; }
    article {
      width:min(100%,36em); margin:auto; padding:clamp(22px,6vh,64px) clamp(20px,5.6vw,48px) 118px;
      font-family:var(--face); font-size:var(--size); line-height:var(--lead);
      overflow-wrap:anywhere; line-break:strict;
    }
    h1 { margin:0 0 .45em; font-size:1.66em; font-weight:650; line-height:1.38; text-wrap:balance; }
    .note { color:var(--muted); font:14px/1.6 system-ui,sans-serif; margin-bottom:2.1em; }
    p { margin:0 0 1.05em; }
    h2,h3,h4,dt { font-size:1.16em; margin:1.65em 0 .55em; line-height:1.55; }
    blockquote { margin:1.4em 0; padding:0 1em; border-left:3px solid var(--accent); color:var(--muted); }
    .item { display:list-item; margin:.4em 0 .4em 1.2em; }
    pre { white-space:pre-wrap; font-size:.85em; background:var(--tint); padding:1em; border-radius:12px; }
    figcaption { color:var(--muted); font-size:.9em; margin:1em 0; }
    .end { width:32px; border-top:2px solid var(--line); margin:2em auto 0; }
  `)

  const dialog = add(shadow, 'dialog')
  dialog.setAttribute('aria-label', '纸间阅读模式')
  const rail = add(dialog, 'div', null, 'rail')
  add(rail, 'b', '纸间')
  add(rail, 'span', location.hostname)
  const settings = button(rail, '排版', '调整排版', () => toggle(tools.hidden))
  settings.setAttribute('aria-expanded', 'false')
  button(rail, '×', '退出阅读模式', () => dialog.close())
  const progress = add(add(dialog, 'div', null, 'track'), 'div')
  const tools = add(dialog, 'section', null, 'tools')
  tools.hidden = true
  const scroll = add(dialog, 'div', null, 'scroll')
  scroll.tabIndex = -1
  scroll.setAttribute('aria-label', '阅读正文')
  const article = add(scroll, 'article')
  article.setAttribute('dir', 'auto')
  if (story.rows.length) {
    add(article, 'h1', story.title)
    const length = story.rows.reduce((n, [, text]) => n + text.replace(/\s+/g, '').length, 0)
    const minutes = Math.max(1, Math.ceil(length / (/[一-龥]/.test(story.rows[0][1]) ? 430 : 1050)))
    add(article, 'div', length.toLocaleString('zh-CN') + ' 字　·　约 ' + minutes + ' 分钟', 'note')
    for (const [tag, value] of story.rows) {
      if (tag === 'li') add(article, 'p', value, 'item')
      else add(article, tag === 'dd' ? 'p' : tag, value)
    }
    add(article, 'div', null, 'end')
  } else {
    add(article, 'h1', '没有找到正文')
    add(article, 'p', '回到网页，选中一段文字后再打开纸间，即可阅读选段。')
    settings.hidden = true
  }

  const dark = matchMedia('(prefers-color-scheme: dark)')
  const defaults = {size: 20, font: 'sans', space: 'normal', skin: 'auto'}
  const prefs = {...defaults}
  const controls = []
  const labels = {
    skin: {auto: '自动', light: '素白', warm: '暖纸', dark: '夜间'},
    font: {sans: '黑体', serif: '宋体'},
    space: {small: '紧凑', normal: '标准', large: '宽松'}
  }
  function toggle(open) {
    tools.hidden = !open
    settings.setAttribute('aria-expanded', String(open))
    if (!open) scroll.focus({preventScroll: true})
  }
  function showProgress() {
    const range = scroll.scrollHeight - scroll.clientHeight
    progress.style.transform = 'scaleX(' + (range > 0 ? Math.max(0, Math.min(1, scroll.scrollTop / range)) : 1) + ')'
  }
  function render() {
    const top = scroll.scrollTop
    const ratio = top / Math.max(1, scroll.scrollHeight - scroll.clientHeight)
    dialog.dataset.skin = prefs.skin === 'auto' ? (dark.matches ? 'dark' : 'light') : prefs.skin
    article.style.setProperty('--size', prefs.size + 'px')
    article.style.setProperty('--lead', {small: '1.62', normal: '1.88', large: '2.16'}[prefs.space])
    article.style.setProperty('--face', prefs.font === 'serif' ? '"Noto Serif CJK SC", serif' : 'system-ui, sans-serif')
    number.value = String(prefs.size)
    smaller.disabled = prefs.size <= 14
    larger.disabled = prefs.size >= 34
    for (const [node, key, value] of controls) node.setAttribute('aria-pressed', String(prefs[key] === value))
    if (top) scroll.scrollTop = ratio * (scroll.scrollHeight - scroll.clientHeight)
    showProgress()
  }
  let changed = false
  function save(key, value) {
    changed = true
    prefs[key] = value
    render()
    chrome.storage.local.set({typography: prefs}).catch(() => {})
  }
  const sizes = add(tools, 'div')
  add(sizes, 'span', '字号')
  const smaller = button(sizes, 'A−', '缩小字号', () => save('size', Math.max(14, prefs.size - 2)))
  const number = add(sizes, 'output')
  const larger = button(sizes, 'A＋', '放大字号', () => save('size', Math.min(34, prefs.size + 2)))
  for (const [key, name] of [['font', '字体'], ['space', '行距'], ['skin', '纸色']]) {
    const row = add(tools, 'div')
    add(row, 'span', name)
    for (const [value, text] of Object.entries(labels[key])) {
      controls.push([button(row, text, name + ' ' + text, () => save(key, value)), key, value])
    }
  }

  function cleanup() {
    dark.removeEventListener('change', render)
    window.removeEventListener('resize', showProgress)
    window.removeEventListener('pagehide', cleanup)
    host.remove()
    if (globalThis.paperReader?.host === host) delete globalThis.paperReader
  }
  dialog.addEventListener('close', cleanup, {once: true})
  dialog.addEventListener('cancel', event => {
    if (!tools.hidden) { event.preventDefault(); toggle(false) }
  })
  scroll.addEventListener('pointerdown', () => { if (!tools.hidden) toggle(false) })
  scroll.addEventListener('scroll', showProgress, {passive: true})
  document.documentElement.append(host)
  try {
    dialog.showModal()
    scroll.focus({preventScroll: true})
  } catch {
    cleanup()
    return
  }
  globalThis.paperReader = {host, close() { dialog.close(); cleanup() }}
  dark.addEventListener('change', render)
  window.addEventListener('resize', showProgress)
  window.addEventListener('pagehide', cleanup)
  render()
  chrome.storage.local.get('typography').then(({typography: saved}) => {
    if (!host.isConnected || changed || !saved) return
    if (Number.isInteger(saved.size) && saved.size >= 14 && saved.size <= 34) prefs.size = saved.size
    for (const key of Object.keys(labels)) {
      if (Object.hasOwn(labels[key], saved[key])) prefs[key] = saved[key]
    }
    render()
  }).catch(() => {})
})()
