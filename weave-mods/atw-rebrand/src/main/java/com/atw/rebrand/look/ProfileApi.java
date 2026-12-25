package com.atw.rebrand.look;

import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The calls the launcher and minecraft.net make for skins and capes. Blocks; never call it from
 * the game's own thread. Nothing here logs, retries a change or follows a redirect.
 */
public final class ProfileApi {
    private static final URI LIVE = URI.create("https://api.minecraftservices.com");
    private static final String PICTURES = "textures.minecraft.net";
    private static final int MOST_BYTES = 2 << 20, LEAST_WAIT = 30, USUAL_WAIT = 60, MOST_WAIT = 900;

    private final URI base;
    private final long seconds;
    private HttpClient client;

    private ProfileApi(URI base, long seconds) { this.base = base; this.seconds = seconds; }

    public static ProfileApi live() { return new ProfileApi(LIVE, 20); }

    /** For tests: only a server on this computer, and {@link #isTest} makes callers use a made-up token. */
    public static ProfileApi test(String address, long seconds) {
        URI uri = URI.create(address);
        if (!"http".equals(uri.getScheme()) || !"127.0.0.1".equals(uri.getHost()) || uri.getUserInfo() != null) throw new IllegalArgumentException("Only http://127.0.0.1 can stand in for Minecraft");
        return new ProfileApi(URI.create("http://127.0.0.1:" + uri.getPort()), seconds);
    }

    public boolean isTest() { return base != LIVE; }

    // ---- Routes ----

    Profile profile(Account account) throws LookException {
        Profile profile = Profile.parse(call(account, "GET", "/minecraft/profile", null, null, Problem.SERVICE));
        if (profile == null) throw new LookException(Problem.SERVICE);
        return profile;
    }

    Profile upload(Account account, SkinImage skin) throws LookException {
        String boundary = "atw" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (skin.slim ? "slim" : "classic")
                + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        body.writeBytes(skin.png);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return changed(account, call(account, "POST", "/minecraft/profile/skins", "multipart/form-data; boundary=" + boundary, BodyPublishers.ofByteArray(body.toByteArray()), Problem.PICTURE));
    }

    Profile resetSkin(Account account) throws LookException {
        return changed(account, call(account, "DELETE", "/minecraft/profile/skins/active", null, null, Problem.SERVICE));
    }

    /** Proves to our own service who this is. The token goes to Mojang, as with everything here, and the service sees only the certificate. */
    public Certificate certificate(Account account) throws LookException {
        if (isTest()) account = new Account(account.id, "made-up-token-for-the-fake-server");
        return Certificate.parse(account.id, call(account, "POST", "/player/certificates", "application/json", BodyPublishers.noBody(), Problem.SERVICE));
    }

    /** The account must own the cape; nothing can add one. */
    Profile wearCape(Account account, String cape) throws LookException {
        JsonObject body = new JsonObject();
        body.addProperty("capeId", cape);
        return changed(account, call(account, "PUT", "/minecraft/profile/capes/active", "application/json", BodyPublishers.ofString(body.toString()), Problem.CAPE));
    }

    Profile hideCape(Account account) throws LookException {
        return changed(account, call(account, "DELETE", "/minecraft/profile/capes/active", null, null, Problem.SERVICE));
    }

    /** Older notes say a change answers with nothing; then the profile is asked for once. Null if that fails: the change itself worked. */
    private Profile changed(Account account, String answer) {
        Profile profile = Profile.parse(answer);
        if (profile == null) try { profile = profile(account); } catch (LookException later) { }
        return profile;
    }

    /** Pictures are public. They come from Minecraft's picture server only, and never see the token. */
    byte[] picture(String address) throws LookException {
        try {
            URI from = URI.create(address);
            boolean ours = isTest() ? "127.0.0.1".equals(from.getHost()) && from.getPort() == base.getPort() : PICTURES.equals(from.getHost());
            if (!ours) throw new LookException(Problem.SERVICE);
            URI safe = isTest() ? base.resolve(from.getRawPath()) : URI.create("https://" + PICTURES + from.getRawPath());
            HttpResponse<byte[]> answer = send(HttpRequest.newBuilder(safe).GET());
            if (answer.statusCode() != 200) throw new LookException(Problem.SERVICE, answer.statusCode(), 0);
            return answer.body();
        } catch (IllegalArgumentException | NullPointerException unusable) {
            throw new LookException(Problem.SERVICE);
        }
    }

    // ---- Sending ----

    private String call(Account account, String method, String path, String type, BodyPublisher body, Problem refused) throws LookException {
        if (!account.signedIn()) throw new LookException(Problem.SIGNED_OUT);
        HttpRequest.Builder request;
        try {
            request = HttpRequest.newBuilder(base.resolve(path)).method(method, body == null ? BodyPublishers.noBody() : body)
                    .header("Accept", "application/json").header("Authorization", "Bearer " + account.token);
        } catch (IllegalArgumentException named) {
            // Java's own message would quote the header.
            throw new LookException(Problem.SIGNED_OUT);
        }
        if (type != null) request.header("Content-Type", type);
        HttpResponse<byte[]> answer = send(request);
        int status = answer.statusCode();
        if (status / 100 == 2) return new String(answer.body(), StandardCharsets.UTF_8);
        if (status == 401) throw new LookException(Problem.EXPIRED, status, 0);
        if (status == 403) throw new LookException(Problem.FORBIDDEN, status, 0);
        if (status == 404 && method.equals("GET")) throw new LookException(Problem.NO_PROFILE, status, 0);
        if (status == 429) throw new LookException(Problem.RATE_LIMITED, status, wait(answer.headers().firstValue("Retry-After").orElse("")));
        throw new LookException(status == 400 || status == 413 || status == 415 ? refused : Problem.SERVICE, status, 0);
    }

    /** Accounts that keep asking after a 429 have been suspended, so half a minute is the least. */
    static int wait(String retryAfter) {
        try { return Math.max(LEAST_WAIT, Math.min(MOST_WAIT, Integer.parseInt(retryAfter.trim()))); }
        catch (NumberFormatException absentOrDate) { return USUAL_WAIT; }
    }

    private HttpResponse<byte[]> send(HttpRequest.Builder request) throws LookException {
        CompletableFuture<HttpResponse<byte[]>> answer = null;
        try {
            if (client == null) client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(Math.min(10, seconds))).build();
            answer = client.sendAsync(request.build(), head -> {
                if (head.headers().firstValueAsLong("Content-Length").orElse(0) > MOST_BYTES) throw new IllegalStateException("too large");
                return BodyHandlers.ofByteArray().apply(head);
            });
            return answer.get(seconds, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException | RuntimeException failed) {
            if (answer != null) answer.cancel(true);
            boolean network = failed instanceof TimeoutException || failed.getCause() instanceof IOException;
            throw new LookException(network ? Problem.OFFLINE : Problem.SERVICE);
        } catch (InterruptedException stopped) {
            answer.cancel(true);
            Thread.currentThread().interrupt();
            throw new LookException(Problem.OFFLINE);
        }
    }
}
