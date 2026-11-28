package mvsedit.install;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The macOS bundle metadata and the ICNS icon wrapper. */
class MacAppBundleTest {
  @Test
  void thePlistCarriesNameExecutableAndIcon() {
    String s = MacAppBundle.infoPlist(false);
    assertTrue(s.contains("<key>CFBundleName</key><string>ISPF Edit</string>"), s);
    assertTrue(s.contains("<key>CFBundleExecutable</key><string>mvsedit</string>"), s);
    assertTrue(s.contains("<key>CFBundleIconFile</key><string>mvsedit.icns</string>"), s);
    assertTrue(s.contains("<key>CFBundlePackageType</key><string>APPL</string>"), s);
    for (String ext : Associations.EXTENSIONS)
      assertTrue(s.contains("<string>" + ext + "</string>"), s);
    assertFalse(s.contains("<string>txt</string>"));
  }

  @Test
  void theVersionIsNumericAndTheBuildNumberIsSeparate() {
    String s = MacAppBundle.infoPlist(false);
    assertTrue(MacAppBundle.SHORT_VERSION.matches("\\d+(\\.\\d+){0,2}"),
        MacAppBundle.SHORT_VERSION);
    assertTrue(MacAppBundle.BUILD_NUMBER.matches("\\d+"), MacAppBundle.BUILD_NUMBER);
    assertNotEquals(MacAppBundle.SHORT_VERSION, MacAppBundle.BUILD_NUMBER);
    assertTrue(s.contains("<key>CFBundleShortVersionString</key><string>"
        + MacAppBundle.SHORT_VERSION + "</string>"), s);
    assertTrue(s.contains("<key>CFBundleVersion</key><string>"
        + MacAppBundle.BUILD_NUMBER + "</string>"), s);
    assertFalse(s.contains("SNAPSHOT"), s);
  }

  @Test
  void txtDocumentTypeIsOptional() {
    String s = MacAppBundle.infoPlist(true);
    assertTrue(s.contains("<string>txt</string>"), s);
    assertTrue(s.contains("CFBundleDocumentTypes"), s);
  }

  @Test
  void icnsChunkTypeFollowsTheImageSize() {
    assertEquals("icp4", new String(IcnsWriter.tag(16)));
    assertEquals("icp5", new String(IcnsWriter.tag(32)));
    assertEquals("icp6", new String(IcnsWriter.tag(64)));
    assertEquals("ic07", new String(IcnsWriter.tag(128)));
    assertEquals("ic08", new String(IcnsWriter.tag(256)));
    assertEquals("ic09", new String(IcnsWriter.tag(512)));
    assertEquals("ic10", new String(IcnsWriter.tag(1024)));
  }
}
