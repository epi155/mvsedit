package mvsedit.edit;

import org.junit.jupiter.api.Test;

import java.security.GeneralSecurityException;
import java.security.KeyPair;

import static org.junit.jupiter.api.Assertions.*;

public class ClipCryptoTest {
  @Test public void publicKeyRoundTrip() throws Exception {
    KeyPair kp = ClipCrypto.generateKeyPair();
    String b64 = ClipCrypto.encodePublic(kp.getPublic());
    assertNotNull(ClipCrypto.decodePublic(b64));
    assertEquals(b64, ClipCrypto.encodePublic(ClipCrypto.decodePublic(b64)));
  }

  @Test public void wrapAndUnwrapReturnTheContentKey() throws Exception {
    KeyPair owner = ClipCrypto.generateKeyPair();
    byte[] content = ClipCrypto.newContentKey();
    ClipCrypto.Wrapped w = ClipCrypto.wrap(content, owner.getPublic());
    assertArrayEquals(content,
        ClipCrypto.unwrap(w.ephemeralPublicB64, w.iv, w.key, owner.getPrivate()));
  }

  @Test public void anotherPrivateKeyCannotUnwrap() throws Exception {
    KeyPair owner = ClipCrypto.generateKeyPair();
    KeyPair other = ClipCrypto.generateKeyPair();
    ClipCrypto.Wrapped w = ClipCrypto.wrap(ClipCrypto.newContentKey(), owner.getPublic());
    assertThrows(GeneralSecurityException.class,
        () -> ClipCrypto.unwrap(w.ephemeralPublicB64, w.iv, w.key, other.getPrivate()));
  }

  @Test public void bodyRoundTripAndAadBinding() throws Exception {
    byte[] key = ClipCrypto.newContentKey();
    byte[] iv = ClipCrypto.random(12);
    byte[] aad = "header".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    byte[] plain = "one\ntwo\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    byte[] cipher = ClipCrypto.body(true, key, iv, aad, plain);
    assertArrayEquals(plain, ClipCrypto.body(false, key, iv, aad, cipher));
    byte[] otherAad = "other".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    assertThrows(GeneralSecurityException.class,
        () -> ClipCrypto.body(false, key, iv, otherAad, cipher));
  }
}
