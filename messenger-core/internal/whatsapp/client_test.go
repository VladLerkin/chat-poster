package whatsapp

import (
	"testing"

	"go.mau.fi/whatsmeow/types"
)

func TestMapJoinedGroupsHandlesCommunities(t *testing.T) {
	parentJID := types.NewJID("120363000000000001", types.GroupServer)
	sub1JID := types.NewJID("120363000000000002", types.GroupServer)
	sub2JID := types.NewJID("120363000000000003", types.GroupServer)
	regularJID := types.NewJID("120363000000000004", types.GroupServer)

	groups := []*types.GroupInfo{
		{
			JID:         parentJID,
			GroupName:   types.GroupName{Name: "Школа 5"},
			GroupParent: types.GroupParent{IsParent: true},
		},
		{
			JID:               sub1JID,
			GroupName:         types.GroupName{Name: "Школа 5"},
			GroupLinkedParent: types.GroupLinkedParent{LinkedParentJID: parentJID},
			GroupIsDefaultSub: types.GroupIsDefaultSub{IsDefaultSubGroup: true},
		},
		{
			JID:               sub2JID,
			GroupName:         types.GroupName{Name: "5А класс"},
			GroupLinkedParent: types.GroupLinkedParent{LinkedParentJID: parentJID},
		},
		{
			JID:       regularJID,
			GroupName: types.GroupName{Name: "Друзья"},
		},
	}

	got := mapJoinedGroups(groups)
	if len(got) != 3 {
		t.Fatalf("expected 3 sendable groups (parent excluded), got %d: %+v", len(got), got)
	}

	if got[0].ChatID != sub1JID.String() || got[0].Name != "Школа 5" || got[0].DisplayHandle != "Школа 5" {
		t.Fatalf("unexpected default subgroup: %+v", got[0])
	}
	if got[1].ChatID != sub2JID.String() || got[1].Name != "Школа 5 / 5А класс" || got[1].DisplayHandle != "Школа 5" {
		t.Fatalf("unexpected linked subgroup: %+v", got[1])
	}
	if got[2].ChatID != regularJID.String() || got[2].Name != "Друзья" || got[2].DisplayHandle != "" {
		t.Fatalf("unexpected regular group: %+v", got[2])
	}
}
