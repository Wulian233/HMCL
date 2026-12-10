// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth.authlibinjector;

import org.glavo.url.WebURL;
import org.glavo.uuid.UUIDs;
import org.jackhuang.hmcl.auth.yggdrasil.YggdrasilProvider;

import java.util.UUID;

/// Builds authentication and Minecraft services endpoints for an authlib-injector server.
public record AuthlibInjectorProvider(String apiRoot) implements YggdrasilProvider {

    /// Returns the authentication endpoint.
    @Override
    public WebURL getAuthenticationURL() {
        return WebURL.parse(apiRoot + "authserver/authenticate");
    }

    /// Returns the token refresh endpoint.
    @Override
    public WebURL getRefreshmentURL() {
        return WebURL.parse(apiRoot + "authserver/refresh");
    }

    /// Returns the token validation endpoint.
    @Override
    public WebURL getValidationURL() {
        return WebURL.parse(apiRoot + "authserver/validate");
    }

    /// Returns the token invalidation endpoint.
    @Override
    public WebURL getInvalidationURL() {
        return WebURL.parse(apiRoot + "authserver/invalidate");
    }

    @Override
    public WebURL getSkinUploadURL(UUID uuid) throws UnsupportedOperationException {
        return WebURL.parse(apiRoot + "api/user/profile/" + UUIDs.toCompactString(uuid) + "/skin");
    }

    /// Returns the endpoint for the supplied profile UUID.
    @Override
    public WebURL getProfilePropertiesURL(UUID uuid) {
        return WebURL.parse(apiRoot + "sessionserver/session/minecraft/profile/" + UUIDs.toCompactString(uuid));
    }

    /// Returns the friendship endpoint.
    @Override
    public WebURL getFriendsURL() {
        return WebURL.parse(apiRoot + "minecraftservices/friends");
    }

    /// Returns the presence endpoint.
    @Override
    public WebURL getPresenceURL() {
        return WebURL.parse(apiRoot + "minecraftservices/presence");
    }
}
