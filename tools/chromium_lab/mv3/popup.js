const button = document.querySelector("#permission");
const permission = { origins: ["http://localhost/*"] };
async function render() {
  const { visits = 0 } = await chrome.storage.local.get("visits");
  document.querySelector("#count").textContent = "对照页已访问 " + visits + " 次";
  const granted = await chrome.permissions.contains(permission);
  button.textContent = granted ? "撤销 localhost 权限" : "授权 localhost";
  button.disabled = false;
  button.onclick = async () => {
    button.disabled = true;
    try {
      if (granted) await chrome.permissions.remove(permission);
      else await chrome.permissions.request(permission);
    } finally {
      await render();
    }
  };
}
render();
