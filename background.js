// WhatsApp Yazıyor Bildirimi - Background Service Worker

// Bildirim geçmişini ve cooldown'ları takip et
const notificationCooldowns = new Map();
const COOLDOWN_MS = 5000; // Aynı kişi için 5 saniye cooldown

// Content script'ten gelen mesajları dinle
chrome.runtime.onMessage.addListener((message, sender, sendResponse) => {
  if (message.type === 'TYPING_DETECTED') {
    handleTypingDetected(message.data);
    sendResponse({ success: true });
  }
  if (message.type === 'CHECK_SETTINGS') {
    chrome.storage.local.get(['enabled', 'soundEnabled', 'cooldownSeconds'], (result) => {
      sendResponse({
        enabled: result.enabled !== false, // varsayılan: açık
        soundEnabled: result.soundEnabled !== false,
        cooldownSeconds: result.cooldownSeconds || 5
      });
    });
    return true; // async response
  }
});

async function handleTypingDetected(data) {
  const { contactName, chatType } = data;

  // Ayarları kontrol et
  const settings = await getSettings();
  if (!settings.enabled) return;

  // Cooldown kontrolü
  const now = Date.now();
  const cooldownMs = (settings.cooldownSeconds || 5) * 1000;
  const lastNotification = notificationCooldowns.get(contactName);
  
  if (lastNotification && (now - lastNotification) < cooldownMs) {
    // return; // Spam engellemesi kaldırıldı, direkt bildirim
  }

  // Cooldown'u güncelle
  notificationCooldowns.set(contactName, now);

  // Bildirimi oluştur
  const notificationId = `typing_${contactName}_${now}`;
  
  const notificationOptions = {
    type: 'basic',
    iconUrl: 'icons/icon128.png',
    title: '✍️ WhatsApp - Yazıyor!',
    message: `${contactName} sana mesaj yazıyor...`,
    priority: 2,
    requireInteraction: false,
    silent: !settings.soundEnabled
  };

  try {
    await chrome.notifications.create(notificationId, notificationOptions);
    
    // 4 saniye sonra bildirimi otomatik kapat
    setTimeout(() => {
      chrome.notifications.clear(notificationId);
    }, 4000);

    // Geçmişe kaydet
    saveToHistory(contactName, now);
  } catch (error) {
    console.error('Bildirim oluşturulamadı:', error);
  }
}

function getSettings() {
  return new Promise((resolve) => {
    chrome.storage.local.get(['enabled', 'soundEnabled', 'cooldownSeconds'], (result) => {
      resolve({
        enabled: result.enabled !== false,
        soundEnabled: result.soundEnabled !== false,
        cooldownSeconds: result.cooldownSeconds || 5
      });
    });
  });
}

function saveToHistory(contactName, timestamp) {
  chrome.storage.local.get(['history'], (result) => {
    const history = result.history || [];
    history.unshift({
      contact: contactName,
      time: timestamp
    });
    // Son 50 kaydı tut
    if (history.length > 50) {
      history.length = 50;
    }
    chrome.storage.local.set({ history });
  });
}

// Bildirime tıklandığında WhatsApp sekmesine odaklan
chrome.notifications.onClicked.addListener((notificationId) => {
  chrome.tabs.query({ url: 'https://web.whatsapp.com/*' }, (tabs) => {
    if (tabs.length > 0) {
      chrome.tabs.update(tabs[0].id, { active: true });
      chrome.windows.update(tabs[0].windowId, { focused: true });
    }
  });
});
