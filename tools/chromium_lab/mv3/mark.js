if (location.origin === "http://127.0.0.1:18765") {
  chrome.runtime.sendMessage("visit").then(state => {
    if (Number.isSafeInteger(state.visits)) {
      document.documentElement.dataset.rainiumVisits = String(state.visits);
      document.documentElement.dataset.rainiumWorker = state.startup;
    }
  });
}
