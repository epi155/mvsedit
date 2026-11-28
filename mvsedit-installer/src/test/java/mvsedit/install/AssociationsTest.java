package mvsedit.install;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Le estensioni "Apri con" sono un dato condiviso: non devono mai diventare il
 * default e non devono includere script eseguibili.
 */
class AssociationsTest {
  @Test void openWithContainsDataAndSourceExtensions() {
    List<String> all = Associations.openWith(false);
    for (String ext : new String[] {"cbl", "cob", "rexx", "jcl", "bms",
        "xml", "csv", "json", "yaml", "properties", "log", "sql",
        "java", "c", "h", "cpp", "hpp", "sh", "py", "js", "ts", "css", "html"}) {
      assertTrue(all.contains(ext), ext);
    }
  }

  @Test void openWithNeverContainsExecutableScripts() {
    List<String> all = Associations.openWith(true);
    for (String ext : new String[] {"bat", "cmd", "ps1"}) assertFalse(all.contains(ext), ext);
  }

  @Test void txtIsAddedOnlyOnRequestAndThereAreNoDuplicates() {
    assertFalse(Associations.openWith(false).contains("txt"));
    List<String> all = Associations.openWith(true);
    assertTrue(all.contains("txt"));
    assertEquals(all.size(), all.stream().distinct().count());
  }
}
