// DroidBridge Pro — Manifest V3 Service Worker (Chrome & Opera compatible).
// Opera (Chromium-based) supports MV3 service workers, chrome.storage, chrome.alarms
// and chrome.notifications exactly like Chrome, so no Opera-specific code is required.

const CLEANUP_ALARM = 'droidbridge_auto_cleanup_reminder';

const DEFAULT_SCRIPTS = [
  {
    id: 'script-doze-trim',
    name: 'Tiefen-Doze & Speicher-Trim',
    category: 'Wartung',
    commands: [
      'adb shell dumpsys deviceidle force-idle',
      'adb shell pm trim-caches 16G',
      'adb shell sm fstrim',
      'adb shell am kill-all'
    ]
  },
  {
    id: 'script-ui-snappy',
    name: 'UI-Reaktionszeit 0.25x Boost',
    category: 'Display & UI',
    commands: [
      'adb shell settings put global window_animation_scale 0.25',
      'adb shell settings put global transition_animation_scale 0.25',
      'adb shell settings put global animator_duration_scale 0.25'
    ]
  },
  {
    id: 'script-network-dns',
    name: 'Private DNS & WLAN-Stack Reset',
    category: 'Netzwerk',
    commands: [
      'adb shell settings put global private_dns_mode hostname',
      'adb shell settings put global private_dns_specifier one.one.one.one',
      'adb shell svc wifi disable',
      'adb shell svc wifi enable'
    ]
  },
  {
    id: 'script-battery-diag',
    name: 'Akku- & Wakelock-Diagnose',
    category: 'Diagnose',
    commands: [
      'adb shell dumpsys battery | grep -E "level|temperature|voltage"',
      'adb shell dumpsys power | grep "Wake Locks"',
      'adb shell dumpsys alarm | head -n 25'
    ]
  }
];

async function ensureDefaults() {
  const existing = await chrome.storage.local.get(['wirelessConfig', 'cleanupIntervalHours', 'customScripts']);
  const updates = {};
  if (!existing.wirelessConfig) {
    updates.wirelessConfig = {
      ipAddress: '',
      port: 5555,
      label: ''
    };
  }
  if (existing.cleanupIntervalHours === undefined || existing.cleanupIntervalHours === null) {
    updates.cleanupIntervalHours = 24;
  }
  if (!Array.isArray(existing.customScripts) || existing.customScripts.length === 0) {
    updates.customScripts = DEFAULT_SCRIPTS;
  }
  if (Object.keys(updates).length > 0) {
    await chrome.storage.local.set(updates);
  }
  return { ...existing, ...updates };
}

async function scheduleCleanupAlarm() {
  const data = await chrome.storage.local.get(['cleanupIntervalHours']);
  const hours = Number(data.cleanupIntervalHours ?? 24);
  await chrome.alarms.clear(CLEANUP_ALARM);
  if (hours > 0) {
    chrome.alarms.create(CLEANUP_ALARM, {
      delayInMinutes: 1,
      periodInMinutes: Math.max(30, hours * 60)
    });
  }
}

chrome.runtime.onInstalled.addListener(async () => {
  await ensureDefaults();
  await scheduleCleanupAlarm();
});

chrome.runtime.onStartup.addListener(async () => {
  await ensureDefaults();
  await scheduleCleanupAlarm();
});

// Keep the reminder in sync when the user changes the interval in the options page.
chrome.storage.onChanged.addListener((changes, areaName) => {
  if (areaName === 'local' && changes.cleanupIntervalHours) {
    scheduleCleanupAlarm().catch((error) => console.error('DroidBridge alarm:', error));
  }
});

chrome.alarms.onAlarm.addListener((alarm) => {
  if (alarm.name === CLEANUP_ALARM) {
    chrome.notifications.create('droidbridge_cleanup', {
      type: 'basic',
      iconUrl: 'icons/icon128.png',
      title: 'DroidBridge Pro — Geplante Gerätewartung',
      message: 'Prüfen Sie die Bereinigungsvorschau für Caches und temporäre Dateien.'
    });
  }
});
