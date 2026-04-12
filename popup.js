// WhatsApp Yazıyor Bildirimi - Popup Script

document.addEventListener('DOMContentLoaded', () => {
  const enableToggle = document.getElementById('enableToggle');
  const soundToggle = document.getElementById('soundToggle');
  const cooldownInput = document.getElementById('cooldownInput');
  const clearHistoryBtn = document.getElementById('clearHistory');
  const historyList = document.getElementById('historyList');
  const statusBadge = document.getElementById('statusBadge');
  const statusDot = document.getElementById('statusDot');
  const statusText = document.getElementById('statusText');

  // Ayarları yükle
  chrome.storage.local.get(['enabled', 'soundEnabled', 'cooldownSeconds', 'history'], (result) => {
    enableToggle.checked = result.enabled !== false;
    soundToggle.checked = result.soundEnabled !== false;
    cooldownInput.value = result.cooldownSeconds || 5;

    updateStatusUI(enableToggle.checked);
    renderHistory(result.history || []);
  });

  // Bildirim toggle
  enableToggle.addEventListener('change', () => {
    const enabled = enableToggle.checked;
    chrome.storage.local.set({ enabled });
    updateStatusUI(enabled);
  });

  // Ses toggle
  soundToggle.addEventListener('change', () => {
    chrome.storage.local.set({ soundEnabled: soundToggle.checked });
  });

  // Cooldown değiştir
  cooldownInput.addEventListener('change', () => {
    let val = parseInt(cooldownInput.value) || 5;
    val = Math.max(1, Math.min(60, val));
    cooldownInput.value = val;
    chrome.storage.local.set({ cooldownSeconds: val });
  });

  // Geçmişi temizle
  clearHistoryBtn.addEventListener('click', () => {
    chrome.storage.local.set({ history: [] });
    renderHistory([]);
  });

  // Status UI güncelle
  function updateStatusUI(enabled) {
    if (enabled) {
      statusBadge.className = 'status-badge active';
      statusDot.className = 'status-dot on';
      statusText.textContent = 'Aktif - İzleniyor';
    } else {
      statusBadge.className = 'status-badge inactive';
      statusDot.className = 'status-dot off';
      statusText.textContent = 'Devre Dışı';
    }
  }

  // Geçmişi render et
  function renderHistory(history) {
    if (!history || history.length === 0) {
      historyList.innerHTML = `
        <div class="empty-history">
          <span class="emoji">💤</span>
          Henüz bildirim yok
        </div>
      `;
      return;
    }

    historyList.innerHTML = history.map(item => {
      const date = new Date(item.time);
      const timeStr = formatTime(date);
      return `
        <div class="history-item">
          <span class="history-contact">✍️ ${escapeHtml(item.contact)}</span>
          <span class="history-time">${timeStr}</span>
        </div>
      `;
    }).join('');
  }

  // Zamanı formatla
  function formatTime(date) {
    const now = new Date();
    const diff = now - date;

    if (diff < 60000) {
      return 'Az önce';
    } else if (diff < 3600000) {
      const mins = Math.floor(diff / 60000);
      return `${mins} dk önce`;
    } else if (diff < 86400000) {
      const hours = Math.floor(diff / 3600000);
      return `${hours} sa önce`;
    } else {
      return date.toLocaleDateString('tr-TR', {
        day: 'numeric',
        month: 'short',
        hour: '2-digit',
        minute: '2-digit'
      });
    }
  }

  // XSS koruması
  function escapeHtml(text) {
    const div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML;
  }

  // Geçmişi periyodik güncelle (popup açıkken)
  setInterval(() => {
    chrome.storage.local.get(['history'], (result) => {
      renderHistory(result.history || []);
    });
  }, 3000);
});
