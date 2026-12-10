// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account.friend;

import org.jetbrains.annotations.NotNullByDefault;

/// The relationship represented by a friend list row.
@NotNullByDefault
public enum FriendStatus {
    /// An established friendship.
    NORMAL,
    /// A request received from another player.
    INCOMING,
    /// A request sent to another player.
    OUTGOING
}
