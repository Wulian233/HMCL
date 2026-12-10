// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account.friend;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendUpdateType;
import org.jackhuang.hmcl.auth.Account.FriendControl;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftService;
import org.jackhuang.hmcl.setting.Accounts;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.animation.TransitionPane;
import org.jackhuang.hmcl.ui.construct.AdvancedListBox;
import org.jackhuang.hmcl.ui.construct.RequiredValidator;
import org.jackhuang.hmcl.ui.construct.TabController;
import org.jackhuang.hmcl.ui.construct.TabItem;
import org.jackhuang.hmcl.ui.construct.UserNameValidator;
import org.jackhuang.hmcl.ui.decorator.DecoratorAnimatedPage;
import org.jackhuang.hmcl.ui.decorator.DecoratorPage;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.io.ResponseCodeException;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Provides navigation for the friend list and the add-friend prompt.
@NotNullByDefault
public final class FriendPage extends DecoratorAnimatedPage implements DecoratorPage {
    /// The account whose friends are managed by this page.
    private final Account account;
    /// The service used to read and update friendships.
    private final FriendControl control;

    /// The tab that lazily creates the friend list.
    private final TabItem<FriendListPage> friendListPage;

    /// The decorator state, initialized on first access.
    private @Nullable ReadOnlyObjectWrapper<State> state;

    /// Creates the sidebar and opens the friend list tab.
    public FriendPage(Account account, FriendControl control) {
        this.account = account;
        this.control = control;

        TransitionPane transitionPane = new TransitionPane();
        friendListPage = new TabItem<>(() -> new FriendListPage(account, control, this::onAddFriend));
        TabController tabs = new TabController(transitionPane, friendListPage);
        tabs.selectTab(friendListPage);

        getSidebar().addNavigationDrawerTab(tabs, friendListPage, i18n("account.friend"), SVG.GROUP);
        setSidebarBottom(new AdvancedListBox().addNavigationDrawerItem(i18n("account.friend.add"), SVG.PERSON_ADD, this::onAddFriend));
        setContent(transitionPane);
    }

    /// Prompts for a username and sends a friend request through the account's service.
    private void onAddFriend() {
        Controllers.prompt(i18n("account.friend.add"), (name, resultHandler) -> {
            Task.supplyAsync(() -> control.updateFriend(name, null, FriendUpdateType.ADD)).whenComplete(Schedulers.javafx(), (result, e) -> {
                if (e == null) {
                    resultHandler.resolve();

                    friendListPage.getNode().setData(result, null);
                } else {
                    LOG.warning("Failed to add friend", e);
                    if (e.getCause() instanceof ResponseCodeException cause && cause.getData() != null) {
                        @Nullable MicrosoftService.MinecraftErrorResponse errResponse = JsonUtils.fromJson(cause.getData(), MicrosoftService.MinecraftErrorResponse.class);
                        if (errResponse != null && errResponse.details != null && errResponse.details.status != null) {
                            resultHandler.reject(i18n("account.failed." + errResponse.details.status.toLowerCase(Locale.ROOT)));
                        } else resultHandler.reject(Accounts.localizeErrorMessage(e));
                    } else resultHandler.reject(Accounts.localizeErrorMessage(e));
                }
            }).start();
        }, null, new RequiredValidator(), new UserNameValidator());
    }

    /// Returns the lazily initialized title state for this account's friend page.
    @Override
    public ReadOnlyObjectProperty<State> stateProperty() {
        if (state == null)
            state = new ReadOnlyObjectWrapper<>(State.fromTitle(i18n("account.friend") + " - " + account.getProfileName()));
        return state;
    }
}
