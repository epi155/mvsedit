package mvsedit.model;

/** Edit profile (ISPF-like). */
public class Profile {
  public boolean caps = false;
  public boolean numbers = true;   // sequence numbers shown in the prefix area
  /** Hexadecimal display mode (the HEX primary command): OFF / VERT / DATA. */
  public HexMode hexMode = HexMode.OFF;
  /** Hexadecimal edit mode (HEX RW / HEX RO): session state, not persisted.
   *  Only HEX VERT (and the HX/HXX records) can be edited, and only in RW. */
  public HexEdit hexEdit = HexEdit.RO;
  public int leftBound = 1;        // 1-based cols
  public int rightBound = 80;
  public boolean nulls = false;
  /** Tabs defined on the virtual {@code =TABS>} row (session profile). */
  public TabStops tabs = new TabStops();
  /** Tabs mode (TABS ON/OFF): hardware tabs are active only when on. Software
   *  tabs are always active for Enter, as in ISPF. */
  public boolean tabsOn = true; // ISPF default: TABS ON STD
  /** STD (false) or ALL (true). The clone has no attribute bytes, so the two
   *  operands differ only in the message shown by PROFILE. */
  public boolean tabsAll = false;
  /** Mask defined on the virtual {@code =MASK>} row (session profile). */
  public Mask mask = new Mask();
  /** HIDE primary command: suppress the "N Line(s) not Displayed" placeholder
   *  rows and underline the line-number field of the preceding line instead.
   *  Display state of the session, never persisted. */
  public boolean hideExcluded = false;
  public String name = "";
}
