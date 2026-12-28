// activeTab grants access only for the page the reader explicitly chose.
chrome.action.onClicked.addListener(async tab => {
  if (!tab.id || tab.incognito) return
  try {
    await chrome.scripting.executeScript({target: {tabId: tab.id}, files: ['readability.js', 'article.js', 'reading.js']})
  } catch {
    // A restricted browser surface or a navigation can revoke the grant.
    // Never retry on a different document.
    await chrome.action.setTitle({tabId: tab.id, title: '请在普通网页中打开纸间'}).catch(() => {})
  }
})
