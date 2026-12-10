// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account.friend;

import com.jfoenix.controls.JFXButton;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.ListView;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendUpdateType;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceStatus;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftAccount;
import org.jackhuang.hmcl.auth.yggdrasil.CompleteGameProfile;
import org.jackhuang.hmcl.auth.yggdrasil.TextureType;
import org.jackhuang.hmcl.auth.yggdrasil.YggdrasilAccount;
import org.jackhuang.hmcl.auth.yggdrasil.YggdrasilService;
import org.jackhuang.hmcl.game.TexturesLoader;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.ListPaneBase.ItemCell;
import org.jackhuang.hmcl.ui.construct.TwoLineListItem;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Renders a friend or pending request with its avatar, status, and available actions.
@NotNullByDefault
public final class FriendListCell extends ItemCell<FriendListItem> {
    /// The account whose authentication service supplies the avatars.
    private final Account account;
    /// The canvas displaying the current player's avatar.
    private final Canvas avatar = new Canvas(32, 32);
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
    /// Avatars already loaded by this cell, keyed by profile UUID.
    private final Map<UUID, Image> cache = new HashMap<>();

    /// Creates a cell that delegates friend updates to the list page.
    public FriendListCell(ListView<FriendListItem> listView, Account account, FriendListPage friendListPage) {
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

        copyButton.setOnAction(event -> FXUtils.copyText(getItem().profileId().toString()));
        FXUtils.installFastTooltip(copyButton, i18n("account.copy_uuid"));

        deleteButton.setOnAction(event -> friendListPage.confirmUpdateFriend(getItem(), FriendUpdateType.REMOVE, i18n("account.friend.delete.confirm"), i18n("account.friend.delete.failed")));
        FXUtils.installFastTooltip(deleteButton, i18n("account.friend.delete"));

        acceptButton.setOnAction(event -> friendListPage.confirmUpdateFriend(getItem(), FriendUpdateType.ADD, i18n("account.friend.accept.confirm"), i18n("account.friend.accept.failed")));
        FXUtils.installFastTooltip(acceptButton, i18n("account.friend.accept"));

        rejectButton.setOnAction(event -> friendListPage.confirmUpdateFriend(getItem(), FriendUpdateType.REMOVE, i18n("account.friend.reject.confirm"), i18n("account.friend.reject.failed")));
        FXUtils.installFastTooltip(rejectButton, i18n("account.friend.reject"));

        revokeButton.setOnAction(event -> friendListPage.confirmUpdateFriend(getItem(), FriendUpdateType.REMOVE, i18n("account.friend.revoke.confirm"), i18n("account.friend.revoke.failed")));
        FXUtils.installFastTooltip(revokeButton, i18n("account.friend.revoke"));

        actions.setAlignment(Pos.CENTER_RIGHT);

        root.setRight(actions);

        setContent(root);
    }

    /// Updates the avatar, presence label, and actions when the cell is reused.
    @Override
    protected void updateListItem(@Nullable FriendListItem item) {
        TexturesLoader.unbindAvatar(avatar);

        if (item == null) return;

        var uuid = item.profileId();

        @Nullable Image cachedAvatar = cache.get(uuid);
        if (cachedAvatar != null) {
            TexturesLoader.drawAvatar(avatar, cachedAvatar);
        } else {
            Task.supplyAsync(() -> {
                CompleteGameProfile profile;

                if (account instanceof YggdrasilAccount yggdrasilAccount) {
                    profile = yggdrasilAccount.getYggdrasilService().getCompleteGameProfile(uuid).orElseThrow();
                } else if (account instanceof MicrosoftAccount microsoftAccount) {
                    profile = microsoftAccount.getService().getCompleteGameProfile(uuid).orElseThrow();
                } else {
                    return TexturesLoader.getDefaultSkin(uuid);
                }

                var texture = YggdrasilService.getTextures(profile).map(it -> it.get(TextureType.SKIN)).orElseThrow();
                return TexturesLoader.loadTexture(texture);
            }).whenComplete(Schedulers.javafx(), (result, exception) -> {
                // The cell may have been reused while the avatar was loading.
                @Nullable FriendListItem currentItem = getItem();
                if (currentItem == null || !currentItem.profileId().equals(uuid)) {
                    return;
                }

                if (exception == null) {
                    cache.put(uuid, result.image());
                    TexturesLoader.drawAvatar(avatar, result.image());
                    return;
                } else LOG.warning("Failed to load skin", exception);

                var skin = TexturesLoader.getDefaultSkin(uuid);
                cache.put(uuid, skin.image());
                TexturesLoader.drawAvatar(avatar, skin.image());
            }).start();
        }

        twoLineListItem.setTitle(item.name());

        var statusText = i18n("account.friend.presence_status." + (item.presenceStatus() == null ? PresenceStatus.OFFLINE : item.presenceStatus()).name().toLowerCase(Locale.ROOT));

        if (item.lastUpdated() != null)
            twoLineListItem.setSubtitle(i18n("account.friend.presence_status.last_updated", I18n.formatDateTime(item.lastUpdated())) + " / " + statusText);
        else
            twoLineListItem.setSubtitle(statusText);

        twoLineListItem.getTags().clear();
        if (item.status() != FriendStatus.NORMAL) {
            twoLineListItem.addTag(i18n("account.friend." + item.status().name().toLowerCase(Locale.ROOT)));
        }

        actions.getChildren().setAll(copyButton);

        if (item.status() == FriendStatus.NORMAL) {
            actions.getChildren().addAll(deleteButton);
        } else if (item.status() == FriendStatus.INCOMING) {
            actions.getChildren().addAll(acceptButton, rejectButton);
        } else if (item.status() == FriendStatus.OUTGOING) {
            actions.getChildren().addAll(revokeButton);
        }
    }
}
