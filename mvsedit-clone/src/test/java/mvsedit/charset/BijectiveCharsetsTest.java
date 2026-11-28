package mvsedit.charset;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La whitelist statica e la sonda runtime devono concordare sui casi noti. */
public class BijectiveCharsetsTest {

  @Test public void oneToOneCharsetsPass() {
    assertTrue(BijectiveCharsets.isOneToOne(Charset.forName("ISO-8859-1")));
    assertTrue(BijectiveCharsets.isOneToOne(Charset.forName("IBM037-B")));
    assertTrue(BijectiveCharsets.isOneToOne(Charset.forName("IBM1047")));
    assertTrue(BijectiveCharsets.isOneToOne(Charset.forName("x-IBM1097")));
  }

  @Test public void collidingOrIncompleteCharsetsFail() {
    assertFalse(BijectiveCharsets.isOneToOne(Charset.forName("IBM037")));
    assertFalse(BijectiveCharsets.isOneToOne(Charset.forName("windows-1252")));
    assertFalse(BijectiveCharsets.isOneToOne(Charset.forName("US-ASCII")));
    assertFalse(BijectiveCharsets.isOneToOne(Charset.forName("IBM420")));
  }

  @Test public void whitelistAndProbeAgree() {
    for (String name : EbcdicVariants.BASES)
      assertTrue(BijectiveCharsets.isOneToOne(Charset.forName(name + "-B")), name + "-B");
    for (String name : EbcdicVariants.ALREADY_ONE_TO_ONE)
      assertTrue(BijectiveCharsets.isOneToOne(Charset.forName(name)), name);
  }

  @Test public void listedIsTheStaticPart() {
    assertTrue(BijectiveCharsets.listed("IBM037-B"));
    assertTrue(BijectiveCharsets.listed("iso-8859-1"));
    assertFalse(BijectiveCharsets.listed("IBM037"));
  }

  @Test public void unknownNameAndNullAreFalse() {
    assertFalse(BijectiveCharsets.isOneToOne("NOPE"));
    assertFalse(BijectiveCharsets.isOneToOne((String) null));
    assertFalse(BijectiveCharsets.isOneToOne((Charset) null));
  }

  @Test public void probeFallbackIsCachedAndWorksForAnUnlistedCharset() {
    Charset koi = Charset.forName("KOI8-R");
    assertFalse(BijectiveCharsets.listed(koi.name()));
    assertTrue(BijectiveCharsets.isOneToOne(koi));
    assertTrue(BijectiveCharsets.isOneToOne(koi)); // cache hit, stesso risultato
  }
}
