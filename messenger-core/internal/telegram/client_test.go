package telegram

import (
	"testing"

	"github.com/gotd/td/tg"
)

func TestParsePeerAndTopic(t *testing.T) {
	t.Run("forum topic chat id", func(t *testing.T) {
		chatID := formatTopicChatID(123456789, 987654321, 42)
		if chatID != "channel:123456789:987654321:topic:42" {
			t.Fatalf("unexpected formatted chatID: %s", chatID)
		}

		peer, topicID, ok := parsePeerAndTopic(chatID)
		if !ok {
			t.Fatalf("expected ok=true")
		}
		if topicID != 42 {
			t.Fatalf("expected topicID=42, got %d", topicID)
		}
		ch, isCh := peer.(*tg.InputPeerChannel)
		if !isCh {
			t.Fatalf("expected *tg.InputPeerChannel, got %T", peer)
		}
		if ch.ChannelID != 123456789 || ch.AccessHash != 987654321 {
			t.Fatalf("unexpected channel peer: %+v", ch)
		}
	})

	t.Run("plain channel chat id", func(t *testing.T) {
		peer, topicID, ok := parsePeerAndTopic("channel:100:200")
		if !ok || topicID != 0 {
			t.Fatalf("expected ok=true, topicID=0; got ok=%v topicID=%d", ok, topicID)
		}
		if _, isCh := peer.(*tg.InputPeerChannel); !isCh {
			t.Fatalf("expected *tg.InputPeerChannel, got %T", peer)
		}
	})

	t.Run("invalid topic id", func(t *testing.T) {
		if _, _, ok := parsePeerAndTopic("channel:100:200:topic:0"); ok {
			t.Fatalf("expected ok=false for topic id 0")
		}
		if _, _, ok := parsePeerAndTopic("channel:100:200:topic:abc"); ok {
			t.Fatalf("expected ok=false for non-numeric topic id")
		}
	})
}
