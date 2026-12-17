#!/usr/bin/env bash
#
# Smoke test del jar eseguibile: verifica che l'applicazione si avvii davvero.
#
# I test JUnit sono headless e non coprono il wiring Swing: un jar impacchettato
# male (per esempio con il bytecode corrotto dallo shrinker) si rompe solo qui.
# Il controllo e' sufficiente a distinguere "partito" da "morto all'avvio".
#
# Uso: tools/smoke-jar.sh [jar]
#   - serve un display (in un ambiente senza schermo: xvfb-run -a tools/smoke-jar.sh)

set -u

JAR="${1:-target/mvsedit-clone-1.0.0-B3-SNAPSHOT.jar}"
WAIT="${SMOKE_WAIT:-6}"
MIN_THREADS="${SMOKE_MIN_THREADS:-8}"

fail() { echo "SMOKE FAIL: $*" >&2; exit 1; }

[ -f "$JAR" ] || fail "jar non trovato: $JAR"

echo "== smoke test: $JAR ($(stat -c%s "$JAR" 2>/dev/null || stat -f%z "$JAR") byte)"

# --- controlli statici sul contenuto del jar ---------------------------------
MAIN_CLASS="$(unzip -p "$JAR" META-INF/MANIFEST.MF 2>/dev/null | sed -n 's/^Main-Class: *//p' | tr -d '\r')"
[ "$MAIN_CLASS" = "mvsedit.App" ] || fail "Main-Class atteso mvsedit.App, trovato '${MAIN_CLASS:-<nessuna>}'"
unzip -l "$JAR" 2>/dev/null | grep -q "mvsedit/App.class" \
  || fail "mvsedit/App.class mancante: la regola -keep delle regole R8 non e' stata applicata"
# risorse di produzione (sample.txt e' solo per i test: src/test/resources)
for res in help.txt mvsedit.properties mvsedit_it.properties ispf-e-128.png cobol-keywords.txt; do
  unzip -l "$JAR" 2>/dev/null | grep -q " $res\$" || fail "risorsa mancante: $res"
done
if unzip -l "$JAR" 2>/dev/null | grep -q " sample.txt\$"; then
  fail "sample.txt non deve essere nel jar: e' una risorsa di test"
fi
echo "-- contenuto ok (Main-Class, classe main, risorse)"

# --- avvio -------------------------------------------------------------------
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
printf '       IDENTIFICATION DIVISION.\n       PROGRAM-ID. SMOKE.\n' > "$TMP/demo.cbl"

java -jar "$JAR" "$TMP/demo.cbl" > "$TMP/out.log" 2>&1 &
PID=$!
sleep "$WAIT"

if ! kill -0 "$PID" 2>/dev/null; then
  echo "--- output del processo ---" >&2
  cat "$TMP/out.log" >&2
  fail "il processo e' morto durante l'avvio"
fi

# il thread EDT deve esistere: senza, la finestra non e' stata costruita
THREADS=0
if [ -d "/proc/$PID/task" ]; then
  THREADS="$(ls "/proc/$PID/task" 2>/dev/null | wc -l | tr -d ' ')"
fi
echo "-- processo vivo (pid $PID, thread: $THREADS)"

if grep -qE "VerifyError|ClassNotFoundException|NoClassDefFoundError|^Exception" "$TMP/out.log"; then
  echo "--- output del processo ---" >&2
  cat "$TMP/out.log" >&2
  fail "il processo ha sollevato un'eccezione"
fi

if [ "$THREADS" -gt 0 ] && [ "$THREADS" -lt "$MIN_THREADS" ]; then
  fail "solo $THREADS thread: l'EDT non e' partito (minimo $MIN_THREADS)"
fi

kill "$PID" 2>/dev/null
wait "$PID" 2>/dev/null
echo "== SMOKE OK: il jar si avvia correttamente"
