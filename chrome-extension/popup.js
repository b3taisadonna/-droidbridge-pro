// DroidBridge Pro popup — Manifest V3 (Chrome & Opera compatible).
// No inline handlers: external script only (MV3 CSP).

async function loadPopup() {
  const data = await chrome.storage.local.get(['wirelessConfig', 'cleanupIntervalHours', 'customScripts']);
  const config = data.wirelessConfig || {};
  const label = config.label || '';
  const host = config.ipAddress || '';
  const port = config.port || 5555;

  document.getElementById('deviceLabel').textContent =
    label || (host ? 'Android-Gerät' : 'Kein Gerät konfiguriert');
  document.getElementById('deviceAddress').textContent =
    host ? `${host}:${port}` : 'Bitte in den Einstellungen die IP-Adresse des Fire TV eintragen.';
  document.getElementById('adbCommand').textContent =
    host ? `adb connect ${host}:${port}` : 'adb connect <IP-Adresse>:5555';

  const list = document.getElementById('scriptList');
  list.textContent = '';
  const scripts = Array.isArray(data.customScripts) ? data.customScripts : [];
  if (scripts.length === 0) {
    const li = document.createElement('li');
    li.textContent = 'Keine Skripte vorhanden.';
    list.appendChild(li);
  } else {
    for (const script of scripts) {
      const li = document.createElement('li');
      li.textContent = `${script.name || 'Skript'} `;
      const cat = document.createElement('span');
      cat.className = 'cat';
      cat.textContent = script.category ? `(${script.category})` : '';
      li.appendChild(cat);
      list.appendChild(li);
    }
  }

  const hours = data.cleanupIntervalHours;
  document.getElementById('cleanupInfo').textContent =
    hours && hours > 0
      ? `Erinnerung alle ${hours} Stunde(n) an die Speicherbereinigung.`
      : 'Deaktiviert (in den Einstellungen aktivierbar).';
}

document.getElementById('openOptions').addEventListener('click', () => {
  if (chrome.runtime.openOptionsPage) {
    chrome.runtime.openOptionsPage();
  } else {
    chrome.tabs.create({ url: chrome.runtime.getURL('options.html') });
  }
});

loadPopup().catch((error) => {
  console.error('DroidBridge popup:', error);
});
