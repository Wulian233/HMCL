// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account.friend;

import com.jfoenix.controls.JFXButton;
import com.jfoenix.controls.JFXComboBox;
import com.jfoenix.controls.JFXTextField;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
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
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.ListPaneBase;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.util.io.ResponseCodeException;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

public final class FriendListPage extends ListPaneBase<FriendListPage.Row> {
    private final Account account;
    private final FriendControl control;
    private final ObservableList<Row> rows = FXCollections.observableArrayList();
    private final FilteredList<Row> visibleRows = new FilteredList<>(rows);
    private final JFXTextField search = new JFXTextField();
    private final JFXComboBox<Category> category = new JFXComboBox<>();
    private final JFXButton refreshButton = createToolbarButton(i18n("button.refresh"), SVG.REFRESH, this::refresh);
    private final JFXButton addButton;
    private final ReadOnlyBooleanWrapper updatingFriend = new ReadOnlyBooleanWrapper();
    private final ReadOnlyBooleanWrapper unsupported = new ReadOnlyBooleanWrapper();
    private FriendResponse currentFriends;
    private PresenceResponse lastPresence;

    public FriendListPage(Account account, FriendControl control, Runnable onAddFriend) {
        this.account = account;
        this.control = control;

        getListView().setItems(visibleRows);
        getListView().setAccessibleText(i18n("account.friend"));

        search.setPromptText(i18n("account.friend.search"));
        search.setAccessibleText(i18n("account.friend.search"));
        search.setPrefColumnCount(14);
        HBox.setHgrow(search, Priority.ALWAYS);
        HBox.setMargin(search, new Insets(0, 5, 0, 5));

        StackPane categoryPane = new StackPane(category);
        categoryPane.setPrefWidth(120);
        category.prefWidthProperty().bind(categoryPane.widthProperty());
        category.getStyleClass().add("fit-width");
        category.setAccessibleText(i18n("account.friend.filter"));
        category.setItems(FXCollections.observableArrayList(Category.values()));
        category.setConverter(FXUtils.stringConverter(Category::label));
        category.getSelectionModel().selectFirst();
        category.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, value) -> applyFilter());
        Label categoryLabel = new Label(i18n("addon.category"));
        categoryLabel.setLabelFor(category);
        HBox.setMargin(categoryLabel, new Insets(0, 5, 0, 5));
        search.textProperty().addListener((observable, oldValue, value) -> applyFilter());

        addButton = createToolbarButton(i18n("account.friend.add"), SVG.ADD, onAddFriend);
        addButton.disableProperty().bind(updatingFriend.or(unsupported));
        setToolbarButtons(List.of(refreshButton, addButton, categoryLabel, categoryPane, search));
        refresh();
    }

    public void refresh() {
        if (refreshButton.isDisable()) return;

        FriendResponse beforeRefresh = currentFriends;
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
                    unsupported.set(true);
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

            unsupported.set(false);
            if (currentFriends == beforeRefresh) {
                setData(friends);
                if (friends.equals(beforeRefresh)) getListView().refresh();
            }
            Task.supplyAsync(Schedulers.io(), () -> control.getPresence(PresenceStatus.ONLINE)).whenComplete(Schedulers.javafx(), (presence, presenceError) -> {
                refreshButton.setDisable(false);
                if (presenceError == null) {
                    lastPresence = presence;
                    FriendResponse latest = currentFriends;
                    if (latest != null) renderRows(latest);
                } else {
                    LOG.debug("Could not refresh friend presence: " + presenceError.getMessage());
                }
            }).start();
        }).start();
    }

    @Override
    protected ItemCell<Row> createItemCell(ListView<Row> listView) {
        return new FriendListCell(listView, account, this);
    }

    void confirmUpdateFriend(Row item, FriendUpdateType updateType, String text, String failedText) {
        Controllers.confirm(String.format(text, item.friend().name()), i18n("message.question"),
                () -> updateFriend(null, item.friend().profileId(), updateType, error -> {
                    if (error != null) Controllers.dialog(failedText, null, MessageDialogPane.MessageType.ERROR);
                }), null);
    }

    ReadOnlyBooleanProperty updatingFriendProperty() {
        return updatingFriend.getReadOnlyProperty();
    }

    void updateFriend(String name, UUID id, FriendUpdateType updateType,
                      Consumer<Exception> onComplete) {
        if (updatingFriend.get()) return;

        updatingFriend.set(true);
        Task.supplyAsync(Schedulers.io(), () -> control.updateFriend(name, id, updateType))
                .whenComplete(Schedulers.javafx(), (result, error) -> {
                    updatingFriend.set(false);
                    if (error == null) {
                        setData(result);
                    } else {
                        LOG.warning("Failed to update friend: " + error.getMessage());
                    }
                    onComplete.accept(error);
                }).start();
    }

    private void setData(FriendResponse friends) {
        currentFriends = friends;
        renderRows(friends);
    }

    private void renderRows(FriendResponse friends) {
        PresenceResponse presence = lastPresence;
        Map<UUID, PresenceItem> presenceMap = new HashMap<>();
        if (presence != null && presence.presence() != null) {
            for (PresenceItem item : presence.presence()) {
                presenceMap.put(item.profileId(), item);
            }
        }

        List<Row> updatedRows = new ArrayList<>();
        if (!friends.empty()) {
            @Unmodifiable List<Map.Entry<List<FriendItem>, Relationship>> sources = List.of(
                    Map.entry(friends.incomingRequests(), Relationship.INCOMING),
                    Map.entry(friends.outgoingRequests(), Relationship.OUTGOING),
                    Map.entry(friends.friends(), Relationship.FRIEND)
            );
            for (var entry : sources) {
                for (FriendItem friend : entry.getKey()) {
                    updatedRows.add(new Row(friend, entry.getValue(), presenceMap.get(friend.profileId())));
                }
            }
        }
        if (!rows.equals(updatedRows)) {
            rows.setAll(updatedRows);
        }
        updateEmptyState();
    }

    private void applyFilter() {
        String query = Objects.toString(search.getText(), "").strip().toLowerCase(Locale.ROOT);
        Category selection = Objects.requireNonNullElse(category.getValue(), Category.ALL);
        visibleRows.setPredicate(item -> {
            boolean matchesCategory = switch (selection) {
                case FRIENDS -> item.relationship() == Relationship.FRIEND;
                case REQUESTS -> item.relationship() != Relationship.FRIEND;
                case ALL -> true;
            };
            return matchesCategory && (query.isEmpty() || item.friend().name().toLowerCase(Locale.ROOT).contains(query)
                    || item.friend().profileId().toString().contains(query));
        });
        updateEmptyState();
    }

    private void updateEmptyState() {
        if (currentFriends == null) return;

        if (rows.isEmpty()) {
            setOnFailedAction(e -> addButton.fire());
            setFailedReason(i18n("account.friend.empty"));
        } else if (visibleRows.isEmpty()) {
            setOnFailedAction(e -> {
                search.clear();
                category.getSelectionModel().selectFirst();
            });
            setFailedReason(i18n("account.friend.no_matches"));
        } else {
            setOnFailedAction(null);
            setFailedReason(null);
        }
    }

    record Row(FriendItem friend, Relationship relationship, PresenceItem presence) {
    }

    enum Relationship {
        FRIEND,
        INCOMING,
        OUTGOING
    }

    private enum Category {
        ALL,
        FRIENDS,
        REQUESTS;

        String label() {
            return switch (this) {
                case ALL -> i18n("account.friend.filter.all");
                case FRIENDS -> i18n("account.friend.filter.friends");
                case REQUESTS -> i18n("account.friend.filter.requests");
            };
        }
    }
}
