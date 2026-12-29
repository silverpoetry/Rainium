// Run with playwright-core available to Node and CHROME_BIN set to a Chromium executable.
// All document and image requests are intercepted. No external site is needed.
const {test, before, after} = require('node:test')
const {strict: assert} = require('node:assert')
const {readFileSync} = require('node:fs')
const {join} = require('node:path')
const {chromium} = require('playwright-core')
const files = ['readability.js', 'article.js', 'reading.js'].map(name =>
  readFileSync(join(__dirname, '../examples/paper', name), 'utf8'))
let browser
before(async () => { browser = await chromium.launch({executablePath: process.env.CHROME_BIN}) })
after(async () => browser?.close())

test('an authorized private click targets only the tab supplied by Chromium', async () => {
  const calls = []
  let listener
  const chrome = {
    action: {onClicked: {addListener: handler => { listener = handler }}, setTitle: async () => {}},
    scripting: {executeScript: async request => { calls.push(request.target.tabId) }}
  }
  const worker = readFileSync(join(__dirname, '../examples/paper/worker.js'), 'utf8')
  require('node:vm').runInNewContext(worker, {chrome})
  await listener({id: 44, incognito: true})
  await listener({id: 51, incognito: false})
  await listener({incognito: true})
  await listener({id: -1})
  assert.deepEqual(calls, [44, 51])
})

async function open(t, html, select) {
  const page = await browser.newPage({viewport: {width: 390, height: 844}})
  t.after(() => page.close())
  const requests = []
  await page.route('**/*', route => {
    if (route.request().isNavigationRequest()) {
      return route.fulfill({contentType: 'text/html; charset=utf-8', body: html})
    }
    requests.push(route.request().url())
    return route.abort()
  })
  await page.goto('https://reader.test/story')
  await page.evaluate(() => {
    window.chrome ??= {}
    chrome.storage = {local: {get: async () => ({}), set: async () => {}}}
    const attach = Element.prototype.attachShadow
    Element.prototype.attachShadow = function (opts) {
      window.readerShadow = attach.call(this, opts)
      return window.readerShadow
    }
  })
  if (select) await page.evaluate(select)
  const before = await page.locator('body').innerHTML()
  const run = async () => { for (const script of files) await page.evaluate(script) }
  await run()
  const read = () => page.evaluate(() => {
    const article = window.readerShadow.querySelector('article')
    return {title: article.querySelector('h1')?.textContent, text: article.innerText,
      html: article.innerHTML, width: article.scrollWidth, page: document.documentElement.clientWidth}
  })
  return {page, run, read, before, requests}
}

test('reader starts with the system font and respects a saved serif choice', async t => {
  const html = '<article><h1>雨天</h1><p>今天下雨。</p></article>'
  const family = page => page.evaluate(() => getComputedStyle(window.readerShadow.querySelector('article')).fontFamily)
  const fresh = await open(t, html)
  assert.match(await family(fresh.page), /^system-ui/)
  const saved = await open(t, html, () => {
    chrome.storage.local.get = async () => ({typography: {font: 'serif'}})
  })
  assert.match(await family(saved.page), /Noto Serif/)
})

test('single short article keeps its one line, date and title, without the site UI', async t => {
  const {read, page, run, before} = await open(t, '<header><h1>网站</h1></header><main><article>' +
    '<nav>上篇</nav><header><h1>雨天</h1><time datetime="2026-03-08T13:00:00+08:00">今天</time></header>' +
    '<div class="prose"><p>今天下雨。</p></div><footer>转载声明</footer></article><nav>下篇</nav></main>')
  const story = await read()
  assert.equal(story.title, '雨天')
  assert.match(story.text, /2026.03.08/)
  assert.match(story.text, /今天下雨。/)
  assert.doesNotMatch(story.text, /网站|上篇|下篇|声明|1 分钟/)
  await run()
  assert.equal(await page.locator('body').innerHTML(), before)
  assert.equal(await page.evaluate(() => !!window.paperReader), false)
})

test('short article without a known class and plain text with line breaks', async t => {
  const {read} = await open(t, '<article><h1>A note</h1><div>One<br>Two</div></article>')
  assert.match((await read()).html, /One<br>Two/)
})

test('nested lists, inline links, quotes, code, tables, hidden text and images', async t => {
  const {read, page, requests} = await open(t, '<style>.invisible{display:none}</style><main><h1>技术笔记</h1>' +
    '<div class="entry-content"><p>正文包含<strong>重点</strong><span class="invisible">隐藏</span>。' +
    '<a href="/news" onclick="alert(1)">链接</a><a href="javascript:alert(1)">文本</a></p>' +
    '<blockquote>引文</blockquote><ol start="4"><li>甲<ul><li>乙</li></ul></li></ol>' +
    '<pre><code>  one\n  two</code></pre><table><tr><th>表头</th><td>单元格</td></tr></table>' +
    '<figure><img data-src="/a.jpg" alt="配图" onerror="bad()"><figcaption>图注</figcaption></figure>' +
    '<section class="comments"><p>评论</p></section><aside>推荐</aside></div></main>')
  const story = await read()
  assert.equal(story.title, '技术笔记')
  assert.doesNotMatch(story.html, /onerror|onclick|javascript:|评论|推荐|隐藏|<img/)
  for (const part of ['<strong>重点', '<blockquote>', '<ol start="4">', '<ul>', '  one\n  two',
    '<table>', '<figcaption>', 'href="https://reader.test/news"', '查看图片']) assert.ok(story.html.includes(part), part)
  assert.equal(story.width, story.page)
  assert.deepEqual(requests, [])
  await page.evaluate(() => readerShadow.querySelector('.picture button').click())
  await page.waitForFunction(() => readerShadow.querySelector('.picture button').textContent.includes('失败'))
  assert.deepEqual(requests, ['https://reader.test/a.jpg'])
})

test('Readability ranks a generic long page and leaves surrounding controls out', async t => {
  const para = 'A real paragraph with several clauses, including a date, a name and a few details. '.repeat(5)
  const {read} = await open(t, '<title>Report | Example</title><div role="banner">header</div>' +
    '<div><div><h1>Report</h1><p>' + para + '</p><h2>Section</h2><p>' + para + 'End.</p></div>' +
    '<div class="advertisement">commercial</div></div><footer>contact</footer>')
  const story = await read()
  assert.match(story.text, /End\./)
  assert.match(story.html, /<h2>Section/)
  assert.doesNotMatch(story.text, /commercial|header|contact/)
  assert.equal(story.text.split('Report').length, 2)
})

test('a selection overrides the article and is rendered literally', async t => {
  const {read} = await open(t, '<article><h1>原文</h1><p>其他文字</p><p id="choice">&lt;img&gt; 片段</p></article>',
    () => getSelection().selectAllChildren(document.getElementById('choice')))
  const story = await read()
  assert.equal(story.title, '选段')
  assert.match(story.html, /&lt;img&gt;/)
  assert.doesNotMatch(story.text, /其他文字/)
})

test('archive cards are not concatenated and retry works after content arrives', async t => {
  const {read,page} = await open(t, '<main>' +
    '<article><h2><a href="/post">列表标题</a></h2><p>一段很长的摘要内容。</p></article>'.repeat(16) + '</main>')
  assert.equal((await read()).title, '没有找到正文')
  await page.evaluate(() => {
    document.querySelector('main').innerHTML = '<article><h1>新内容</h1><p>加载完成</p></article>'
    readerShadow.querySelector('.retry').click()
  })
  assert.equal((await read()).title, '新内容')
})

test('a single headed main is readable even when the text is short', async t => {
  const {read} = await open(t, '<main><h1>题记</h1><p>夜雨。</p></main>')
  assert.match((await read()).text, /夜雨。/)
})

test('real article wins over sibling recommendation cards', async t => {
  const {read} = await open(t, '<main><article><h1>正题</h1><p>一行文字</p></article>' +
    '<article><h2><a href="/news">其他文章</a></h2><p>摘要</p></article></main>')
  const article = await read()
  assert.match(article.text, /一行文字/)
  assert.doesNotMatch(article.text, /摘要|其他文章/)
})

test('linked result lists do not turn into articles', async t => {
  const {read} = await open(t, '<main><h1>查询</h1>' +
    '<div><h2><a href="/a">结果</a></h2><p>这里是索引摘要，并非完整文章。</p></div>'.repeat(18) + '</main>')
  assert.equal((await read()).title, '没有找到正文')
})
