// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account.friend;

import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceStatus;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

/// A row in the friend list.
///
/// @param profileId the player's profile UUID
/// @param name the player's display name
/// @param status the relationship or pending request direction
/// @param presenceStatus the player's presence, if available
/// @param lastUpdated the time of the last presence update, if available
@NotNullByDefault
public record FriendListItem(UUID profileId, String name, FriendStatus status, @Nullable PresenceStatus presenceStatus, @Nullable Instant lastUpdated) {
}
