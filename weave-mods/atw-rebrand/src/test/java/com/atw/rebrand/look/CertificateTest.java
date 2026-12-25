package com.atw.rebrand.look;

import static org.junit.jupiter.api.Assertions.*;

import java.security.*;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class CertificateTest {
    @Test void readsMojangsAnswerAndSignsWithTheKeyInIt() throws Exception {
        KeyPairGenerator maker = KeyPairGenerator.getInstance("RSA");
        maker.initialize(2048);
        KeyPair pair = maker.generateKeyPair();
        String lines = "\\n", body = "{\"keyPair\":{\"privateKey\":\"-----BEGIN RSA PRIVATE KEY-----" + lines + folded(pair.getPrivate()) + "-----END RSA PRIVATE KEY-----" + lines
                + "\",\"publicKey\":\"-----BEGIN RSA PUBLIC KEY-----" + lines + folded(pair.getPublic()) + "-----END RSA PUBLIC KEY-----" + lines + "\"},\"publicKeySignature\":\"b2xk\",\"publicKeySignatureV2\":\"bmV3\",\"expiresAt\":\"2026-12-30T00:11:32.174783069Z\"}";
        Certificate mine = Certificate.parse("abc", body);
        assertEquals(1798589492174L, mine.until);
        assertEquals("bmV3", mine.sig);
        assertEquals(Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()), mine.key);
        Signature check = Signature.getInstance("SHA256withRSA");
        check.initVerify(pair.getPublic());
        check.update("words".getBytes());
        assertTrue(check.verify(Base64.getDecoder().decode(mine.sign("words"))));
        assertThrows(LookException.class, () -> Certificate.parse("abc", "{}"));
        assertEquals("Certificate", mine.toString());
    }

    private static String folded(Key key) { return Base64.getMimeEncoder(76, new byte[] {'\n'}).encodeToString(key.getEncoded()).replace("\n", "\\n") + "\\n"; }
}
