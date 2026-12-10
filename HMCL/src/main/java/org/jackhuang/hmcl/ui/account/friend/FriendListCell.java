// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account.friend;

import com.jfoenix.controls.JFXButton;
import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.ListView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.util.Duration;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendUpdateType;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceStatus;
import org.jackhuang.hmcl.game.TexturesLoader;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.ListPaneBase.ItemCell;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.construct.Tag;
import org.jackhuang.hmcl.ui.construct.TwoLineListItem;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Renders a friend or pending request with its avatar, status, and available actions.
@NotNullByDefault
public final class FriendListCell extends ItemCell<FriendListItem> {
    /// The account whose profile service supplies friend avatars.
    private final Account account;
    /// The canvas displaying the current player's avatar.
    private final Canvas avatar = new Canvas(32, 32);
    /// Waits briefly before fetching avatars for cells that may scroll out of view.
    private final PauseTransition avatarDelay = new PauseTransition(Duration.millis(120));
    /// The player name, presence, and request status.
    private final TwoLineListItem twoLineListItem = new TwoLineListItem();

    /// Copies the player's profile UUID.
    private final JFXButton copyButton = FXUtils.newToggleButton4(SVG.CONTENT_COPY);
    /// Opens the confirmation to remove a friend.
    private final JFXButton deleteButton = FXUtils.newToggleButton4(SVG.PERSON_OFF);
    /// Opens the confirmation to accept a request.
    private final JFXButton acceptButton = FXUtils.newToggleButton4(SVG.PERSON_CHECK);
    /// Opens the confirmation to reject a request.
    private final JFXButton rejectButton = FXUtils.newToggleButton4(SVG.PERSON_CANCEL);
    /// Opens the confirmation to revoke a request.
    private final JFXButton revokeButton = FXUtils.newToggleButton4(SVG.PERSON_CANCEL);
    /// Displays the actions available for the current entry.
    private final HBox actions = new HBox();

    /// Creates a cell that delegates friend updates to the list page.
    FriendListCell(ListView<FriendListItem> listView, Account account, FriendListPage friendListPage) {
        super(listView);

        this.account = account;

        BorderPane root = new BorderPane();
        root.setPadding(new Insets(8, 8, 8, 8));

        HBox center = new HBox();
        center.setMouseTransparent(true);
        center.setPrefWidth(Region.USE_PREF_SIZE);
        center.setSpacing(8);
        center.setAlignment(Pos.CENTER_LEFT);

        center.getChildren().setAll(avatar, twoLineListItem);
        root.setCenter(center);

        copyButton.setOnAction(event -> FXUtils.copyText(getItem().profileId().toString(), i18n("account.friend.uuid.copied")));
        describeAction(copyButton, i18n("account.copy_uuid"));

        deleteButton.setOnAction(event -> friendListPage.confirmUpdateFriend(getItem(), FriendUpdateType.REMOVE, i18n("account.friend.delete.confirm"), i18n("account.friend.delete.failed")));
        describeAction(deleteButton, i18n("account.friend.delete"));

        acceptButton.setOnAction(event -> friendListPage.confirmUpdateFriend(getItem(), FriendUpdateType.ADD, i18n("account.friend.accept.confirm"), i18n("account.friend.accept.failed")));
        describeAction(acceptButton, i18n("account.friend.accept"));

        rejectButton.setOnAction(event -> friendListPage.confirmUpdateFriend(getItem(), FriendUpdateType.REMOVE, i18n("account.friend.reject.confirm"), i18n("account.friend.reject.failed")));
        describeAction(rejectButton, i18n("account.friend.reject"));

        revokeButton.setOnAction(event -> friendListPage.confirmUpdateFriend(getItem(), FriendUpdateType.REMOVE, i18n("account.friend.revoke.confirm"), i18n("account.friend.revoke.failed")));
        describeAction(revokeButton, i18n("account.friend.revoke"));

        actions.setAlignment(Pos.CENTER_RIGHT);
        actions.setSpacing(4);

        root.setRight(actions);

        setContent(root);
    }

    /// Updates the avatar, presence label, and actions when the cell is reused.
    @Override
    protected void updateListItem(@Nullable FriendListItem item) {
        avatarDelay.stop();
        avatarDelay.setOnFinished(null);
        TexturesLoader.unbindAvatar(avatar);

        if (item == null) return;

        var uuid = item.profileId();

        TexturesLoader.drawAvatar(avatar, TexturesLoader.getDefaultSkin(uuid).image());
        avatarDelay.setOnFinished(event -> TexturesLoader.bindAvatar(avatar, account, uuid));
        avatarDelay.playFromStart();

        twoLineListItem.setTitle(item.name());

        twoLineListItem.getTags().clear();
        switch (item.status()) {
            case NORMAL -> {
                @Nullable PresenceStatus presence = item.presenceStatus();
                String status = presence == null ? i18n("account.friend.presence_status.unknown")
                        : i18n("account.friend.presence_status." + presence.name().toLowerCase(Locale.ROOT));
                twoLineListItem.setSubtitle(item.lastUpdated() == null ? status
                        : status + " · " + i18n("account.friend.presence_status.last_updated", I18n.formatDateTime(item.lastUpdated())));
                actions.getChildren().setAll(copyButton, deleteButton);
            }
            case INCOMING -> {
                twoLineListItem.setSubtitle(null);
                twoLineListItem.addTag(i18n("account.friend.incoming"), Tag.Type.WARNING);
                actions.getChildren().setAll(acceptButton, rejectButton, copyButton);
            }
            case OUTGOING -> {
                twoLineListItem.setSubtitle(null);
                twoLineListItem.addTag(i18n("account.friend.outgoing"));
                actions.getChildren().setAll(revokeButton, copyButton);
            }
        }
    }

    /// Gives an icon button the same description for tooltips and assistive technology.
    private static void describeAction(JFXButton button, String label) {
        button.setAccessibleText(label);
        FXUtils.installFastTooltip(button, label);
    }
}
