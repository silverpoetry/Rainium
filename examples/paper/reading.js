// Runs in the extension's isolated world only on a user invocation.
(function openReader() {
  const prior = globalThis.paperReader
  if (prior) return prior.close()
  if (!document.body || !/^https?:$/.test(location.protocol)) return

  let story
  try {
    story = paperArticle(document, getSelection()?.toString())
  } catch {
    // An unusually large or malformed DOM should still offer selection mode.
    story = null
  }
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
    h2,h3,h4,h5,h6,dt { font-size:1.16em; margin:1.65em 0 .55em; line-height:1.55; }
    blockquote { margin:1.4em 0; padding:0 1em; border-left:3px solid var(--accent); color:var(--muted); }
    article div:has(>br) { margin-bottom:1em; }
    article h2 { font-size:1.28em; }
    article h4,article h5,article h6 { font-size:1em; }
    article a { color:var(--accent); text-underline-offset:.18em; text-decoration-thickness:1px; }
    article ul,article ol { padding-inline-start:1.6em; margin:.6em 0 1.2em; }
    article li { margin:.3em 0; }
    article li p,article li ul,article li ol { margin:.2em 0; }
    article code,article kbd,article samp,pre { font-family:ui-monospace,monospace; }
    article :not(pre)>code { background:var(--tint); padding:.08em .25em; font-size:.88em; border-radius:.3em; }
    article figure { margin:1.25em 0; }
    article hr { border:0; border-top:1px solid var(--line); margin:1.6em 0; }
    article .table { max-width:100%; overflow-x:auto; margin:1.3em 0; }
    article table { width:100%; border-collapse:collapse; font-size:.87em; overflow-wrap:normal; }
    article td,article th { padding:.35em .65em; border:1px solid var(--line); text-align:start; }
    article th { background:var(--tint); }
    article img { display:block; max-width:100%; max-height:82vh; height:auto; margin:auto; }
    .picture { display:block; margin:.65em 0; text-align:center; }
    .picture button,.retry { background:var(--tint); color:var(--accent); padding:10px 16px; max-width:100%; }
    .picture button { width:100%; text-align:start; overflow-wrap:anywhere; }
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
  function showStory(story) {
    add(article, 'h1', story.title)
    if (story.lang) article.lang = story.lang
    const length = story.root.textContent.replace(/\s+/g, '').length
    const info = [story.author, story.date].filter(Boolean)
    if (length >= 80) {
      const rate = /[\u3400-\u9fff]/.test(story.root.textContent) ? 430 : 1050
      info.push(length.toLocaleString('zh-CN') + ' 字', '约 ' + Math.max(1, Math.ceil(length / rate)) + ' 分钟')
    }
    if (info.length) add(article, 'div', info.join('　·　'), 'note')

    const targets = new Map()
    const blockTags = new Set(('p h1 h2 h3 h4 h5 h6 div article section header main pre blockquote ' +
      'ol ul li hr figure figcaption dl dt dd table thead tbody tfoot tr th td caption').split(' '))
    const inline = new Set('a strong b em i u s sub sup small ruby rt rp mark abbr cite q code kbd samp br'.split(' '))
    function picture(parent, node) {
      const data = story.images?.[node.dataset.picture]
      if (!data) return
      const label = data.alt || '文章插图'
      const box = add(parent, 'span', null, 'picture')
      const load = button(box, '查看图片' + (data.alt ? '　' + label : ''), '加载图片 ' + label, () => {
        if (load.disabled) return
        load.disabled = true
        load.textContent = '正在加载图片…'
        const image = new Image()
        image.alt = label
        image.decoding = 'async'
        image.referrerPolicy = 'no-referrer'
        image.onload = () => {
          if (!box.isConnected) return
          box.replaceChildren(image)
          showProgress()
        }
        image.onerror = () => {
          load.disabled = false
          load.textContent = '图片加载失败，点此重试'
        }
        image.src = data.src
      })
    }

    // Only construct reader-owned nodes. No source HTML, attributes, CSS or
    // remote resources are inserted into the live page on entering the reader.
    function append(node, parent, depth) {
      if (depth > 110) return
      if (node.nodeType === 3) {
        parent.append(node.data)
        return
      }
      if (node.nodeType !== 1) return
      const tag = node.localName
      if (tag === 'img') return picture(parent, node)
      let target = parent
      if (tag === 'table') parent = add(parent, 'div', null, 'table')
      if (tag === 'a') {
        const href = node.getAttribute('href')
        if (href && /^https?:\/\//i.test(href)) {
          const url = new URL(href)
          target = add(parent, 'a')
          target.href = url.href
          target.rel = 'noopener noreferrer'
          if (url.hash && url.href.split('#')[0] === location.href.split('#')[0]) {
            target.onclick = event => {
              const anchor = targets.get(url.hash.slice(1))
              if (anchor) { event.preventDefault(); anchor.scrollIntoView({block: 'start'}) }
            }
          }
        }
      } else if (inline.has(tag) || blockTags.has(tag)) {
        const name = ['main','article','section','header'].includes(tag) ? 'div' : tag === 'h1' ? 'h2' : tag
        target = add(parent, name)
        if (tag === 'ol' && node.hasAttribute('start')) target.start = node.start
        if (tag === 'td' || tag === 'th') {
          target.colSpan = Math.min(50, node.colSpan)
          target.rowSpan = Math.min(100, node.rowSpan)
        }
      }
      if (node.id) targets.set(encodeURIComponent(node.id), target)
      for (const child of node.childNodes) append(child, target, depth + 1)
      if (target !== parent && ['div','p','h2','h3','h4','h5','h6'].includes(tag) &&
          !target.textContent.trim() && !target.querySelector('.picture,hr,br')) target.remove()
    }
    for (const child of story.root.childNodes) append(child, article, 0)
    add(article, 'div', null, 'end')
  }
  if (story) {
    showStory(story)
  } else {
    add(article, 'h1', '没有找到正文')
    add(article, 'p', '可以等页面加载完成后重新提取，或回到网页，选中想读的段落再打开纸间。')
    settings.hidden = true
    button(article, '重新提取', '重新提取正文', () => {
      dialog.close()
      cleanup()
      openReader()
    }).className = 'retry'
  }

  const dark = matchMedia('(prefers-color-scheme: dark)')
  const defaults = {size: 20, font: 'system', space: 'normal', skin: 'auto'}
  const prefs = {...defaults}
  const controls = []
  const labels = {
    skin: {auto: '自动', light: '素白', warm: '暖纸', dark: '夜间'},
    font: {system: '系统', sans: '黑体', serif: '宋体'},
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
    article.style.setProperty('--face', {
      system: 'system-ui, sans-serif',
      sans: '"Noto Sans CJK SC", "Noto Sans", sans-serif',
      serif: '"Noto Serif CJK SC", serif'
    }[prefs.font])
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
