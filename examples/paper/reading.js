const style = document.createElement("style")
function applyLayout(layout) {
  if (layout !== "large" && layout !== "relaxed") {
    style.remove()
    return
  }
  const size = layout === "large" ? "1.45rem" : "1.15rem"
  style.textContent = `
    main p, article p, .mw-parser-output p {
      max-width: 36em !important;
      font-size: ${size} !important;
      line-height: 2 !important;
      letter-spacing: .03em !important;
    }`
  document.head.append(style)
}
chrome.storage.local.get("layout").then(({layout}) => applyLayout(layout))
chrome.storage.onChanged.addListener((changes, area) => {
  if (area === "local" && changes.layout) applyLayout(changes.layout.newValue)
})
