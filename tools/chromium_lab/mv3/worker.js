const startup = crypto.randomUUID();
let pending = Promise.resolve();

async function record() {
  const { visits = 0 } = await chrome.storage.local.get("visits");
  const state = { visits: visits + 1, startup };
  await chrome.storage.local.set(state);
  return state;
}

chrome.runtime.onMessage.addListener((message, sender, reply) => {
  if (sender.id !== chrome.runtime.id || message !== "visit" || sender.frameId !== 0 ||
      !sender.url?.startsWith("http://127.0.0.1:18765/lab/")) return false;
  pending = pending.then(record).then(reply, () => reply({ error: "storage" }));
  return true;
});
