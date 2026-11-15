package mvsedit.model;

/**
 * The hexadecimal display mode of the editor (the HEX primary command, as in
 * the ISPF manual: "HEX ON", "HEX DATA", "HEX OFF").
 *
 * <p>The hexadecimal representation is display-only: it never touches the file.
 * The characters are encoded with the <i>Charset Hex</i> charset, so the digits
 * are the bytes the mainframe would see.
 */
public enum HexMode {
  /** No hexadecimal representation (HEX OFF). */
  OFF,
  /** Vertical (HEX ON / HEX VERT): the high-nibble row and the low-nibble row
   *  under the characters, one nibble per character. */
  VERT,
  /** Data (HEX DATA): the hexadecimal string, two characters per byte, under
   *  the characters (it fills two rows of the visible width). */
  DATA;

  /** True when the hexadecimal representation is on screen. */
  public boolean isOn() { return this != OFF; }

  /** The word used in the messages ("HEX ON", "HEX DATA", "HEX OFF"). */
  public String label() {
    switch (this) {
      case VERT: return "ON";
      case DATA: return "DATA";
      default: return "OFF";
    }
  }
}
