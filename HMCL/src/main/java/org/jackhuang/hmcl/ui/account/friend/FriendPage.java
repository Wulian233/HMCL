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
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.construct.RequiredValidator;
import org.jackhuang.hmcl.ui.construct.UserNameValidator;
import org.jackhuang.hmcl.ui.decorator.DecoratorPage;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.io.ResponseCodeException;

import java.util.Locale;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

public final class FriendPage extends BorderPane implements DecoratorPage {
    private final FriendListPage friendListPage;

    private final ReadOnlyObjectWrapper<State> state;

    public FriendPage(Account account, FriendControl control) {
        state = new ReadOnlyObjectWrapper<>(State.fromTitle(i18n("account.friend") + " - " + account.getProfileName()));
        friendListPage = new FriendListPage(account, control, this::onAddFriend);
        setCenter(friendListPage);
    }

    private void onAddFriend() {
        Controllers.prompt(i18n("account.friend.add.prompt"), (name, resultHandler) -> {
            friendListPage.updateFriend(name, null, FriendUpdateType.ADD, e -> {
                if (e == null) {
                    resultHandler.resolve();
                    Controllers.showToast(i18n("account.friend.add.sent", name));
                } else {
                    resultHandler.reject(addFriendError(e));
                }
            });
        }, null, new RequiredValidator(), new UserNameValidator());
    }

    private static String addFriendError(Exception error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ResponseCodeException response && response.getData() != null) {
                try {
                    MicrosoftService.MinecraftErrorResponse details = JsonUtils.fromJson(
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
                }
            }
        }
        return Accounts.localizeErrorMessage(error);
    }

    @Override
    public ReadOnlyObjectProperty<State> stateProperty() {
        return state.getReadOnlyProperty();
    }
}
