package mvsedit.model;

/**
 * Hexadecimal edit mode of the editor (the HEX RW / HEX RO operands): whether
 * the nibble rows of HEX ON/VERT (and of the records left in hex by HX/HXX)
 * accept typing.
 *
 * <p>The mode is <b>session state</b>, not a file property: it is not persisted
 * and it never makes the file dirty by itself. The character stays the source
 * of truth: a nibble edit rebuilds the byte and the byte is decoded back into
 * the character with the <i>Charset Hex</i> charset (see {@code HexView}).
 *
 * <p>HEX DATA is never editable (its rows are not aligned with the characters),
 * and a multibyte charset cannot be edited a byte at a time: both are refused
 * when HEX RW is asked for.
 */
public enum HexEdit {
  /** Read-only (the default): the hexadecimal rows are blue and protected. */
  RO,
  /** Read-write: the nibble rows of HEX VERT are green and editable. */
  RW;

  /** The word used in the messages ("HEX RW", "HEX RO"). */
  public String label() { return name(); }

  public boolean isReadWrite() { return this == RW; }
}
