package mvsedit.edit;

import java.security.KeyPair;
import java.security.PrivateKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Contesto di clipboard per i test: chiavi reali (EC P-256) e chiavi pubbliche
 * dei peer note, cosi' i file prodotti sono cifrati come nell'applicazione.
 */
final class ClipTestContext implements ClipStore.ClipContext {
  final String host;
  final String id;
  final List<String> live = new ArrayList<>();
  private final KeyPair keys;
  private final Map<String, String> pub = new HashMap<>();

  ClipTestContext(String host, String id) {
    this.host = host;
    this.id = id;
    this.live.add(id);
    try {
      keys = ClipCrypto.generateKeyPair();
      pub.put(id, ClipCrypto.encodePublic(keys.getPublic()));
    } catch (java.security.GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Rende nota la chiave pubblica del peer senza considerarlo vivo. */
  ClipTestContext known(ClipTestContext peer) {
    pub.put(peer.id, peer.publicKeyB64(peer.id));
    return this;
  }

  /** Rende noto e vivo il peer. */
  ClipTestContext peer(ClipTestContext other) {
    known(other);
    if (!live.contains(other.id)) live.add(other.id);
    return this;
  }

  @Override public String host() { return host; }
  @Override public String instanceId() { return id; }
  @Override public List<String> liveInstanceIds() { return new ArrayList<>(live); }
  @Override public String publicKeyB64(String instanceId) { return pub.get(instanceId); }
  @Override public PrivateKey privateKey() { return keys.getPrivate(); }
}
