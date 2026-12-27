const buttons = document.querySelectorAll("button")
function select(layout) {
  for (const button of buttons) {
    button.setAttribute("aria-pressed", String(button.dataset.layout === layout))
  }
}

chrome.storage.local.get({layout: "default"}).then(({layout}) => select(layout))
for (const button of buttons) {
  button.onclick = async () => {
    const layout = button.dataset.layout
    await chrome.storage.local.set({layout})
    select(layout)
  }
}
