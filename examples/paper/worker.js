// activeTab grants access only for the page the reader explicitly chose.
chrome.action.onClicked.addListener(async tab => {
  // Chromium delivers private clicks only after explicit incognito authorization.
  // Never look up a fallback tab in the regular profile.
  if (!Number.isInteger(tab.id) || tab.id < 0) return
  try {
    await chrome.scripting.executeScript({target: {tabId: tab.id}, files: ['readability.js', 'article.js', 'reading.js']})
    await chrome.action.setTitle({tabId: tab.id, title: '纸间 · 阅读模式'}).catch(() => {})
  } catch {
    // A restricted browser surface or a navigation can revoke the grant.
    // Never retry on a different document.
    await chrome.action.setTitle({tabId: tab.id, title: '纸间 · 当前网页无法读取'}).catch(() => {})
  }
})
