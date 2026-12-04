package mvsedit.edit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ClipStoreTest {
  @TempDir Path dir;

  private static final class Ctx implements ClipStore.ClipContext {
    String host = "host";
    String id = "self";
    List<String> live = new ArrayList<>(List.of("self"));
    private final java.security.KeyPair keys;
    private final java.util.Map<String, String> pubs = new java.util.HashMap<>();
    Ctx() {
      try { keys = ClipCrypto.generateKeyPair(); }
      catch (java.security.GeneralSecurityException e) { throw new IllegalStateException(e); }
      try { pubs.put(id, ClipCrypto.encodePublic(keys.getPublic())); }
      catch (java.security.GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    @Override public String host() { return host; }
    @Override public String instanceId() { return id; }
    @Override public List<String> liveInstanceIds() { return live; }
    @Override public String publicKeyB64(String instanceId) {
      String p = pubs.get(instanceId);
      if (p == null) {
        try {
          p = ClipCrypto.encodePublic(ClipCrypto.generateKeyPair().getPublic());
          pubs.put(instanceId, p);
        } catch (java.security.GeneralSecurityException e) { return null; }
      }
      return p;
    }
    @Override public java.security.PrivateKey privateKey() { return keys.getPrivate(); }
  }

  @Test public void roundTripKeepsTrailingBlankLine() throws Exception {
    ClipStore s = new ClipStore(dir);
    s.save("BUF", List.of("one", "", "three"));
    assertEquals(List.of("one", "", "three"), s.load("BUF"));
  }

  @Test public void controlBytesSurviveTheClipboard() throws Exception {
    // a fixed record is a byte string: 0x0A/0x0D are data, never line breaks
    List<String> rows = List.of("AB\nCD", "EF\rGH", "IJ\\KL", "lone\\", "N\u0000UL");
    ClipStore plain = new ClipStore(dir);
    plain.save("CTRL", rows);
    assertEquals(rows, plain.load("CTRL"));

    ClipStore encrypted = new ClipStore(dir, new Ctx());
    encrypted.save("CTRL2", rows);
    assertEquals(rows, encrypted.load("CTRL2"));
  }

  @Test public void anEncodedRowIsOnePhysicalLine() throws Exception {
    ClipStore s = new ClipStore(dir);
    s.save("CTRL", List.of("A\nB", "C\rD"));
    String raw = java.nio.file.Files.readString(dir.resolve("CTRL.clip"));
    assertTrue(raw.contains("A\\nB"), raw);
    assertTrue(raw.contains("C\\rD"), raw);
    assertEquals(List.of("A\nB", "C\rD"), s.load("CTRL"));
  }

  @Test public void rowEscapingRoundTrips() {
    assertEquals("A\\nB", ClipStore.encodeRow("A\nB"));
    assertEquals("A\\rB", ClipStore.encodeRow("A\rB"));
    assertEquals("A\\\\B", ClipStore.encodeRow("A\\B"));
    assertEquals("A\nB", ClipStore.decodeRow("A\\nB"));
    assertEquals("A\rB", ClipStore.decodeRow("A\\rB"));
    assertEquals("A\\B", ClipStore.decodeRow("A\\\\B"));
    assertEquals("A\\qB", ClipStore.decodeRow("A\\qB")); // unknown escape kept
    assertEquals("", ClipStore.encodeRow(null));
    assertEquals("", ClipStore.decodeRow(null));
  }

  @Test public void bodyBytesCountsTheEscapedRow() {
    // "A\nB" -> "A\\nB" (4 bytes) + the row separator
    assertEquals(5, ClipStore.bodyBytes(List.of("A\nB")));
  }

  @Test public void missingBufferIsEmpty() throws Exception {
    ClipStore s = new ClipStore(dir);
    assertTrue(s.load("NOPE").isEmpty());
    assertFalse(s.exists("NOPE"));
  }

  @Test public void defaultNameWhenBlank() {
    assertEquals("DEFAULT", ClipStore.normalize(""));
    assertEquals("DEFAULT", ClipStore.normalize("  "));
    assertEquals("BUF", ClipStore.normalize(" buf "));
  }

  @Test public void validNames() {
    assertTrue(ClipStore.valid("A"));
    assertTrue(ClipStore.valid("MY_BUF_1"));
    assertFalse(ClipStore.valid("my.buf-1")); // solo [A-Z0-9_]
    assertFalse(ClipStore.valid(".HIDDEN"));
    assertFalse(ClipStore.valid("a/b"));
    assertFalse(ClipStore.valid("a\\b"));
    assertFalse(ClipStore.valid("x".repeat(33)));
  }

  @Test public void windowsDeviceNamesAreRejected() {
    for (String n : new String[] {"CON", "PRN", "AUX", "NUL", "COM1", "LPT9", "con"})
      assertFalse(ClipStore.valid(n), n);
  }

  @Test public void invalidNameRejected() {
    ClipStore s = new ClipStore(dir);
    assertThrows(IllegalArgumentException.class, () -> s.save("../evil", List.of("x")));
  }

  @Test public void overwrite() throws Exception {
    ClipStore s = new ClipStore(dir);
    s.save("B", List.of("a", "b"));
    s.save("B", List.of("c"));
    assertEquals(List.of("c"), s.load("B"));
  }

  @Test public void defaultNameWhenOmitted() throws Exception {
    ClipStore s = new ClipStore(dir);
    s.save(ClipStore.normalize(""), List.of("x"));
    assertTrue(s.exists("DEFAULT"));
    assertEquals(List.of("x"), s.load("DEFAULT"));
  }

  @Test public void sharedAcrossInstances() throws Exception {
    // mimics two windows (separate JVMs) sharing the same clip directory
    ClipStore writer = new ClipStore(dir);
    ClipStore reader = new ClipStore(dir);
    writer.save("SHARED", List.of("hello"));
    assertEquals(List.of("hello"), reader.load("SHARED"));
  }

  @Test public void headerRecordsCreatorHostAndRecipients() throws Exception {
    Ctx ctx = new Ctx();
    ctx.live = new ArrayList<>(List.of("self", "other"));
    ClipStore s = new ClipStore(dir, ctx);
    s.save("HDR", List.of("a", "b"));
    ClipStore.Header h = s.header("HDR");
    assertNotNull(h);
    assertFalse(h.legacy);
    assertEquals(2, h.lines);
    assertEquals("self", h.creator);
    assertEquals("host", h.host);
    assertTrue(h.recipients.contains("self"));
    assertTrue(h.recipients.contains("other"));
  }

  @Test public void appendAddsAndRefreshesRecipients() throws Exception {
    Ctx ctx = new Ctx();
    ctx.live = new ArrayList<>(List.of("self", "other"));
    ClipStore s = new ClipStore(dir, ctx);
    s.save("APP", List.of("a"));
    ctx.live = new ArrayList<>(List.of("self", "late"));
    s.append("APP", List.of("b"));
    assertEquals(List.of("a", "b"), s.load("APP"));
    ClipStore.Header h = s.header("APP");
    assertEquals("self", h.creator);
    assertTrue(h.recipients.contains("late"));
    assertFalse(h.recipients.contains("other"));
  }

  @Test public void customClipboardLimit() throws Exception {
    ClipStore s = new ClipStore(dir);
    for (int i = 0; i < ClipStore.MAX_CUSTOM; i++) s.saveNew("C" + i, List.of("x"));
    assertEquals(ClipStore.MAX_CUSTOM, s.countCustom());
    ClipStore.LimitException e = assertThrows(ClipStore.LimitException.class,
        () -> s.saveNew("ONE_MORE", List.of("x")));
    assertTrue(e.getMessage().contains("Clipboard limit reached"));
    // replacing an existing name is always allowed
    s.saveNew("C0", List.of("y"));
    assertEquals(List.of("y"), s.load("C0"));
    // DEFAULT does not count towards the limit
    s.saveNew(ClipStore.DEFAULT_NAME, List.of("d"));
    assertEquals(ClipStore.MAX_CUSTOM, s.countCustom());
  }

  @Test public void legacyClipIsReadAsPlainText() throws Exception {
    java.nio.file.Files.write(dir.resolve("OLD.clip"),
        "ISRCLIP 2\none\ntwo\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    ClipStore s = new ClipStore(dir);
    ClipStore.Header h = s.header("OLD");
    assertNotNull(h);
    assertTrue(h.legacy);
    assertEquals(List.of("one", "two"), s.load("OLD"));
  }

  @Test public void invalidFileNamesAreIgnored() throws Exception {
    java.nio.file.Files.write(dir.resolve("bad.name.clip"), new byte[0]);
    java.nio.file.Files.write(dir.resolve(".tmp"), new byte[0]);
    ClipStore s = new ClipStore(dir);
    assertTrue(s.names().isEmpty());
    assertEquals(0, s.countCustom());
  }

  @Test public void encryptedClipHasNoPlaintextOnDisk() throws Exception {
    ClipStore s = new ClipStore(dir, new Ctx());
    s.save("SECRET", List.of("TOP SECRET TEXT"));
    String raw = java.nio.file.Files.readString(dir.resolve("SECRET.clip"));
    assertFalse(raw.contains("TOP SECRET"), "il corpo non deve essere in chiaro");
    assertEquals(List.of("TOP SECRET TEXT"), s.load("SECRET"));
  }

  @Test public void anotherSessionCannotLoadTheClip() throws Exception {
    ClipStore writer = new ClipStore(dir, new Ctx());
    writer.save("PRIVATE", List.of("secret"));
    Ctx other = new Ctx();
    other.id = "other";
    ClipStore reader = new ClipStore(dir, other);
    assertThrows(ClipStore.UnreadableException.class, () -> reader.load("PRIVATE"));
  }

  @Test public void aTamperedClipIsUnreadable() throws Exception {
    ClipStore s = new ClipStore(dir, new Ctx());
    s.save("TAMPER", List.of("secret"));
    java.nio.file.Path p = dir.resolve("TAMPER.clip");
    List<String> lines = java.nio.file.Files.readAllLines(p);
    for (int i = 0; i < lines.size(); i++) {
      String line = lines.get(i);
      if (line.startsWith("D ") && line.length() > 4) {
        char c = line.charAt(2) == 'A' ? 'B' : 'A';
        lines.set(i, "D " + c + line.substring(3));
        break;
      }
    }
    java.nio.file.Files.write(p, lines);
    assertThrows(ClipStore.UnreadableException.class, () -> s.load("TAMPER"));
  }
}
