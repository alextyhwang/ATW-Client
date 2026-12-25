package com.atw.rebrand.look;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;

/** A key of the player's, signed by Mojang for some hours. It shows who somebody is without the token; Minecraft signs chat with one like it. Never saved. */
public final class Certificate {
    public final String id, key, sig;
    public final long until;
    private final PrivateKey secret;

    private Certificate(String id, long until, String key, String sig, PrivateKey secret) {
        this.id = id;
        this.until = until;
        this.key = key;
        this.sig = sig;
        this.secret = secret;
    }

    static Certificate parse(String id, String answer) throws LookException {
        try {
            JsonObject all = new JsonParser().parse(answer).getAsJsonObject(), pair = all.getAsJsonObject("keyPair");
            PrivateKey secret = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getMimeDecoder().decode(inside(pair, "privateKey"))));
            return new Certificate(id, Instant.parse(all.get("expiresAt").getAsString()).toEpochMilli(), Base64.getEncoder().encodeToString(Base64.getMimeDecoder().decode(inside(pair, "publicKey"))),
                    all.get("publicKeySignatureV2").getAsString(), secret);
        } catch (RuntimeException | GeneralSecurityException unusual) {
            throw new LookException(Problem.SERVICE);
        }
    }

    private static String inside(JsonObject pair, String name) { return pair.get(name).getAsString().replaceAll("-----[A-Z ]+-----", ""); }

    public String sign(String words) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(secret);
        signature.update(words.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signature.sign());
    }

    @Override public String toString() { return "Certificate"; }
}
