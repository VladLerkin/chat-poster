package mobile

import "github.com/vlad/chat-poster/messenger-core/internal/engine"

// Bridge is exported for gomobile (Android .aar / iOS .xcframework).
type Bridge struct {
	eng *engine.Engine
}

func NewBridge(dataDir string) *Bridge {
	return &Bridge{eng: engine.New(dataDir)}
}

func (b *Bridge) Call(requestJSON string) string {
	return string(b.eng.HandleJSON([]byte(requestJSON)))
}
