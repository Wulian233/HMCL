// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account.friend;

import com.jfoenix.controls.JFXButton;
import com.jfoenix.controls.JFXSpinner;
import javafx.scene.control.ListView;
import javafx.scene.layout.StackPane;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendItem;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendResponse;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendUpdateType;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceItem;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceResponse;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceStatus;
import org.jackhuang.hmcl.auth.Account.FriendControl;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.ListPaneBase;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.construct.DialogCloseEvent;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.util.StringUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.jackhuang.hmcl.util.Pair.pair;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Lists friends and pending requests for one account.
@NotNullByDefault
public final class FriendListPage extends ListPaneBase<FriendListItem> {
    /// The account whose profiles are used to load avatars.
    private final Account account;
    /// The service for reading and updating the account's friendships.
    private final FriendControl control;
    /// Opens the add-friend prompt from the empty list.
    private final Runnable onAddFriend;

    /// Creates the list and starts loading friends and their presence.
    public FriendListPage(Account account, FriendControl control, Runnable onAddFriend) {
        this.account = account;
        this.control = control;
        this.onAddFriend = onAddFriend;

        setToolbarButtons(List.of(createToolbarButton(i18n("button.refresh"), SVG.REFRESH, this::refresh)));
        refresh();
    }

    /// Fetches the latest friends and presence in the background.
    public void refresh() {
        setLoading(true);
        setFailedReason(null);
        setOnFailedAction(e -> refresh());

        Task.supplyAsync(control::getFriendList)
                .thenApplyAsync(result -> pair(result, control.getPresence(PresenceStatus.ONLINE)))
                .whenComplete(Schedulers.javafx(), (result, exception) -> {
                    setLoading(false);

                    if (exception != null) {
                        LOG.warning("Failed to get friend list" + exception);
                        setFailedReason(i18n("account.friend.failed"));
                    } else {
                        var friends = result.key();
                        var presence = result.value();

                        LOG.info("Received friend list" + friends);
                        LOG.info("Received presences" + presence);

                        setData(friends, presence);
                    }
                }).start();
    }

    /// Creates a reusable cell for a friend or pending request.
    @Override
    protected ItemCell<FriendListItem> createItemCell(ListView<FriendListItem> listView) {
        return new FriendListCell(listView, account, this);
    }

    /// Prompts for confirmation, then updates the relationship and refreshes the displayed list.
    public void confirmUpdateFriend(FriendListItem item, FriendUpdateType updateType, String text, String failedText) {
        JFXButton btnOk = new JFXButton(i18n("button.ok"));

        StackPane stackPane = new StackPane();

        var spinner = new JFXSpinner();
        spinner.getStyleClass().add("small-spinner");

        btnOk.setOnAction(action -> {
            stackPane.getChildren().setAll(spinner);

            Task.supplyAsync(() -> control.updateFriend(null, item.profileId(), updateType)).whenComplete(Schedulers.javafx(), (result, exception) -> {
                if (exception != null) {
                    LOG.warning("Failed to update friend", exception);
                    stackPane.fireEvent(new DialogCloseEvent());
                    Controllers.dialog(failedText + "\n" + StringUtils.getStackTrace(exception), null, MessageDialogPane.MessageType.ERROR);
                    return;
                }

                setData(result, null);
                stackPane.fireEvent(new DialogCloseEvent());
            }).start();
        });

        btnOk.getStyleClass().add("dialog-accept");
        stackPane.getChildren().setAll(btnOk);

        var dialog = new MessageDialogPane.Builder(String.format(text, item.name()), i18n("message.question"), MessageDialogPane.MessageType.QUESTION)
                .addAction(stackPane)
                .addCancel(null)
                .build();

        Controllers.dialog(dialog);
    }

    /// The last presence response, reused when a relationship update returns only the friend list.
    private @Nullable PresenceResponse lastPresence;

    /// Replaces the displayed rows and uses the previous presence response when no new one is supplied.
    public void setData(FriendResponse friends, @Nullable PresenceResponse nullablePresence) {
        if (nullablePresence != null) lastPresence = nullablePresence;

        @Nullable PresenceResponse presence = lastPresence;

        getItems().clear();

        if (friends.empty()) {
            setFailedReason(i18n("account.friend.empty"));
            setOnFailedAction(event -> onAddFriend.run());
            return;
        }

        setFailedReason(null);
        Map<UUID, PresenceItem> presenceMap = presence == null || presence.presence() == null
                ? Map.of()
                : presence.presence().stream()
                .collect(Collectors.toMap(PresenceItem::profileId, Function.identity()));

        @Unmodifiable List<Map.Entry<List<FriendItem>, FriendStatus>> sources = List.of(
                Map.entry(friends.incomingRequests(), FriendStatus.INCOMING),
                Map.entry(friends.friends(), FriendStatus.NORMAL),
                Map.entry(friends.outgoingRequests(), FriendStatus.OUTGOING)
        );

        sources.forEach(entry ->
                getItems().addAll(entry.getKey().stream()
                        .map(friend -> {
                            @Nullable PresenceItem p = presenceMap.get(friend.profileId());
                            return new FriendListItem(
                                    friend.profileId(),
                                    friend.name(),
                                    entry.getValue(),
                                    p != null ? p.status() : null,
                                    p != null ? p.lastUpdated() : null
                            );
                        })
                        .toList())
        );
    }
}
