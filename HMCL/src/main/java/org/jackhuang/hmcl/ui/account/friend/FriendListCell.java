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
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceItem;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceStatus;
import org.jackhuang.hmcl.game.TexturesLoader;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.ListPaneBase.ItemCell;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.account.friend.FriendListPage.Row;
import org.jackhuang.hmcl.ui.construct.Tag;
import org.jackhuang.hmcl.ui.construct.TwoLineListItem;
import org.jackhuang.hmcl.util.i18n.I18n;

import java.util.Locale;
import java.util.function.Consumer;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

public final class FriendListCell extends ItemCell<Row> {
    private final Account account;
    private final Canvas avatar = new Canvas(32, 32);
    private final PauseTransition avatarDelay = new PauseTransition(Duration.millis(120));
    private final TwoLineListItem twoLineListItem = new TwoLineListItem();

    private final JFXButton copyButton;
    private final JFXButton deleteButton;
    private final JFXButton acceptButton;
    private final JFXButton rejectButton;
    private final JFXButton revokeButton;
    private final HBox actions = new HBox();

    FriendListCell(ListView<Row> listView, Account account, FriendListPage friendListPage) {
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

        copyButton = rowAction(SVG.CONTENT_COPY, i18n("account.copy_uuid"),
                item -> FXUtils.copyText(item.friend().profileId().toString(), i18n("account.friend.uuid.copied")));
        deleteButton = updateAction(SVG.PERSON_OFF, "account.friend.delete", friendListPage, FriendUpdateType.REMOVE);
        acceptButton = updateAction(SVG.PERSON_CHECK, "account.friend.accept", friendListPage, FriendUpdateType.ADD);
        rejectButton = updateAction(SVG.PERSON_CANCEL, "account.friend.reject", friendListPage, FriendUpdateType.REMOVE);
        revokeButton = updateAction(SVG.PERSON_CANCEL, "account.friend.revoke", friendListPage, FriendUpdateType.REMOVE);

        actions.setAlignment(Pos.CENTER_RIGHT);
        actions.setSpacing(4);

        root.setRight(actions);

        setContent(root);
    }

    @Override
    protected void updateListItem(Row item) {
        avatarDelay.stop();
        avatarDelay.setOnFinished(null);
        TexturesLoader.unbindAvatar(avatar);

        if (item == null) return;

        var uuid = item.friend().profileId();

        if (TexturesLoader.getCachedAvatarSkin(account, uuid).isPresent()) {
            TexturesLoader.bindAvatar(avatar, account, uuid);
        } else {
            TexturesLoader.drawAvatar(avatar, TexturesLoader.getDefaultSkin(uuid).image());
            avatarDelay.setOnFinished(event -> TexturesLoader.bindAvatar(avatar, account, uuid));
            avatarDelay.playFromStart();
        }

        twoLineListItem.setTitle(item.friend().name());

        twoLineListItem.getTags().clear();
        switch (item.relationship()) {
            case FRIEND -> {
                PresenceItem presence = item.presence();
                PresenceStatus state = presence == null ? null : presence.status();
                String status = state == null ? i18n("account.friend.presence_status.unknown")
                        : i18n("account.friend.presence_status." + state.name().toLowerCase(Locale.ROOT));
                twoLineListItem.setSubtitle(presence == null || presence.lastUpdated() == null ? status
                        : status + " · " + i18n("account.friend.presence_status.last_updated", I18n.formatDateTime(presence.lastUpdated())));
                actions.getChildren().setAll(deleteButton, copyButton);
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

    private JFXButton rowAction(SVG icon, String label, Consumer<Row> action) {
        JFXButton button = FXUtils.newToggleButton4(icon);
        button.setAccessibleText(label);
        FXUtils.installFastTooltip(button, label);
        button.setOnAction(event -> {
            Row item = getItem();
            if (item != null) action.accept(item);
        });
        return button;
    }

    private JFXButton updateAction(SVG icon, String key, FriendListPage page, FriendUpdateType type) {
        JFXButton button = rowAction(icon, i18n(key),
                item -> page.confirmUpdateFriend(item, type, i18n(key + ".confirm"), i18n(key + ".failed")));
        button.disableProperty().bind(page.updatingFriendProperty());
        return button;
    }
}
