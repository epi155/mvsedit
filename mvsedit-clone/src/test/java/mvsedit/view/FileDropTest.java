package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A file dropped from the file manager: the paths it carries must be found. */
public class FileDropTest {
  /** A transferable carrying the standard file list. */
  static class FileList implements Transferable {
    final List<File> files;
    FileList(List<File> files) { this.files = files; }
    @Override public boolean isDataFlavorSupported(DataFlavor flavor) {
      return DataFlavor.javaFileListFlavor.equals(flavor);
    }
    @Override public Object getTransferData(DataFlavor flavor)
        throws java.awt.datatransfer.UnsupportedFlavorException {
      if (!DataFlavor.javaFileListFlavor.equals(flavor))
        throw new java.awt.datatransfer.UnsupportedFlavorException(flavor);
      return files;
    }
    @Override public DataFlavor[] getTransferDataFlavors() {
      return new DataFlavor[] {DataFlavor.javaFileListFlavor};
    }
  }

  /** A transferable carrying the raw URI list. */
  static class UriList implements Transferable {
    final String text;
    UriList(String text) { this.text = text; }
    @Override public boolean isDataFlavorSupported(DataFlavor flavor) {
      return FileDrop.URI_LIST.equals(flavor);
    }
    @Override public Object getTransferData(DataFlavor flavor)
        throws java.awt.datatransfer.UnsupportedFlavorException {
      if (!FileDrop.URI_LIST.equals(flavor))
        throw new java.awt.datatransfer.UnsupportedFlavorException(flavor);
      return text;
    }
    @Override public DataFlavor[] getTransferDataFlavors() {
      return new DataFlavor[] {FileDrop.URI_LIST};
    }
  }

  /** A transferable carrying nothing we understand. */
  static class Text implements Transferable {
    @Override public boolean isDataFlavorSupported(DataFlavor flavor) {
      return DataFlavor.stringFlavor.equals(flavor);
    }
    @Override public Object getTransferData(DataFlavor flavor) { return "hello"; }
    @Override public DataFlavor[] getTransferDataFlavors() {
      return new DataFlavor[] {DataFlavor.stringFlavor};
    }
  }

  @Test public void theFileListGivesThePaths() {
    List<File> files = new ArrayList<>();
    files.add(new File("/tmp/opencode/a.cbl"));
    files.add(new File("/tmp/opencode/b.txt"));
    List<Path> paths = FileDrop.pathsOf(new FileList(files));
    assertEquals(2, paths.size());
    assertEquals(Paths.get("/tmp/opencode/a.cbl"), paths.get(0));
    assertEquals(Paths.get("/tmp/opencode/b.txt"), paths.get(1));
  }

  @Test public void theUriListIsAlsoUnderstood() {
    UriList t = new UriList("file:///tmp/opencode/a.cbl\nfile:///tmp/opencode/b.txt\n");
    List<Path> paths = FileDrop.pathsOf(t);
    assertEquals(2, paths.size());
    assertEquals(Paths.get("/tmp/opencode/a.cbl"), paths.get(0));
  }

  @Test public void aUriWithSpacesIsUnderstood() {
    UriList t = new UriList("file:///tmp/opencode/il%20mio%20file.cbl\n");
    List<Path> paths = FileDrop.pathsOf(t);
    assertEquals(1, paths.size());
    assertEquals("/tmp/opencode/il mio file.cbl", paths.get(0).toString());
  }

  @Test public void anUnknownFlavorGivesNoPath() {
    assertTrue(FileDrop.pathsOf(new Text()).isEmpty());
    assertTrue(FileDrop.pathsOf(null).isEmpty());
  }

  @Test public void hasFilesTellsTheDragWhetherItIsWorthIt() {
    assertTrue(FileDrop.hasFiles(new FileList(List.of(new File("/tmp/a.cbl")))));
    assertTrue(FileDrop.hasFiles(new UriList("file:///tmp/a.cbl")));
    assertFalse(FileDrop.hasFiles(new Text()));
    assertFalse(FileDrop.hasFiles(null));
  }

  @Test public void aPlainPathIsAcceptedToo() {
    assertEquals(Paths.get("/tmp/a.cbl"), FileDrop.fromUri("/tmp/a.cbl"));
    assertNull(FileDrop.fromUri(""));
    assertNull(FileDrop.fromUri(null));
  }
}
