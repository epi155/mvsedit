# Regole per R8 (sintassi ProGuard) usate dal profilo Maven "obfuscated".
#
# -keep sulla classe main: il nome deve restare "mvsedit.App" perche'
#   - il manifest del jar la dichiara come Main-Class (il jar non partirebbe);
#   - "File > Open in New Window" rilancia la JVM con "java -cp <cp> mvsedit.App".
# -keepattributes: senza questi attributi gli stack trace non mostrano piu'
#   il file e la riga da cui partono.
-keep public class mvsedit.App {
    public static void main(java.lang.String[]);
}

-keepattributes SourceFile,LineNumberTable

# Charset personalizzati EBCDIC one-to-one: il provider della JVM li carica per
# nome (la stringa sta in META-INF/services/java.nio.charset.spi.CharsetProvider),
# quindi nome e metodi devono restare quelli: senza questi -keep il ServiceLoader
# non troverebbe piu' la classe nel jar offuscato.
-keep class mvsedit.charset.CustomCharsetProvider { *; }
-keep class mvsedit.charset.EbcdicOneToOne { *; }
