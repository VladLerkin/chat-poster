package max

import (
	"encoding/json"
	"testing"
)

func TestSplitMaxAttachBatches_MixedPhotoAndVideo(t *testing.T) {
	attaches := []map[string]any{
		{"_type": "PHOTO", "photoToken": "p1"},
		{"_type": "PHOTO", "photoToken": "p2"},
		{"_type": "FILE", "fileId": int64(100)},
		{"_type": "FILE", "fileId": int64(101)},
		{"_type": "PHOTO", "photoToken": "p3"},
	}

	batches := splitMaxAttachBatches(attaches)
	if len(batches) != 4 {
		t.Fatalf("expected 4 batches, got %d", len(batches))
	}
	if len(batches[0]) != 2 || batches[0][0]["photoToken"] != "p1" || batches[0][1]["photoToken"] != "p2" {
		t.Fatalf("unexpected batch 0: %#v", batches[0])
	}
	if len(batches[1]) != 1 || batches[1][0]["fileId"] != int64(100) {
		t.Fatalf("unexpected batch 1: %#v", batches[1])
	}
	if len(batches[2]) != 1 || batches[2][0]["fileId"] != int64(101) {
		t.Fatalf("unexpected batch 2: %#v", batches[2])
	}
	if len(batches[3]) != 1 || batches[3][0]["photoToken"] != "p3" {
		t.Fatalf("unexpected batch 3: %#v", batches[3])
	}
}

func TestSplitMaxAttachBatches_ChunksOverTenPhotos(t *testing.T) {
	attaches := make([]map[string]any, 12)
	for i := range attaches {
		attaches[i] = map[string]any{"_type": "PHOTO", "photoToken": i}
	}
	batches := splitMaxAttachBatches(attaches)
	if len(batches) != 2 {
		t.Fatalf("expected 2 batches, got %d", len(batches))
	}
	if len(batches[0]) != 10 || len(batches[1]) != 2 {
		t.Fatalf("expected 10 and 2 photos, got %d and %d", len(batches[0]), len(batches[1]))
	}
}

func TestFormatMaxError(t *testing.T) {
	got := formatMaxError(json.RawMessage(`{"error":"proto.payload","message":"invalid attaches","localizedMessage":"Ошибка валидации"}`))
	want := "Ошибка валидации [proto.payload: invalid attaches]"
	if got != want {
		t.Fatalf("got %q, want %q", got, want)
	}

	gotSimple := formatMaxError(json.RawMessage(`{"localizedMessage":"Ошибка валидации"}`))
	if gotSimple != "Ошибка валидации" {
		t.Fatalf("got %q, want %q", gotSimple, "Ошибка валидации")
	}
}
