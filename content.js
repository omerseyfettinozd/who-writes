// WhatsApp Yazıyor Bildirimi - Content Script
// WhatsApp Web sayfasında "yazıyor..." durumunu algılar

(function () {
  'use strict';

  console.log('[WhatsApp Bildirim] Eklenti yüklendi, yazıyor algılama başlatılıyor...');

  // Dil desteği: "typing", "yazıyor" vb.
  const TYPING_KEYWORDS = [
    'typing',
    'yazıyor',
    'escribiendo',
    'digitando',
    'печатает',
    'schreibt',
    'écrit',
    'sta scrivendo',
    'aan het typen',
    'mengetik'
  ];

  // Aktif olarak izlenen yazıyor durumları
  const activeTypingStates = new Map();

  // Son bildirim zamanları (content script seviyesinde de cooldown)
  const lastNotified = new Map();
  const LOCAL_COOLDOWN_MS = 3000;

  // Şu an aktif olan sohbetin adını al
  function getActiveChatName() {
    // WhatsApp Web'de aktif sohbet başlığı
    const selectors = [
      // Ana sohbet başlığındaki kişi adı
      'header span[title]',
      '#main header span[title]',
      'div[data-testid="conversation-info-header"] span[title]',
      'div[data-testid="conversation-header"] span[title]'
    ];

    for (const sel of selectors) {
      const el = document.querySelector(sel);
      if (el && el.title && el.closest('#main')) {
        return el.title;
      }
    }

    // Fallback: #main içindeki header'da title olan ilk span
    const mainHeader = document.querySelector('#main header');
    if (mainHeader) {
      const spans = mainHeader.querySelectorAll('span[title]');
      for (const span of spans) {
        if (span.title && span.title.length > 0) {
          return span.title;
        }
      }
    }

    return null;
  }

  // Yazıyor durumunu kontrol eden fonksiyon
  function checkForTypingIndicator() {
    // WhatsApp Web'de yazıyor durumu gösterilen alanlar
    const typingSelectors = [
      // Aktif sohbetteki yazıyor durumu
      '#main header span[title="typing…"]',
      '#main header span[title="yazıyor…"]',
      '#main header span[title*="typing"]',
      '#main header span[title*="yazıyor"]',
      // Sohbet listesindeki yazıyor durumu  
      'div[data-testid="cell-frame-secondary"] span[title*="typing"]',
      'div[data-testid="cell-frame-secondary"] span[title*="yazıyor"]'
    ];

    for (const sel of typingSelectors) {
      const elements = document.querySelectorAll(sel);
      elements.forEach(el => {
        processTypingElement(el);
      });
    }
  }

  // Yazıyor durumunu metinden algıla
  function isTypingText(text) {
    if (!text) return false;
    const lower = text.toLowerCase().trim();
    return TYPING_KEYWORDS.some(kw => lower.includes(kw));
  }

  // Yazıyor elementini işle
  function processTypingElement(element) {
    const text = element.textContent || element.title || '';
    if (!isTypingText(text)) return;

    // Hangi sohbetten geldiğini bul
    let contactName = null;

    // Aktif sohbetteyse
    const mainSection = element.closest('#main');
    if (mainSection) {
      contactName = getActiveChatName();
    }

    // Sohbet listesindeyse
    if (!contactName) {
      const chatRow = element.closest('[data-testid="cell-frame-container"]') ||
        element.closest('[data-testid="list-item"]') ||
        element.closest('div[tabindex="-1"]');
      if (chatRow) {
        const nameEl = chatRow.querySelector('span[title]');
        if (nameEl) {
          contactName = nameEl.title;
        }
      }
    }

    if (!contactName) {
      contactName = 'Bilinmeyen Kişi';
    }

    // Cooldown kontrolü
    const now = Date.now();
    const lastTime = lastNotified.get(contactName);
    if (lastTime && (now - lastTime) < LOCAL_COOLDOWN_MS) {
      // return; // Spam engellemesi kaldırıldı
    }

    lastNotified.set(contactName, now);

    // Background script'e bildir
    sendTypingNotification(contactName);
  }

  // Background script'e yazıyor bildirimi gönder
  function sendTypingNotification(contactName) {
    console.log(`[WhatsApp Bildirim] "${contactName}" yazıyor algılandı!`);

    try {
      chrome.runtime.sendMessage({
        type: 'TYPING_DETECTED',
        data: {
          contactName: contactName,
          chatType: 'individual',
          timestamp: Date.now()
        }
      });
    } catch (error) {
      console.error('[WhatsApp Bildirim] Mesaj gönderilemedi:', error);
    }
  }

  // ==========================================
  // MutationObserver ile DOM değişikliklerini izle
  // ==========================================

  function startObserving() {
    // Ana observer: Tüm sayfa değişikliklerini izle
    const mainObserver = new MutationObserver((mutations) => {
      for (const mutation of mutations) {
        // Eklenen node'ları kontrol et
        if (mutation.addedNodes.length > 0) {
          mutation.addedNodes.forEach(node => {
            if (node.nodeType === Node.ELEMENT_NODE) {
              checkNodeForTyping(node);
            }
          });
        }

        // Metin değişikliklerini kontrol et
        if (mutation.type === 'characterData') {
          const parentEl = mutation.target.parentElement;
          if (parentEl) {
            checkNodeForTyping(parentEl);
          }
        }

        // Attribute değişikliklerini kontrol et (title attribute)
        if (mutation.type === 'attributes' && mutation.attributeName === 'title') {
          checkNodeForTyping(mutation.target);
        }
      }
    });

    // Observer'ı başlat
    mainObserver.observe(document.body, {
      childList: true,
      subtree: true,
      characterData: true,
      attributes: true,
      attributeFilter: ['title']
    });

    console.log('[WhatsApp Bildirim] MutationObserver başlatıldı');
  }

  // Bir node'u yazıyor durumu için kontrol et
  function checkNodeForTyping(node) {
    if (!node || !node.querySelectorAll) return;

    // Node'un kendisini kontrol et
    if (node.tagName === 'SPAN') {
      const title = node.getAttribute('title') || '';
      const text = node.textContent || '';
      if (isTypingText(title) || isTypingText(text)) {
        processTypingElement(node);
        return;
      }
    }

    // Alt elementleri kontrol et
    const spans = node.querySelectorAll('span');
    spans.forEach(span => {
      const title = span.getAttribute('title') || '';
      const text = span.textContent || '';
      if (isTypingText(title) || isTypingText(text)) {
        processTypingElement(span);
      }
    });
  }

  // ==========================================
  // Periyodik tarama (yedek mekanizma)
  // ==========================================

  function startPolling() {
    setInterval(() => {
      checkForTypingIndicator();
    }, 1500); // Her 1.5 saniyede bir kontrol et
    console.log('[WhatsApp Bildirim] Periyodik tarama başlatıldı (1.5s)');
  }

  // ==========================================
  // Başlatma
  // ==========================================

  function init() {
    // WhatsApp Web'in tamamen yüklenmesini bekle
    const waitForApp = setInterval(() => {
      const appLoaded = document.querySelector('#app') ||
        document.querySelector('[data-testid="chat-list"]') ||
        document.querySelector('div[data-app]');

      if (appLoaded) {
        clearInterval(waitForApp);
        console.log('[WhatsApp Bildirim] WhatsApp Web yüklendi, izleme başlatılıyor...');
        startObserving();
        startPolling();
      }
    }, 1000);

    // Maximum 30 saniye bekle, sonra yine de başlat
    setTimeout(() => {
      clearInterval(waitForApp);
      console.log('[WhatsApp Bildirim] Zaman aşımı, izleme başlatılıyor...');
      startObserving();
      startPolling();
    }, 30000);
  }

  // Sayfa hazır olduğunda başlat
  if (document.readyState === 'complete') {
    init();
  } else {
    window.addEventListener('load', init);
  }
})();
