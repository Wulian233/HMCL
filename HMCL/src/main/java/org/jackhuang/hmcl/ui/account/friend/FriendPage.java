// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account.friend;

import com.google.gson.JsonParseException;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.layout.BorderPane;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.Account.FriendControl;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendUpdateType;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftService;
import org.jackhuang.hmcl.setting.Accounts;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.construct.RequiredValidator;
import org.jackhuang.hmcl.ui.construct.UserNameValidator;
import org.jackhuang.hmcl.ui.decorator.DecoratorPage;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.io.ResponseCodeException;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Shows the friends and requests for one account and opens the add-friend prompt.
@NotNullByDefault
public final class FriendPage extends BorderPane implements DecoratorPage {
    /// The service used to read and update friendships.
    private final FriendControl control;

    /// The list and its search, filter, and management actions.
    private final FriendListPage friendListPage;

    /// The account-specific page title.
    private final ReadOnlyObjectWrapper<State> state;

    /// Opens the friend list with the account name in the page title.
    public FriendPage(Account account, FriendControl control) {
        this.control = control;
        state = new ReadOnlyObjectWrapper<>(State.fromTitle(i18n("account.friend") + " - " + account.getProfileName()));
        friendListPage = new FriendListPage(account, control, this::onAddFriend);
        setCenter(friendListPage);
    }

    /// Prompts for a username and sends a friend request through the account's service.
    private void onAddFriend() {
        Controllers.prompt(i18n("account.friend.add.prompt"), (name, resultHandler) -> {
            Task.supplyAsync(Schedulers.io(), () -> control.updateFriend(name, null, FriendUpdateType.ADD)).whenComplete(Schedulers.javafx(), (result, e) -> {
                if (e == null) {
                    resultHandler.resolve();

                    friendListPage.setData(result);
                    Controllers.showToast(i18n("account.friend.add.sent", name));
                } else {
                    LOG.warning("Failed to add friend: " + e.getMessage());
                    resultHandler.reject(addFriendError(e));
                }
            }).start();
        }, null, new RequiredValidator(), new UserNameValidator());
    }

    /// Uses a translated service error when the response contains a recognized status.
    private static String addFriendError(Exception error) {
        for (@Nullable Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ResponseCodeException response && response.getData() != null) {
                try {
                    @Nullable MicrosoftService.MinecraftErrorResponse details = JsonUtils.fromJson(
                            response.getData(), MicrosoftService.MinecraftErrorResponse.class);
                    if (details != null && details.details != null && details.details.status != null) {
                        return switch (details.details.status.toLowerCase(Locale.ROOT)) {
                            case "unknown_profile" -> i18n("account.failed.unknown_profile");
                            case "cannot_add_self" -> i18n("account.failed.cannot_add_self");
                            case "already_friends" -> i18n("account.failed.already_friends");
                            case "invite_rejected" -> i18n("account.failed.invite_rejected");
                            default -> Accounts.localizeErrorMessage(error);
                        };
                    }
                } catch (JsonParseException ignored) {
                    // Some authentication servers send plain text in their error responses.
                }
            }
        }
        return Accounts.localizeErrorMessage(error);
    }

    /// Returns the title state for this account's friend page.
    @Override
    public ReadOnlyObjectProperty<State> stateProperty() {
        return state.getReadOnlyProperty();
    }
}
