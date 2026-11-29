#!/usr/bin/env bash
set -euo pipefail

# =============================================================================
# Multiplayer test: two production clients on a real dedicated server, through a link with latency
# =============================================================================
#
# Usage:
#   scripts/multiplayer.sh neoforge|fabric [--latency MS] [--jitter MS] [--claims | --claims-only]
#
# Example:
#   ./gradlew build
#   scripts/multiplayer.sh fabric --latency 300 --claims
#
# Starts, with the release jar and the test mod jar of ./gradlew build:
#   - a dedicated server of the loader (scripts/lib.sh), offline mode, flat world, with
#     -Dcapsule.multiplayer.role=server (capsule.gametest.MultiplayerServer, in the test mod);
#   - one TCP proxy per client (scripts/latency-proxy.py) adding MS milliseconds (default 100), plus or
#     minus the jitter (default 30), in each direction;
#   - two production clients (scripts/prod-client.py, under their own xvfb-run), Alice (A) and Bob (B),
#     with -Dcapsule.multiplayer.role=A|B (capsule.clientsmoke.MultiplayerClient), joining through their
#     proxy.
# The three processes play the scenario together through a shared directory (MultiplayerBus): A captures
# a house on a capture base, deploys it while flying, throws a Loyalty capsule and undeploys it, renames a
# capsule with the label screen and drops it; B watches each step. Each client checks what it sees against
# the server (block states, capsule states, the label, what B sees of A's capsule in hand and previews)
# and times it from the action of the other client. With --claims, the server also loads the claim mods
# (Open Parties and Claims, Flan, and Get Off My Lawn on Fabric) and the clients play the claim scenario of
# each: A owns a claim, B's capture there is refused as a stranger and allowed as a member, a capture
# outside is allowed, then capture bases fire while the player who placed them is offline. --claims-only
# plays the claim scenario only.
#
# Output: build/multiplayer/<loader>-<MS>ms[-claims]/ (or OUT): report.txt (both clients' PASS, FAIL and
# TIME lines and the server checks), the screenshots (a-NN-*.png, b-NN-*.png), the logs (server.log,
# client-a.log, client-b.log, proxy-a.log, proxy-b.log). Exit code 0 when every check passed.
# TIMEOUT (seconds, default 1500) bounds the clients. Needs Java 25 on PATH, python3, curl, xvfb-run. Takes
# the machine-wide lock /tmp/capsule-heavy.lock unless MULTIPLAYER_NO_LOCK is set (validate-all.sh holds it
# already). Downloads are cached in CAPSULE_CACHE (scripts/lib.sh).
# =============================================================================

source "$(dirname "$0")/lib.sh"
LOADER="${1:-}"
shift || true
LATENCY=100
JITTER=''
CLAIMS=''
CLAIMS_ONLY=false
while [ "$#" -gt 0 ]; do
    case "$1" in
        --latency) LATENCY="$2"; shift ;;
        --jitter) JITTER="$2"; shift ;;
        --claims) CLAIMS=1 ;;
        --claims-only) CLAIMS=1 CLAIMS_ONLY=true ;;
        *) LOADER='' ; break ;;
    esac
    shift
done
case "$LOADER" in
    neoforge|fabric) ;;
    *) sed -n '7,9p' "$0"; exit 1 ;;
esac
# 30 ms of jitter at 100 ms, the same share at other delays
JITTER="${JITTER:-$((LATENCY * 3 / 10))}"
TIMEOUT="${TIMEOUT:-1500}"

if [ -z "${MULTIPLAYER_NO_LOCK:-}" ]; then
    exec 9> /tmp/capsule-heavy.lock
    flock 9
fi

VERSION="$MC_VERSION-$(prop capsule_version).SNAPSHOT"
JAR="$ROOT/$LOADER/build/libs/Capsule-$LOADER-$VERSION.jar"
TEST_JAR="$ROOT/$LOADER/build/test-mod/Capsule-$LOADER-$VERSION-gametest.jar"
[ -f "$JAR" ] && [ -f "$TEST_JAR" ] || { echo "FAIL: no release and test mod jars ($JAR), run ./gradlew build first"; exit 1; }

OUT="${OUT:-$ROOT/build/multiplayer/$LOADER-${LATENCY}ms${CLAIMS:+-claims}}"
rm -rf "$OUT"
mkdir -p "$OUT/bus" "$OUT/server/mods"
BUS="$OUT/bus"
CLAIM_IDS=''
if [ -n "$CLAIMS" ]; then
    claim_mods "$LOADER" "$OUT/claim-mods"
    cp "$OUT/claim-mods"/*.jar "$OUT/server/mods/"
    CLAIM_IDS=openpartiesandclaims,flan
    # Open Parties and Claims keeps strangers from using most items in and next to a claim (neighborChunksItemUse):
    # with its default config, a stranger cannot even activate a capsule there, so Capsule is never asked. The test
    # lets them, as a server that wants capsules thrown near claims does, so that Capsule's own check is the one that
    # refuses the stranger's capture
    mkdir -p "$OUT/server/config"
    printf '[serverConfig.claims.protection]\nitemUseProtectionExceptionList = ["minecraft:firework_rocket", "capsule:capsule"]\n' \
        > "$OUT/server/config/openpartiesandclaims-server.toml"
    [ "$LOADER" = neoforge ] || CLAIM_IDS="$CLAIM_IDS,goml"
fi
echo "== $LOADER multiplayer test, ${LATENCY} ± ${JITTER} ms each way${CLAIMS:+, claims: $CLAIM_IDS} (output: $OUT)"

pids=()
cleanup() {
    for pid in "${pids[@]}"; do kill "$pid" 2> /dev/null || true; done
}
trap cleanup EXIT

# --- the server
"setup_$LOADER" "$OUT/server" "-Dcapsule.multiplayer.dir=$BUS" -Dcapsule.multiplayer.role=server
cp "$JAR" "$TEST_JAR" "$OUT/server/mods/"
echo "eula=true" > "$OUT/server/eula.txt"
SERVER_PORT="$(free_port)"
cat > "$OUT/server/server.properties" << EOF
server-port=$SERVER_PORT
online-mode=false
enforce-secure-profile=false
white-list=false
spawn-protection=0
allow-flight=true
gamemode=creative
view-distance=6
simulation-distance=5
level-type=minecraft\:flat
generator-settings={"layers"\:[{"block"\:"minecraft\:bedrock","height"\:1},{"block"\:"minecraft\:dirt","height"\:2},{"block"\:"minecraft\:grass_block","height"\:1}],"biome"\:"minecraft\:plains"}
generate-structures=false
difficulty=peaceful
spawn-monsters=false
spawn-animals=false
EOF
mkfifo "$OUT/server/console"
(cd "$OUT/server" && exec "${START[@]}" < console > "$OUT/server.log" 2>&1 9>&-) &
SERVER_PID=$!
pids+=("$SERVER_PID")
exec 3> "$OUT/server/console"
waited=0
until grep -q 'Done (' "$OUT/server.log" 2> /dev/null; do
    if ! kill -0 "$SERVER_PID" 2> /dev/null || [ "$waited" -ge 600 ]; then
        tail -n 40 "$OUT/server.log"
        echo "FAIL: the server did not start"
        exit 1
    fi
    sleep 2
    waited=$((waited + 2))
done

# --- the proxies and the clients
# Since 26.3 the game opens its window with SDL and asks for an sRGB framebuffer, which no GLX visual of Xvfb offers
# ("Couldn't find matching GLX visual"): SDL goes through EGL instead (Mesa's libEGL, package libegl1)
ldconfig -p | grep -q 'libEGL\.so\.1' || { echo "FAIL: no libEGL.so.1 (install libegl1): SDL needs EGL under Xvfb"; exit 1; }
export SDL_VIDEO_FORCE_EGL=1
PROXY_PORTS=()
for role in a b; do
    port="$(free_port)"
    python3 "$ROOT/scripts/latency-proxy.py" "$port" "localhost:$SERVER_PORT" "$LATENCY" "$JITTER" "$(printf '%d' "'$role")" > "$OUT/proxy-$role.log" 2>&1 9>&- &
    pids+=($!)
    PROXY_PORTS+=("$port")
done

# client <role> <name> <proxy port>
client() {
    local role="$1" name="$2" dir="$OUT/client-${1,,}"
    mkdir -p "$dir/mods"
    cp "$JAR" "$TEST_JAR" "$dir/mods/"
    printf 'onboardAccessibility:false\npauseOnLostFocus:false\n' > "$dir/options.txt"
    local launch=(launch "$NEO_VERSION")
    if [ "$LOADER" = fabric ]; then
        launch=(launch-fabric "$FABRIC_LOADER_VERSION")
        download "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/$FABRIC_API_VERSION/fabric-api-$FABRIC_API_VERSION.jar" "$dir/mods/fabric-api-$FABRIC_API_VERSION.jar"
        modrinth_jar forge-config-api-port "$FCAP_VERSION" "$dir/mods"
    fi
    PLAYER_NAME="$name" exec timeout --kill-after=30 "$TIMEOUT" xvfb-run -a -s "-screen 0 854x480x24" \
        python3 "$ROOT/scripts/prod-client.py" "${launch[@]}" "$dir" "-Dcapsule.multiplayer.dir=$BUS" "-Dcapsule.multiplayer.role=$role" \
        "-Dcapsule.multiplayer.server=localhost:$3" "-Dcapsule.multiplayer.claims=$CLAIM_IDS" "-Dcapsule.multiplayer.claimsOnly=$CLAIMS_ONLY" -- --width 854 --height 480 \
        > "$OUT/client-${role,,}.log" 2>&1
}
client A Alice "${PROXY_PORTS[0]}" 9>&- &
CLIENT_A=$!
pids+=("$CLIENT_A")
# the first client installs the game files in the cache (vanilla libraries and assets, the loader) if needed
sleep 20
client B Bob "${PROXY_PORTS[1]}" 9>&- &
CLIENT_B=$!
pids+=("$CLIENT_B")
status_a=0
status_b=0
wait "$CLIENT_A" || status_a=$?
wait "$CLIENT_B" || status_b=$?

echo "stop" >&3
exec 3>&-
server_status=0
wait "$SERVER_PID" || server_status=$?

# --- the report
failures=()
{
    for role in a b; do
        report="$OUT/client-$role/screenshots/capsule-multiplayer/report.txt"
        echo "-- client ${role^^}"
        if [ -f "$report" ]; then
            cat "$report"
            grep -q '^RESULT PASS' "$report" || failures+=("client ${role^^}: a check failed")
            cp "$OUT/client-$role/screenshots/capsule-multiplayer"/*.png "$OUT/" 2> /dev/null || true
        else
            failures+=("client ${role^^}: no report, the scenario did not finish")
        fi
    done
    echo "-- server"
    errors="$(grep -iE 'ERROR|Exception|Caused by' "$OUT/server.log" | grep -iE 'capsule|mixin' | grep -v 'Multiplayer test' || true)"
    if [ -z "$errors" ]; then echo "PASS no error mentioning capsule or a mixin in the server log"; else
        echo "FAIL errors in the server log:"$'\n'"$errors"; failures+=("errors in the server log"); fi
    if grep -q 'Stopping server' "$OUT/server.log" && [ "$server_status" -eq 0 ]; then echo "PASS the server ran to the end and stopped cleanly"; else
        echo "FAIL the server did not stop cleanly (exit status $server_status)"; failures+=("the server did not stop cleanly"); fi
    grep -h '^closed' "$OUT"/proxy-*.log | sed 's/^/INFO proxy /' || true
} > "$OUT/report.txt"
[ "$status_a" -eq 0 ] || failures+=("client A exited with status $status_a")
[ "$status_b" -eq 0 ] || failures+=("client B exited with status $status_b")
cat "$OUT/report.txt"
cp "$OUT/client-a/logs/latest.log" "$OUT/client-a-game.log" 2> /dev/null || true
cp "$OUT/client-b/logs/latest.log" "$OUT/client-b-game.log" 2> /dev/null || true

if [ "${#failures[@]}" -gt 0 ]; then
    printf 'FAIL: %s\n' "${failures[@]}"
    exit 1
fi
echo "OK: $LOADER multiplayer test passed at ${LATENCY} ms${CLAIMS:+ with the claim mods}, screenshots in $OUT"
