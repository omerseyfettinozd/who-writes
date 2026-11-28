package wa

import (
	"context"
	"fmt"
	"slices"
	"strings"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/types"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

func bestContactName(info types.ContactInfo, fallback string) string {
	switch {
	case info.FullName != "":
		return info.FullName
	case info.FirstName != "":
		return info.FirstName
	case info.BusinessName != "":
		return info.BusinessName
	case info.PushName != "":
		return info.PushName
	default:
		return fallback
	}
}

func mergeContact(dst *model.Contact, src model.Contact) {
	if dst.LID == "" && src.LID != "" {
		dst.LID = src.LID
	}
	if dst.Phone == "" && src.Phone != "" {
		dst.Phone = src.Phone
	}
	if dst.PushName == "" && src.PushName != "" {
		dst.PushName = src.PushName
	}
	if (dst.Name == "" || dst.Name == dst.ID || dst.Name == dst.Phone) && src.Name != "" {
		dst.Name = src.Name
	}
}

// Contacts returns all known contacts from the local whatsmeow store together
// with joined groups when connected.
func (c *Client) Contacts(ctx context.Context) ([]model.Contact, error) {
	c.mu.Lock()
	cli := c.wa
	c.mu.Unlock()

	if cli == nil || cli.Store == nil || cli.Store.ID == nil || cli.Store.Deleted {
		return nil, nil
	}

	allContacts, err := cli.Store.Contacts.GetAllContacts(ctx)
	if err != nil {
		return nil, fmt.Errorf("get all contacts: %w", err)
	}

	byID := make(map[string]*model.Contact, len(allContacts))
	for rawJID, info := range allContacts {
		jid := rawJID.ToNonAD()
		if !isPNServer(jid.Server) && !isLIDServer(jid.Server) {
			continue
		}

		canonical, lid := normalizeJID(ctx, jid, types.EmptyJID, c.waLIDLookup, c.lids)
		if canonical == "" {
			continue
		}

		var phone string
		if parsed, err := types.ParseJID(canonical); err == nil && isPNServer(parsed.Server) {
			phone = parsed.User
			if lid == "" && cli.Store.LIDs != nil {
				if l, err := cli.Store.LIDs.GetLIDForPN(ctx, parsed); err == nil && !l.IsEmpty() {
					lidJID := canonicalLID(l)
					if !lidJID.IsEmpty() {
						lid = lidJID.String()
						if c.lids != nil {
							_ = c.lids.PutLIDMapping(ctx, lid, canonical)
						}
					}
				}
			}
		}

		fallback := phone
		if fallback == "" {
			fallback = canonical
		}
		entry := model.Contact{
			ID:       canonical,
			LID:      lid,
			Name:     bestContactName(info, fallback),
			PushName: info.PushName,
			Phone:    phone,
			IsGroup:  false,
		}

		if existing, ok := byID[canonical]; ok {
			mergeContact(existing, entry)
		} else {
			cp := entry
			byID[canonical] = &cp
		}
	}

	for _, g := range c.joinedGroups(ctx, cli) {
		gc := g
		byID[gc.ID] = &gc
	}

	out := make([]model.Contact, 0, len(byID))
	for _, ct := range byID {
		out = append(out, *ct)
	}
	slices.SortFunc(out, func(a, b model.Contact) int {
		return strings.Compare(a.ID, b.ID)
	})
	return out, nil
}

// GroupParticipants returns normalized participants of the given group JID.
func (c *Client) GroupParticipants(ctx context.Context, groupID string) ([]model.Contact, error) {
	groupJID, err := types.ParseJID(groupID)
	if err != nil {
		return nil, fmt.Errorf("parse group jid: %w", err)
	}
	groupJID = groupJID.ToNonAD()
	if groupJID.Server != types.GroupServer || groupJID.User == "" {
		return nil, fmt.Errorf("invalid group jid %q", groupID)
	}

	c.mu.Lock()
	cli := c.wa
	c.mu.Unlock()
	if cli == nil || cli.Store == nil || cli.Store.ID == nil || cli.Store.Deleted {
		return nil, fmt.Errorf("group participants: client not paired")
	}

	info, err := cli.GetGroupInfo(ctx, groupJID)
	if err != nil {
		return nil, fmt.Errorf("get group info: %w", err)
	}

	allContacts, _ := cli.Store.Contacts.GetAllContacts(ctx)

	out := make([]model.Contact, 0, len(info.Participants))
	seen := make(map[string]struct{}, len(info.Participants))

	for _, p := range info.Participants {
		pn := p.PhoneNumber.ToNonAD()
		lid := p.LID.ToNonAD()
		jid := p.JID.ToNonAD()

		if pn.IsEmpty() && isPNServer(jid.Server) {
			pn = jid
		}
		if lid.IsEmpty() && isLIDServer(jid.Server) {
			lid = jid
		}

		primary, alt := pn, lid
		if primary.IsEmpty() {
			primary, alt = lid, pn
		}
		if primary.IsEmpty() {
			primary = jid
		}

		canonical, lidStr := normalizeJID(ctx, primary, alt, c.waLIDLookup, c.lids)
		if canonical == "" {
			continue
		}
		if _, dup := seen[canonical]; dup {
			continue
		}
		seen[canonical] = struct{}{}

		var phone string
		var canonicalPNJID types.JID
		if parsed, err := types.ParseJID(canonical); err == nil && isPNServer(parsed.Server) {
			canonicalPNJID = parsed.ToNonAD()
			phone = canonicalPNJID.User
			if lidStr == "" && cli.Store.LIDs != nil {
				if l, err := cli.Store.LIDs.GetLIDForPN(ctx, canonicalPNJID); err == nil && !l.IsEmpty() {
					lidJID := canonicalLID(l)
					if !lidJID.IsEmpty() {
						lidStr = lidJID.String()
						if c.lids != nil {
							_ = c.lids.PutLIDMapping(ctx, lidStr, canonical)
						}
					}
				}
			}
		}

		var ci types.ContactInfo
		if !pn.IsEmpty() {
			if found, ok := allContacts[pn]; ok {
				ci = found
			}
		}
		if !ci.Found && !canonicalPNJID.IsEmpty() {
			if found, ok := allContacts[canonicalPNJID]; ok {
				ci = found
			}
		}
		if !ci.Found && !lid.IsEmpty() {
			if found, ok := allContacts[lid]; ok {
				ci = found
			}
		}
		if !ci.Found && !jid.IsEmpty() {
			if found, ok := allContacts[jid]; ok {
				ci = found
			}
		}

		fallback := p.DisplayName
		if fallback == "" {
			fallback = phone
		}
		if fallback == "" {
			fallback = canonical
		}

		out = append(out, model.Contact{
			ID:       canonical,
			LID:      lidStr,
			Name:     bestContactName(ci, fallback),
			PushName: ci.PushName,
			Phone:    phone,
			IsGroup:  false,
		})
	}

	slices.SortFunc(out, func(a, b model.Contact) int {
		return strings.Compare(a.ID, b.ID)
	})
	return out, nil
}

func (c *Client) cacheGroupParticipantLIDs(ctx context.Context, participants []types.GroupParticipant) {
	if c.lids == nil {
		return
	}
	for _, p := range participants {
		pn := p.PhoneNumber.ToNonAD()
		lid := p.LID.ToNonAD()
		if !pn.IsEmpty() && isPNServer(pn.Server) && !lid.IsEmpty() && isLIDServer(lid.Server) {
			lidJID := canonicalLID(lid)
			if !lidJID.IsEmpty() {
				_ = c.lids.PutLIDMapping(ctx, lidJID.String(), canonicalPN(pn))
			}
		}
	}
}

// joinedGroups returns the joined groups, served from a 5 minute cache that is
// refreshed on expiry or after JoinedGroup/GroupInfo events. Contact and
// PushName events never trigger a network fetch.
func (c *Client) joinedGroups(ctx context.Context, cli *whatsmeow.Client) []model.Contact {
	now := c.now()
	if cached, ok := c.groups.get(now); ok {
		return cached
	}
	if !cli.IsConnected() || !cli.IsLoggedIn() {
		cached, _ := c.groups.stale()
		return cached
	}
	groups, err := cli.GetJoinedGroups(ctx)
	if err != nil {
		c.log.Warn("failed to fetch joined groups", "error", err)
		cached, _ := c.groups.stale()
		return cached
	}
	out := make([]model.Contact, 0, len(groups))
	for _, g := range groups {
		if g == nil || g.JID.IsEmpty() {
			continue
		}
		gid := g.JID.ToNonAD().String()
		name := g.Name
		if name == "" {
			name = gid
		}
		out = append(out, model.Contact{ID: gid, Name: name, IsGroup: true})
		c.cacheGroupParticipantLIDs(ctx, g.Participants)
	}
	c.groups.set(out, now)
	return out
}

func (c *Client) syncOnConnect(ctx context.Context) {
	if c.cfg.Handlers.OnContactsChanged != nil {
		c.cfg.Handlers.OnContactsChanged()
	}
}
