// DroidBridge Pro options page — Manifest V3 (Chrome & Opera compatible).

const DEFAULT_PORT = 5555;

function showStatus(text) {
  document.getElementById('status').textContent = text;
}

async function loadOptions() {
  const data = await chrome.storage.local.get(['wirelessConfig', 'cleanupIntervalHours']);
  const config = data.wirelessConfig || {};
  document.getElementById('ipAddress').value = config.ipAddress || '';
  document.getElementById('port').value = config.port || DEFAULT_PORT;
  document.getElementById('label').value = config.label || '';
  document.getElementById('cleanupInterval').value = String(data.cleanupIntervalHours ?? 24);
}

async function saveOptions() {
  const host = document.getElementById('ipAddress').value.trim();
  const port = Number.parseInt(document.getElementById('port').value, 10) || DEFAULT_PORT;
  const label = document.getElementById('label').value.trim();
  const cleanup = Number.parseInt(document.getElementById('cleanupInterval').value, 10) || 0;

  if (host && !/^\d{1,3}(\.\d{1,3}){3}$/.test(host) && !/^[a-zA-Z0-9.-]+$/.test(host)) {
    showStatus('Bitte eine gültige IP-Adresse oder einen Hostnamen eingeben.');
    return;
  }

  await chrome.storage.local.set({
    wirelessConfig: { ipAddress: host, port, label },
    cleanupIntervalHours: cleanup
  });
  showStatus('Gespeichert. Die Einstellung gilt ab sofort für Chrome/Opera und die Erinnerung wurde angepasst.');
}

async function resetDefaults() {
  document.getElementById('ipAddress').value = '';
  document.getElementById('port').value = DEFAULT_PORT;
  document.getElementById('label').value = '';
  document.getElementById('cleanupInterval').value = '24';
  await chrome.storage.local.set({
    wirelessConfig: { ipAddress: '', port: DEFAULT_PORT, label: '' },
    cleanupIntervalHours: 24
  });
  showStatus('Standardwerte wiederhergestellt.');
}

document.getElementById('save').addEventListener('click', () => {
  saveOptions().catch((error) => showStatus(`Fehler beim Speichern: ${error.message}`));
});
document.getElementById('resetDefaults').addEventListener('click', () => {
  resetDefaults().catch((error) => showStatus(`Fehler: ${error.message}`));
});

loadOptions().catch((error) => console.error('DroidBridge options:', error));
