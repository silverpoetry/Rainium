// Called once per user gesture in the extension's isolated world. No live page rewrites.
function paperArticle(page, selection = '') {
  const clean = text => (text || '').replace(/\s+/g, ' ').trim()
  const text = node => clean(node?.textContent)
  const doc = page.implementation.createHTMLDocument('')
  if (selection.trim()) {
    for (const line of selection.split(/\n+/).map(clean).filter(Boolean)) {
      const p = doc.createElement('p')
      p.textContent = line
      doc.body.append(p)
    }
    return {title: '选段', root: doc.body}
  }

  const ignore = [
    'script,style,noscript,template,link,meta,svg,canvas,iframe,object,embed,audio,video,source',
    'nav,aside,footer,form,button,select,input,textarea,dialog,summary,[contenteditable=true]',
    '[role=navigation],[role=banner],[role=complementary],[role=contentinfo],[role=search]',
    '[role=dialog],[role=toolbar],[role=button],[aria-hidden=true],[hidden],[inert]',
    '[itemprop=comment],[rel=prev],[rel=next],.ad,.ads,.advertisement,.sponsored',
    '#comments,.comments,.comment-list,.comment-section,.post-comments,.replies,.disqus_thread',
    '.related,.related-posts,.related-articles,.recommendations,.suggested-posts,.sidebar',
    '.share,.share-buttons,.social-share,.social-links,.subscribe,.newsletter,.widget',
    '.breadcrumb,.breadcrumbs,.pagination,.post-navigation,.post-footer,.entry-footer,.article-footer',
    '.toc,#toc,.table-of-contents,.screen-reader-text,.sr-only,.visually-hidden',
    '.copyright,.post-tags,.entry-tags,.article-tags,.author-box,.cookie-banner,.read-more'
  ].join(',')
  const bodySelector = '[itemprop~="articleBody"],.entry-content,.post-content,.article-content,' +
    '.article-body,.post-body,.wp-block-post-content,.markdown-body,.prose,#js_content'
  const meta = key => clean(page.querySelector('meta[property="' + key + '"],meta[name="' + key + '"]')?.content)
  const visible = node => {
    if (node.closest(ignore)) return false
    return !node.checkVisibility || node.checkVisibility({visibilityProperty: true}) ||
      page.defaultView.getComputedStyle(node).display === 'contents'
  }
  const roots = selector => [...page.querySelectorAll(selector)].filter(visible)
  const articles = roots('article,[role=article]').filter(el => !el.parentElement?.closest('article,[role=article]'))
  // When an article has sibling cards, only the one with its own unlinked
  // headline can win. Never merge several search results into a single story.
  const primary = articles.length > 1 ? articles.filter(node =>
    node.querySelector('h1') && !node.querySelector('h1 a[href]')) : articles
  const story = primary.length === 1 ? primary[0] : null
  const bodies = roots(bodySelector).filter(el => !el.parentElement?.closest(bodySelector) &&
    (!story || story.contains(el)))
  const explicit = bodies.length === 1 ? bodies[0] : null
  if (!story && !explicit && articles.length > 1) return
  const main = roots('main,[role=main]')[0]
  const scope = explicit || story || main || page.body
  const context = story || explicit?.closest('article,[role=article]') || main || scope
  const firstText = (root, selector) => text([...root.querySelectorAll(selector)].find(visible))
  const heading = firstText(context, 'h1,.entry-title,.post-title,[itemprop=headline]') ||
    meta('og:title') || firstText(page, 'main h1,body > h1')
  const author = firstText(context, '[rel=author],[itemprop=author],.byline,.post-author,.entry-author') ||
    meta('author')
  const stamp = context.querySelector('[itemprop=datePublished],time[datetime],.published')
  const date = stamp?.getAttribute('datetime') || stamp?.getAttribute('content') ||
    meta('article:published_time') || text(stamp)
  const structured = !!explicit || !!(story && (heading || date || story.querySelector('p'))) ||
    !!(heading && (meta('og:type') === 'article' || date ||
      (main?.querySelector('h1') && main.querySelector('p') && !main.querySelector('h2 a,h3 a,article a'))))
  if (!story && !explicit && (scope.matches('[role=feed]') ||
      scope.querySelector('[role=feed]') || /(?:搜索结果|百度搜索|搜狗搜索|必应搜索|search results|\s[-–]\s(?:Bing|Google 搜索))\s*$/i.test(page.title))) return

  // Build an inert input document. Keep ranking hints, never copy handlers, media
  // requests, page scripts or hidden descendants. Bound the work on enormous feeds.
  const base = doc.createElement('base')
  base.href = page.baseURI
  doc.head.append(base)
  doc.title = heading || page.title
  const structural = new Set(('article main header section div p span a b strong i em u s sub sup small ' +
    'ruby rt rp mark abbr cite q code pre kbd samp br hr blockquote h1 h2 h3 h4 h5 h6 ' +
    'dl dt dd ul ol li table thead tbody tfoot tr th td caption figure figcaption img time').split(' '))
  const metadata = '.byline,.post-meta,.entry-meta,.article-meta,.post-author,.entry-author,' +
    '[itemprop=author],[rel=author],[itemprop=datePublished],.published,.post-date'
  function address(raw) {
    if (!raw) return
    try {
      const url = new URL(raw, page.baseURI)
      if (/^https?:$/.test(url.protocol) && !url.username && !url.password) return url.href
    } catch {}
  }
  const images = []
  let elements = 0
  let characters = 0
  function visit(from, to, depth) {
    if (depth > 100 || ++elements > 22000 || characters > 1600000) throw new RangeError('Article size')
    for (const item of from.childNodes) {
      if (item.nodeType === 3) {
        characters += item.length
        if (characters > 1600000) throw new RangeError('Article size')
        to.append(item.data)
        continue
      }
      if (item.nodeType !== 1 || item.matches(ignore) || item.matches(metadata)) continue
      const tag = item.localName
      if (tag === 'header' && !item.closest('article,main,[role=main],[role=article]')) continue
      if (tag === 'time' && (item === stamp || item.closest('header'))) continue
      if (tag === 'h1' && (text(item) === heading || (!story && !explicit && !heading))) continue
      const style = page.defaultView.getComputedStyle(item)
      if (style.display === 'none' || style.visibility === 'hidden' || style.contentVisibility === 'hidden' ||
          style.opacity === '0') continue
      const node = doc.createElement(structural.has(tag) ? tag : 'div')
      if (tag === 'img') {
        const src = address(item.getAttribute('data-src') || item.getAttribute('data-original')) ||
          address(item.currentSrc || item.getAttribute('src'))
        if (!src || ['width','height'].some(k => item.hasAttribute(k) && Number(item.getAttribute(k)) <= 2) ||
            item.matches('.avatar,.emoji,.icon,.logo,[role=presentation]')) continue
        node.dataset.picture = String(images.push({src, alt: clean(item.alt).slice(0, 250)}) - 1)
      }
      if (tag === 'a') {
        const href = address(item.getAttribute('href'))
        if (href) node.setAttribute('href', href)
      }
      for (const attr of ['class', 'id', 'dir', 'colspan', 'rowspan', 'start']) {
        if (item.hasAttribute(attr)) node.setAttribute(attr, item.getAttribute(attr).slice(0, 240))
      }
      visit(item, node, depth + 1)
      to.append(node)
    }
  }
  visit(scope, doc.body, 0)
  const metadataTitle = heading || clean(page.title).split(/\s+[|–—-]\s+/)[0]
  const valid = (root, marked) => {
    const count = text(root).length
    if (!count) return false
    const links = [...root.querySelectorAll('a[href]')].reduce((n, a) => n + text(a).length, 0)
    if (links > count * (marked ? .85 : .42)) return false
    if (marked) return true
    if (root.querySelectorAll('h2 a,h3 a,h4 a').length >= 3) return false
    return count >= 120 || (!!heading && !!root.querySelector('p,pre,blockquote') && count >= 32)
  }
  let root = doc.body
  let parsed
  // Preserve a publisher's explicit article body, including one-line posts,
  // poetry, source code and tables. Use Readability to rank ambiguous layouts.
  if (!structured && root.querySelectorAll('h2 a,h3 a,h4 a').length >= 3) return
  if (!explicit && !(structured && text(root).length < 240)) {
    const original = root
    parsed = new Readability(doc.cloneNode(true), {
      charThreshold: 180, maxElemsToParse: 23000, disableJSONLD: true,
      serializer: element => element
    }).parse()
    if (parsed?.content && valid(parsed.content, structured)) root = parsed.content
    if (story && text(root).length < text(original).length * .5 && valid(original, true)) root = original
  }
  if (!valid(root, structured)) return
  const title = heading || clean(parsed?.title) || metadataTitle || page.location.hostname
  const first = root.querySelector('h1,h2,.entry-title,.post-title')
  if (first && text(first) === title) first.remove()
  if (!text(root)) return
  return {
    title: title.slice(0, 300), root, images, author: (author || clean(parsed?.byline)).slice(0, 90),
    date: /^(\d{4})[-./](\d{2})[-./](\d{2})/.exec(date)?.slice(1).join('.') || '',
    lang: (scope.closest('[lang]')?.lang || '').slice(0, 32)
  }
}
