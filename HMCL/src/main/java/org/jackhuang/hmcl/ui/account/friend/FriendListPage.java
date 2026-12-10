// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account.friend;

import com.jfoenix.controls.JFXButton;
import com.jfoenix.controls.JFXSpinner;
import com.jfoenix.controls.JFXTextField;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.Account.FriendControl;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendItem;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendResponse;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendUpdateType;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceItem;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceResponse;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceStatus;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.ListPaneBase;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.construct.DialogCloseEvent;
import org.jackhuang.hmcl.ui.construct.LineSelectButton;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.util.io.ResponseCodeException;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Lists friends and pending requests for one account.
@NotNullByDefault
public final class FriendListPage extends ListPaneBase<FriendListItem> {
    /// The account whose profile service supplies friend avatars.
    private final Account account;
    /// The service for reading and updating the account's friendships.
    private final FriendControl control;
    /// Opens the add-friend prompt from the empty list.
    private final Runnable onAddFriend;
    /// Holds the complete list while the displayed list applies local filters.
    private final ObservableList<FriendListItem> rows = FXCollections.observableArrayList();
    /// The filtered list displayed by the virtualized list view.
    private final FilteredList<FriendListItem> visibleRows = new FilteredList<>(rows);
    /// Matches names and UUIDs without sending a network request.
    private final JFXTextField search = new JFXTextField();
    /// Filters the display to all entries, friends, or pending requests.
    private final LineSelectButton<Category> category = new LineSelectButton<>();
    /// Prevents overlapping refreshes while the list and presence are fetched.
    private final JFXButton refreshButton = createToolbarButton(i18n("button.refresh"), SVG.REFRESH, this::refresh);
    /// Opens the friend request dialog when the server supports friendships.
    private final JFXButton addButton;
    /// The latest friend list returned by a refresh or mutation.
    private @Nullable FriendResponse currentFriends;
    /// The most recent successful presence response, including when a later refresh fails.
    private @Nullable PresenceResponse lastPresence;

    /// Creates the list and starts loading friends and their presence.
    public FriendListPage(Account account, FriendControl control, Runnable onAddFriend) {
        this.account = account;
        this.control = control;
        this.onAddFriend = onAddFriend;

        getListView().setItems(visibleRows);
        getListView().setAccessibleText(i18n("account.friend"));

        search.setPromptText(i18n("account.friend.search"));
        search.setAccessibleText(i18n("account.friend.search"));
        search.setPrefColumnCount(14);
        HBox.setHgrow(search, Priority.ALWAYS);
        HBox.setMargin(search, new Insets(0, 5, 0, 5));

        category.setTitle(i18n("account.friend.filter"));
        category.setAccessibleText(i18n("account.friend.filter"));
        category.setItems(Category.values());
        category.setNullSafeConverter(Category::label);
        category.setValue(Category.ALL);
        search.textProperty().addListener((observable, oldValue, value) -> applyFilter());
        category.valueProperty().addListener((observable, oldValue, value) -> applyFilter());

        addButton = createToolbarButton(i18n("account.friend.add"), SVG.ADD, onAddFriend);
        setToolbarButtons(List.of(refreshButton, addButton, search, category));
        refresh();
    }

    /// Fetches and displays friends before loading optional presence information.
    public void refresh() {
        if (refreshButton.isDisable()) return;

        @Nullable FriendResponse beforeRefresh = currentFriends;
        refreshButton.setDisable(true);
        if (beforeRefresh == null) {
            setFailedReason(null);
            setLoading(true);
        }

        Task.supplyAsync(Schedulers.io(), control::getFriendList).whenComplete(Schedulers.javafx(), (friends, error) -> {
            setLoading(false);
            if (error != null) {
                refreshButton.setDisable(false);
                if (currentFriends == null && error instanceof ResponseCodeException response && response.getResponseCode() == 404) {
                    addButton.setDisable(true);
                    setOnFailedAction(null);
                    setFailedReason(i18n("account.friend.unsupported"));
                } else if (currentFriends == null) {
                    LOG.warning("Failed to get friend list: " + error.getMessage());
                    setOnFailedAction(e -> refresh());
                    setFailedReason(i18n("account.friend.failed"));
                } else {
                    LOG.warning("Failed to refresh friend list: " + error.getMessage());
                    Controllers.showToast(i18n("account.friend.refresh.failed"));
                }
                return;
            }

            addButton.setDisable(false);
            // A friend request completed after this refresh began and already supplied a newer list.
            if (currentFriends == beforeRefresh) {
                setData(friends);
                getListView().refresh();
            }
            Task.supplyAsync(Schedulers.io(), () -> control.getPresence(PresenceStatus.ONLINE)).whenComplete(Schedulers.javafx(), (presence, presenceError) -> {
                refreshButton.setDisable(false);
                if (presenceError == null) {
                    lastPresence = presence;
                    @Nullable FriendResponse latest = currentFriends;
                    if (latest != null) renderRows(latest);
                } else {
                    LOG.debug("Could not refresh friend presence: " + presenceError.getMessage());
                }
            }).start();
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

            Task.supplyAsync(Schedulers.io(), () -> control.updateFriend(null, item.profileId(), updateType)).whenComplete(Schedulers.javafx(), (result, exception) -> {
                if (exception != null) {
                    LOG.warning("Failed to update friend: " + exception.getMessage());
                    stackPane.fireEvent(new DialogCloseEvent());
                    Controllers.dialog(failedText, null, MessageDialogPane.MessageType.ERROR);
                    return;
                }

                setData(result);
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

    /// Replaces the friend list and keeps the most recently fetched presence information.
    public void setData(FriendResponse friends) {
        currentFriends = friends;
        renderRows(friends);
    }

    /// Rebuilds the row models while preserving the selected filter and search term.
    private void renderRows(FriendResponse friends) {
        @Nullable PresenceResponse presence = lastPresence;
        Map<UUID, PresenceItem> presenceMap = new HashMap<>();
        if (presence != null && presence.presence() != null) {
            for (PresenceItem item : presence.presence()) {
                presenceMap.put(item.profileId(), item);
            }
        }

        List<FriendListItem> updatedRows = new ArrayList<>();
        if (!friends.empty()) {
            @Unmodifiable List<Map.Entry<List<FriendItem>, FriendStatus>> sources = List.of(
                    Map.entry(friends.incomingRequests(), FriendStatus.INCOMING),
                    Map.entry(friends.outgoingRequests(), FriendStatus.OUTGOING),
                    Map.entry(friends.friends(), FriendStatus.NORMAL)
            );
            for (var entry : sources) {
                for (FriendItem friend : entry.getKey()) {
                    @Nullable PresenceItem status = presenceMap.get(friend.profileId());
                    updatedRows.add(new FriendListItem(friend.profileId(), friend.name(), entry.getValue(),
                            status == null ? null : status.status(), status == null ? null : status.lastUpdated()));
                }
            }
        }
        if (!rows.equals(updatedRows)) {
            rows.setAll(updatedRows);
        }
        updateEmptyState();
    }

    /// Filters by relationship and by a case-insensitive fragment of the name or UUID.
    private void applyFilter() {
        String query = Objects.toString(search.getText(), "").strip().toLowerCase(Locale.ROOT);
        Category selection = Objects.requireNonNullElse(category.getValue(), Category.ALL);
        visibleRows.setPredicate(item -> {
            boolean matchesCategory = switch (selection) {
                case FRIENDS -> item.status() == FriendStatus.NORMAL;
                case REQUESTS -> item.status() != FriendStatus.NORMAL;
                case ALL -> true;
            };
            return matchesCategory && (query.isEmpty() || item.name().toLowerCase(Locale.ROOT).contains(query)
                    || item.profileId().toString().contains(query));
        });
        updateEmptyState();
    }

    /// Offers the action appropriate for an empty roster or a filter with no matches.
    private void updateEmptyState() {
        if (currentFriends == null) return;

        if (rows.isEmpty()) {
            setOnFailedAction(e -> onAddFriend.run());
            setFailedReason(i18n("account.friend.empty"));
        } else if (visibleRows.isEmpty()) {
            setOnFailedAction(e -> {
                search.clear();
                category.setValue(Category.ALL);
            });
            setFailedReason(i18n("account.friend.no_matches"));
        } else {
            setOnFailedAction(null);
            setFailedReason(null);
        }
    }

    /// The relationship groups offered by the filter menu.
    @NotNullByDefault
    private enum Category {
        /// Every friendship and pending request.
        ALL,
        /// Established friendships.
        FRIENDS,
        /// Incoming and outgoing requests.
        REQUESTS;

        /// Returns the translated label for the current filter option.
        String label() {
            return switch (this) {
                case ALL -> i18n("account.friend.filter.all");
                case FRIENDS -> i18n("account.friend.filter.friends");
                case REQUESTS -> i18n("account.friend.filter.requests");
            };
        }
    }
}
