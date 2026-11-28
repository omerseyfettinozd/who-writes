package notify

import (
	"sync"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

const (
	dbusUrgencyLow      byte = 0
	dbusUrgencyNormal   byte = 1
	dbusUrgencyCritical byte = 2

	dbusTypingExpireMs int32 = 30000
	dbusDefaultExpire  int32 = 0
)

// idMap maintains a concurrency-safe bidirectional mapping between
// notification keys and desktop notification IDs (replaces_id).
type idMap struct {
	mu    sync.Mutex
	byKey map[string]uint32
	byID  map[uint32]string
}

func newIDMap() *idMap {
	return &idMap{
		byKey: make(map[string]uint32),
		byID:  make(map[uint32]string),
	}
}

// replacesID returns the last known notification ID for key, or 0 if none.
func (m *idMap) replacesID(key string) uint32 {
	m.mu.Lock()
	defer m.mu.Unlock()
	return m.byKey[key]
}

// record binds key and id together, clearing any stale reverse entries.
// A zero id is ignored because desktop notification IDs are non-zero.
func (m *idMap) record(key string, id uint32) {
	if key == "" || id == 0 {
		return
	}
	m.mu.Lock()
	defer m.mu.Unlock()
	if oldID, ok := m.byKey[key]; ok && oldID != id {
		delete(m.byID, oldID)
	}
	if oldKey, ok := m.byID[id]; ok && oldKey != key {
		delete(m.byKey, oldKey)
	}
	m.byKey[key] = id
	m.byID[id] = key
}

// take removes key from the map and returns its ID if one was present.
func (m *idMap) take(key string) (uint32, bool) {
	m.mu.Lock()
	defer m.mu.Unlock()
	id, ok := m.byKey[key]
	if !ok {
		return 0, false
	}
	delete(m.byKey, key)
	delete(m.byID, id)
	return id, true
}

// closed removes id from the map (called upon NotificationClosed signal)
// and returns the key that owned it, if any.
func (m *idMap) closed(id uint32) (string, bool) {
	m.mu.Lock()
	defer m.mu.Unlock()
	key, ok := m.byID[id]
	if !ok {
		return "", false
	}
	delete(m.byID, id)
	if cur, exists := m.byKey[key]; exists && cur == id {
		delete(m.byKey, key)
	}
	return key, true
}

func (m *idMap) len() int {
	m.mu.Lock()
	defer m.mu.Unlock()
	return len(m.byKey)
}

func dbusUrgency(kind string) byte {
	switch kind {
	case model.KindGhost:
		return dbusUrgencyCritical
	case model.KindTyping, model.KindHealth:
		return dbusUrgencyNormal
	default:
		return dbusUrgencyNormal
	}
}

func dbusExpireTimeout(kind string) int32 {
	if kind == model.KindTyping {
		return dbusTypingExpireMs
	}
	return dbusDefaultExpire
}
