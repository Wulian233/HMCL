// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth.yggdrasil;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.glavo.url.WebURL;
import org.glavo.uuid.UUIDs;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendResponse;
import org.jackhuang.hmcl.auth.Account.FriendControl.FriendUpdateType;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceResponse;
import org.jackhuang.hmcl.auth.Account.FriendControl.PresenceStatus;
import org.jackhuang.hmcl.auth.AuthenticationException;
import org.jackhuang.hmcl.auth.ServerDisconnectException;
import org.jackhuang.hmcl.auth.ServerResponseMalformedException;
import org.jackhuang.hmcl.util.Base64Utils;
import org.jackhuang.hmcl.util.CacheRepository;
import org.jackhuang.hmcl.util.DigestUtils;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.function.ExceptionalFunction;
import org.jackhuang.hmcl.util.gson.InstantTypeAdapter;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.gson.UUIDTypeAdapter;
import org.jackhuang.hmcl.util.gson.ValidationTypeAdapterFactory;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.io.HttpMultipartRequest;
import org.jackhuang.hmcl.util.io.HttpRequest;
import org.jackhuang.hmcl.util.io.NetworkUtils;
import org.jackhuang.hmcl.util.io.ResponseCodeException;
import org.jackhuang.hmcl.util.javafx.ObservableOptionalCache;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Collections.unmodifiableList;
import static org.jackhuang.hmcl.util.Lang.mapOf;
import static org.jackhuang.hmcl.util.Lang.threadPool;
import static org.jackhuang.hmcl.util.Pair.pair;
import static org.jackhuang.hmcl.util.gson.JsonUtils.fromJson;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

public class YggdrasilService {

    private static final ThreadPoolExecutor POOL = threadPool("YggdrasilProfileProperties", true, 2, 10, TimeUnit.SECONDS);

    private final YggdrasilProvider provider;
    private final ObservableOptionalCache<UUID, CompleteGameProfile, AuthenticationException> profileRepository;

    /// Creates a Yggdrasil service with a shared cache for its player's profiles.
    public YggdrasilService(YggdrasilProvider provider) {
        this.provider = provider;
        this.profileRepository = createProfileRepository(provider::getProfilePropertiesURL, this::getCompleteGameProfile, POOL, provider.toString());
    }

    /// Restores public profiles from HMCL's cache directory before refreshing them in the background.
    /// A provider returning HTTP 429 pauses remote lookups for one minute without dropping restored profiles.
    public static ObservableOptionalCache<UUID, CompleteGameProfile, AuthenticationException> createProfileRepository(
            ExceptionalFunction<UUID, WebURL, AuthenticationException> profileUrl,
            ExceptionalFunction<UUID, Optional<CompleteGameProfile>, AuthenticationException> fetch, Executor executor, String provider) {
        AtomicLong retryAt = new AtomicLong(System.nanoTime());
        return new ObservableOptionalCache<>(uuid -> {
            if (retryAt.get() - System.nanoTime() > 0) {
                // A failed load leaves the key uncached so it can be retried after the pause.
                throw new CancellationException("Profile lookups paused after HTTP 429");
            }
            try {
                Optional<CompleteGameProfile> profile = fetch.apply(uuid);
                saveCachedProfile(profileUrl, uuid, profile);
                return profile;
            } catch (AuthenticationException e) {
                if (e.getCause() instanceof ResponseCodeException response && response.getResponseCode() == 429) {
                    long now = System.nanoTime();
                    if (retryAt.getAndSet(now + TimeUnit.MINUTES.toNanos(1)) - now <= 0) {
                        LOG.warning("Profile lookups to " + provider + " were rate-limited; pausing for one minute.");
                    }
                    throw new CancellationException("Profile lookups paused after HTTP 429");
                }
                throw e;
            }
        }, (uuid, error) -> {
            if (!(error instanceof CancellationException)) {
                LOG.warning("Failed to fetch properties of " + uuid + " from " + provider + ": " + error.getMessage());
            }
        }, executor, uuid -> readCachedProfile(profileUrl, uuid));
    }

    /// Locates a persisted public profile by endpoint and UUID in the configured cache directory.
    private static @Nullable Path profileCacheFile(WebURL url) {
        @Nullable Path cache = CacheRepository.getInstance().getCacheDirectory();
        if (cache == null) return null;

        String key = DigestUtils.digestToString("SHA-256", url.toString().getBytes(UTF_8));
        return cache.resolve("profiles").resolve(key.substring(0, 2)).resolve(key + ".json");
    }

    /// Reads a saved profile if its file exists and contains the requested player.
    private static Optional<CompleteGameProfile> readCachedProfile(
            ExceptionalFunction<UUID, WebURL, AuthenticationException> profileUrl, UUID uuid) {
        try {
            @Nullable Path file = profileCacheFile(profileUrl.apply(uuid));
            if (file != null && Files.isRegularFile(file)) {
                @Nullable CompleteGameProfile profile = JsonUtils.fromJsonFile(file, CompleteGameProfile.class);
                if (profile != null && uuid.equals(profile.getId())) return Optional.of(profile);
            }
        } catch (AuthenticationException | IOException | JsonParseException e) {
            LOG.debug("Unable to read cached profile " + uuid + ": " + e.getMessage());
        }
        return Optional.empty();
    }

    /// Saves a successful public profile lookup without making cache failures affect avatar loading.
    private static void saveCachedProfile(ExceptionalFunction<UUID, WebURL, AuthenticationException> profileUrl,
                                          UUID uuid, Optional<CompleteGameProfile> profile) {
        try {
            @Nullable Path file = profileCacheFile(profileUrl.apply(uuid));
            if (file == null) return;
            if (profile.isPresent()) {
                FileUtils.saveSafely(file, JsonUtils.GSON.toJson(profile.get()));
            } else {
                Files.deleteIfExists(file);
            }
        } catch (AuthenticationException | IOException | JsonParseException e) {
            LOG.debug("Unable to save cached profile " + uuid + ": " + e.getMessage());
        }
    }

    public ObservableOptionalCache<UUID, CompleteGameProfile, AuthenticationException> getProfileRepository() {
        return profileRepository;
    }

    public YggdrasilSession authenticate(String username, String password, String clientToken) throws AuthenticationException {
        Objects.requireNonNull(username);
        Objects.requireNonNull(password);
        Objects.requireNonNull(clientToken);

        Map<String, Object> request = new HashMap<>();
        request.put("agent", mapOf(
                pair("name", "Minecraft"),
                pair("version", 1)
        ));
        request.put("username", username);
        request.put("password", password);
        request.put("clientToken", clientToken);
        request.put("requestUser", true);

        return handleAuthenticationResponse(request(provider.getAuthenticationURL(), request), clientToken);
    }

    private static Map<String, Object> createRequestWithCredentials(String accessToken, String clientToken) {
        Map<String, Object> request = new HashMap<>();
        request.put("accessToken", accessToken);
        request.put("clientToken", clientToken);
        return request;
    }

    public YggdrasilSession refresh(String accessToken, String clientToken, GameProfile characterToSelect) throws AuthenticationException {
        Objects.requireNonNull(accessToken);
        Objects.requireNonNull(clientToken);

        Map<String, Object> request = createRequestWithCredentials(accessToken, clientToken);
        request.put("requestUser", true);

        if (characterToSelect != null) {
            request.put("selectedProfile", mapOf(
                    pair("id", UUIDs.toCompactString(characterToSelect.getId())),
                    pair("name", characterToSelect.getName())));
        }

        YggdrasilSession response = handleAuthenticationResponse(request(provider.getRefreshmentURL(), request), clientToken);

        if (characterToSelect != null) {
            if (response.selectedProfile() == null ||
                    !response.selectedProfile().getId().equals(characterToSelect.getId())) {
                throw new ServerResponseMalformedException("Failed to select character");
            }
        }

        return response;
    }

    public boolean validate(String accessToken) throws AuthenticationException {
        return validate(accessToken, null);
    }

    public boolean validate(String accessToken, String clientToken) throws AuthenticationException {
        Objects.requireNonNull(accessToken);

        try {
            requireEmpty(request(provider.getValidationURL(), createRequestWithCredentials(accessToken, clientToken)));
            return true;
        } catch (RemoteAuthenticationException e) {
            if ("ForbiddenOperationException".equals(e.getRemoteName())) {
                return false;
            }
            throw e;
        }
    }

    public void invalidate(String accessToken) throws AuthenticationException {
        invalidate(accessToken, null);
    }

    public void invalidate(String accessToken, String clientToken) throws AuthenticationException {
        Objects.requireNonNull(accessToken);

        requireEmpty(request(provider.getInvalidationURL(), createRequestWithCredentials(accessToken, clientToken)));
    }

    public void uploadSkin(UUID uuid, String accessToken, boolean isSlim, Path file) throws AuthenticationException, UnsupportedOperationException {
        try {
            HttpURLConnection con = NetworkUtils.createHttpConnection(provider.getSkinUploadURL(uuid));
            con.setRequestMethod("PUT");
            con.setRequestProperty("Authorization", "Bearer " + accessToken);
            con.setDoOutput(true);
            try (HttpMultipartRequest request = new HttpMultipartRequest(con)) {
                request.param("model", isSlim ? "slim" : "");
                try (InputStream fis = Files.newInputStream(file)) {
                    request.file("file", FileUtils.getName(file), "image/" + FileUtils.getExtension(file), fis);
                }
            }
            requireEmpty(NetworkUtils.readFullyAsString(con));
        } catch (IOException e) {
            throw new AuthenticationException(e);
        }
    }

    /// Fetches a profile with its texture properties and preserves HTTP errors in the exception cause.
    public Optional<CompleteGameProfile> getCompleteGameProfile(UUID uuid) throws AuthenticationException {
        Objects.requireNonNull(uuid);

        try {
            String response = HttpRequest.GET(provider.getProfilePropertiesURL(uuid).toString()).getString();
            return Optional.ofNullable(fromJson(response, CompleteGameProfile.class));
        } catch (ResponseCodeException e) {
            if (e.getResponseCode() == 404) {
                return Optional.empty();
            }
            throw new ServerDisconnectException(e);
        } catch (IOException e) {
            throw new ServerDisconnectException(e);
        }
    }

    public static Optional<Map<TextureType, Texture>> getTextures(CompleteGameProfile profile) throws ServerResponseMalformedException {
        Objects.requireNonNull(profile);

        String encodedTextures = profile.getProperties().get("textures");

        if (encodedTextures != null) {
            byte[] decodedBinary;
            try {
                decodedBinary = Base64Utils.decode(encodedTextures);
            } catch (IllegalArgumentException e) {
                throw new ServerResponseMalformedException(e);
            }
            TextureResponse texturePayload = fromJson(new String(decodedBinary, UTF_8), TextureResponse.class);
            if (texturePayload != null) {
                return Optional.ofNullable(texturePayload.textures);
            } else return Optional.empty();
        } else {
            return Optional.empty();
        }
    }

    private static YggdrasilSession handleAuthenticationResponse(String responseText, String clientToken) throws AuthenticationException {
        AuthenticationResponse response = fromJson(responseText, AuthenticationResponse.class);
        handleErrorMessage(response);

        if (!clientToken.equals(response.clientToken))
            throw new AuthenticationException("Client token changed from " + clientToken + " to " + response.clientToken);

        return new YggdrasilSession(
                response.clientToken,
                response.accessToken,
                response.selectedProfile,
                response.availableProfiles == null ? null : unmodifiableList(response.availableProfiles),
                response.user == null ? null : response.user.properties());
    }

    private static void requireEmpty(String response) throws AuthenticationException {
        if (StringUtils.isBlank(response))
            return;

        handleErrorMessage(fromJson(response, ErrorResponse.class));
    }

    private static void handleErrorMessage(ErrorResponse response) throws AuthenticationException {
        if (!StringUtils.isBlank(response.error)) {
            throw new RemoteAuthenticationException(response.error, response.errorMessage, response.cause);
        }
    }

    /// Fetches the friend list from the configured provider.
    public FriendResponse getFriendList(String accessToken) throws IOException {
        var url = provider.getFriendsURL().toString();

        return HttpRequest.GET(url)
                .authorization("Bearer", accessToken)
                .accept("application/json")
                .getJson(FriendResponse.class);
    }

    /// Sends a friendship update to the configured provider.
    public FriendResponse updateFriend(String accessToken, @Nullable String name, @Nullable UUID uuid, FriendUpdateType updateType) throws IOException {
        var url = provider.getFriendsURL().toString();

        return HttpRequest.PUT(url)
                .json(mapOf(
                        pair("name", name),
                        pair("profileId", uuid == null ? null : uuid.toString()),
                        pair("updateType", updateType.name())))
                .authorization("Bearer", accessToken)
                .accept("application/json")
                .getJson(FriendResponse.class);
    }

    /// Publishes presence and fetches friends' presence from the configured provider.
    public PresenceResponse getPresence(String accessToken, @NotNull PresenceStatus status) throws IOException {
        var url = provider.getPresenceURL().toString();

        return HttpRequest.POST(url)
                .json(mapOf(pair("status", status.name())))
                .authorization("Bearer", accessToken)
                .accept("application/json")
                .getJson(PresenceResponse.class);
    }

    /// Performs a GET when the payload is null, or posts the payload as JSON otherwise.
    private static String request(WebURL url, @Nullable Object payload) throws AuthenticationException {
        try {
            if (payload == null)
                return NetworkUtils.doGet(url);
            else
                return NetworkUtils.doPost(url, payload instanceof String ? (String) payload : GSON.toJson(payload), "application/json");
        } catch (IOException e) {
            throw new ServerDisconnectException(e);
        }
    }

    private final static class TextureResponse {
        public Map<TextureType, Texture> textures;
    }

    private final static class AuthenticationResponse extends ErrorResponse {
        public String accessToken;
        public String clientToken;
        public GameProfile selectedProfile;
        public List<GameProfile> availableProfiles;
        public User user;
    }

    private static class ErrorResponse {
        public String error;
        public String errorMessage;
        public String cause;
    }

    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapterFactory(ValidationTypeAdapterFactory.INSTANCE)
            .registerTypeAdapter(UUID.class, UUIDTypeAdapter.INSTANCE)
            .registerTypeAdapter(Instant.class, InstantTypeAdapter.INSTANCE)
            .create();

    public static final String PURCHASE_URL = "https://www.xbox.com/games/store/minecraft-java-bedrock-edition-for-pc/9nxp44l49shj";
}
