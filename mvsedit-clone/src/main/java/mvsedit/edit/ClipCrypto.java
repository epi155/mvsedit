package mvsedit.edit;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * Crittografia delle clipboard di sessione.
 *
 * <p>Ogni istanza ha una coppia di chiavi EC P-256 (effimera, mai scritta su
 * disco: la privata resta in memoria). Il corpo di una clipboard e' cifrato con
 * AES-128-GCM e una chiave di contenuto casuale. La chiave di contenuto viene
 * avvolta per ogni istanza destinataria con ECDH-ES: si genera una coppia
 * effimera, si deriva un segreto condiviso con la chiave pubblica del
 * destinatario, si calcola SHA-256 e si usa la prima meta' come chiave
 * AES-128-GCM per avvolgere la chiave di contenuto. La chiave pubblica
 * effimera e la chiave avvolta finiscono nell'header della clipboard; la
 * privata del destinatario basta a disfare il tutto. Nessun testo in chiaro
 * viene scritto su disco.
 *
 * <p>Classe pura e headless-testabile; le eccezioni di crittografia sono
 * tradotte in {@link GeneralSecurityException} e gestite da {@link ClipStore}.
 */
public final class ClipCrypto {
  /** Curva delle chiavi di istanza. */
  public static final String CURVE = "secp256r1";
  private static final int AES_KEY_BYTES = 16;
  private static final int GCM_IV_BYTES = 12;
  private static final int GCM_TAG_BITS = 128;
  private static final byte[] WRAP_AAD = "mvsedit-clip-key-v1".getBytes(java.nio.charset.StandardCharsets.UTF_8);
  private static final SecureRandom RANDOM = new SecureRandom();

  private ClipCrypto() {}

  /** Genera una coppia EC P-256. */
  public static KeyPair generateKeyPair() throws GeneralSecurityException {
    KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
    kpg.initialize(new ECGenParameterSpec(CURVE), RANDOM);
    return kpg.generateKeyPair();
  }

  /** Chiave pubblica in X.509, Base64 (una riga senza spazi). */
  public static String encodePublic(PublicKey key) throws GeneralSecurityException {
    if (key == null) throw new GeneralSecurityException("Missing public key");
    return Base64.getEncoder().encodeToString(key.getEncoded());
  }

  /** Rilegge una chiave pubblica X.509 Base64. */
  public static PublicKey decodePublic(String b64) throws GeneralSecurityException {
    if (b64 == null || b64.isBlank()) throw new GeneralSecurityException("Missing public key");
    byte[] der = Base64.getDecoder().decode(b64.trim());
    return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
  }

  /** Byte casuali (IV, chiavi). */
  public static byte[] random(int n) {
    byte[] b = new byte[n];
    RANDOM.nextBytes(b);
    return b;
  }

  /** Chiave di contenuto casuale (AES-128). */
  public static byte[] newContentKey() { return random(AES_KEY_BYTES); }

  /** Chiave avvolta per un destinatario. */
  public static final class Wrapped {
    public byte[] ephemeralPublic;
    public byte[] iv;
    public byte[] key;
    /** Chiave pubblica effimera in X.509 Base64. */
    public String ephemeralPublicB64;
  }

  /** Avvolge {@code contentKey} per {@code recipient} (ECDH-ES + AES-GCM). */
  public static Wrapped wrap(byte[] contentKey, PublicKey recipient) throws GeneralSecurityException {
    KeyPair eph = generateKeyPair();
    byte[] shared = ecdh(eph.getPrivate(), recipient);
    byte[] wrapKey = deriveWrapKey(shared);
    byte[] iv = random(GCM_IV_BYTES);
    Wrapped w = new Wrapped();
    w.ephemeralPublic = eph.getPublic().getEncoded();
    w.ephemeralPublicB64 = encodePublic(eph.getPublic());
    w.iv = iv;
    w.key = aes(true, wrapKey, iv, WRAP_AAD, contentKey);
    return w;
  }

  /** Disfa l'avvolgimento con la privata del destinatario. */
  public static byte[] unwrap(String ephemeralPublicB64, byte[] iv, byte[] wrapped,
      PrivateKey own) throws GeneralSecurityException {
    PublicKey eph = decodePublic(ephemeralPublicB64);
    byte[] shared = ecdh(own, eph);
    byte[] wrapKey = deriveWrapKey(shared);
    return aes(false, wrapKey, iv, WRAP_AAD, wrapped);
  }

  /** Cifra/decifra il corpo (AES-128-GCM, AAD = header). */
  public static byte[] body(boolean encrypt, byte[] contentKey, byte[] iv, byte[] aad, byte[] data)
      throws GeneralSecurityException {
    return aes(encrypt, contentKey, iv, aad, data);
  }

  private static byte[] ecdh(PrivateKey priv, PublicKey pub) throws GeneralSecurityException {
    KeyAgreement ka = KeyAgreement.getInstance("ECDH");
    ka.init(priv);
    ka.doPhase(pub, true);
    return ka.generateSecret();
  }

  private static byte[] deriveWrapKey(byte[] shared) throws GeneralSecurityException {
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    md.update("mvsedit-clip-wrap-v1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    md.update(shared);
    return Arrays.copyOf(md.digest(), AES_KEY_BYTES);
  }

  private static byte[] aes(boolean encrypt, byte[] key, byte[] iv, byte[] aad, byte[] data)
      throws GeneralSecurityException {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(encrypt ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE,
        new SecretKeySpec(key, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
    if (aad != null && aad.length > 0) c.updateAAD(aad);
    return c.doFinal(data);
  }
}
