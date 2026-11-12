#!/usr/bin/env bash
#
# Feurstagram release check: everything that has to hold before an APK is
# published, in one command, ending with a traceable artifact.
#
#   scripts/release-check.sh <instagram.apk|.apkm|.xapk|.apks> [--write-version-json] [--beta]
#
# --beta checks an early-access build: its manifest is version-beta.json and the
# APK is written as build/release/feurstagram-beta.apk, so uploading it never
# replaces the stable feurstagram.apk.
#
# 1. Reads the Instagram build (version) and checks every view name of Ids.java
#    still exists in it: a missing one means Instagram changed its structure.
# 2. Records the result in compatibility.json (the list baked into the app).
# 3. Runs the unit tests, which also check version.json, the embedded release
#    notes, the changelog and compatibility.json agree.
# 4. Builds build/release/feurstagram.apk (the published ./feurstagram.apk is
#    left alone) and checks every default patch applied.
# 5. Verifies the signature, then writes build/release/feurstagram.apk.sha256 and
#    build/release/release-manifest.json: versions, git commit, input and output
#    hashes, certificate, patches.
#
# --write-version-json puts the new APK's SHA-256 into version.json and records the
# artifact in release-history.json; without it a mismatch is reported, since the
# manifest must describe the uploaded file.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$DIR"

APK=""
WRITE_VERSION_JSON=0
BETA=0
for arg in "$@"; do
    case "$arg" in
        --write-version-json) WRITE_VERSION_JSON=1 ;;
        --beta) BETA=1 ;;
        *) APK="$arg" ;;
    esac
done
if [ -z "$APK" ] || [ ! -f "$APK" ]; then
    echo "usage: scripts/release-check.sh <instagram.apk|.apkm|.xapk|.apks> [--write-version-json] [--beta]" >&2
    exit 1
fi

OUTDIR="$DIR/build/release"
if [ "$BETA" -eq 1 ]; then
    MANIFEST="version-beta.json"
    APK_NAME="feurstagram-beta.apk"
else
    MANIFEST="version.json"
    APK_NAME="feurstagram.apk"
fi
mkdir -p "$OUTDIR"
FAILED=0
fail() { echo "  FAIL $*"; FAILED=1; }
ok() { echo "  ok   $*"; }
warn() { echo "  warn $*"; }

SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
BUILD_TOOLS="$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1 || true)"
AAPT2="${BUILD_TOOLS}aapt2"
APKSIGNER="${BUILD_TOOLS}apksigner"
[ -x "$AAPT2" ] || { echo "aapt2 not found under $SDK/build-tools" >&2; exit 1; }

echo "==> [1/5] Instagram input"
BASE="$("$DIR/build.sh" "$APK" --merge-only | tail -1)"
INSTAGRAM="$("$AAPT2" dump badging "$BASE" 2>/dev/null | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1)"
[ -n "$INSTAGRAM" ] || { echo "cannot read the Instagram version of $BASE" >&2; exit 1; }
ok "Instagram $INSTAGRAM ($(basename "$BASE"))"

"$AAPT2" dump resources "$BASE" 2>/dev/null | sed -nE 's/^ +resource 0x[0-9a-f]+ id\/([A-Za-z0-9_]+).*/\1/p' | sort -u > "$OUTDIR/instagram-ids.txt"
MISSING_JSON="$(python3 - "$DIR/extensions/extension/src/main/java/com/feurstagram/extension/Ids.java" "$OUTDIR/instagram-ids.txt" <<'EOF'
import json, re, sys
source = open(sys.argv[1], encoding="utf-8").read()
names = dict(re.findall(r'static final String ([A-Z_]+) = "([a-z0-9_]+)";', source))
critical = set(re.findall(r'new Entry\(([A-Z_]+), "[^"]*", true\b', source))
present = set(open(sys.argv[2]).read().split())
missing = [{"name": names[c], "critical": c in critical} for c in names if names[c] not in present]
print(json.dumps(missing))
EOF
)"
python3 - "$MISSING_JSON" <<'EOF'
import json, sys
missing = json.loads(sys.argv[1])
if not missing:
    print("  ok   every view name of Ids.java exists in this Instagram build")
for m in missing:
    print(("  FAIL" if m["critical"] else "  warn") + f"   missing view id: {m['name']}" + (" (critical)" if m["critical"] else ""))
EOF
python3 -c "import json,sys; sys.exit(1 if any(m['critical'] for m in json.loads(sys.argv[1])) else 0)" "$MISSING_JSON" || FAILED=1

echo "==> [2/5] compatibility.json"
FEUR_NAME="$(sed -n 's/.*CURRENT_CUSTOM_VERSION_NAME = "\([^"]*\)".*/\1/p' extensions/extension/src/main/java/com/feurstagram/extension/UpdateChecker.java)"
FEUR_CODE="$(sed -n 's/.*CURRENT_CUSTOM_VERSION_CODE = \([0-9]*\);.*/\1/p' extensions/extension/src/main/java/com/feurstagram/extension/UpdateChecker.java)"
python3 - "$DIR/compatibility.json" "$INSTAGRAM" "$FEUR_NAME" "$MISSING_JSON" "$FAILED" <<'EOF'
import json, sys, datetime
path, instagram, feur, missing, failed = sys.argv[1], sys.argv[2], sys.argv[3], json.loads(sys.argv[4]), sys.argv[5] == "1"
data = json.load(open(path, encoding="utf-8"))
# A major compatibility change, said loudly: view ids that the previous reference
# build had and this one lost, or a status that got worse.
previous = next((e for e in reversed(data["tested"]) if e.get("instagram") != instagram), None)
status = "broken" if failed else ("partial" if missing else "ok")
if previous is not None:
    rank = {"ok": 0, "partial": 1, "broken": 2}
    lost = sorted(set(m["name"] for m in missing) - set(previous.get("missingResources") or []))
    worse = rank.get(status, 2) > rank.get(previous.get("status"), 0)
    if lost:
        print(f"  warn MAJOR compatibility change since Instagram {previous['instagram']}: lost {', '.join(lost)}")
    if worse:
        print(f"  warn MAJOR compatibility change: status {previous.get('status')} -> {status}")
    if lost or worse:
        print("  warn say it in the changelog, under \"Ce qui peut casser\"")
entry = next((e for e in data["tested"] if e.get("instagram") == instagram), None)
if entry is None:
    entry = {"instagram": instagram, "notes": "Patches apply; not yet tested on a device."}
    data["tested"].append(entry)
    print(f"  ok   added Instagram {instagram}")
else:
    print(f"  ok   updated Instagram {instagram}")
entry["feurstagram"] = feur
entry["date"] = datetime.date.today().isoformat()
entry["missingResources"] = [m["name"] for m in missing]
entry["status"] = status
json.dump(data, open(path, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
open(path, "a").write("\n")
EOF

echo "==> [3/5] Unit tests and patch compilation"
if "$DIR/gradlew" -p "$DIR" --console=plain -q :extensions:extension:testDebugUnitTest :patches:compileKotlin -x lint > "$OUTDIR/gradle.log" 2>&1; then
    ok "tests pass (report: extensions/extension/build/reports/tests/testDebugUnitTest/index.html)"
else
    fail "tests or compilation failed, see $OUTDIR/gradle.log"
    tail -30 "$OUTDIR/gradle.log"
    exit 1
fi

echo "==> [4/5] Build"
OUT="$OUTDIR/$APK_NAME"
REPORT="$OUTDIR/patch-report.json"
FEURSTAGRAM_OUT="$OUT" FEURSTAGRAM_REPORT="$REPORT" "$DIR/build.sh" "$APK" > "$OUTDIR/build.log" 2>&1 || { fail "build failed, see $OUTDIR/build.log"; exit 1; }
python3 - "$REPORT" "$DIR/patches/src/main/kotlin" <<'EOF' || FAILED=1
import json, pathlib, re, sys
report = json.load(open(sys.argv[1]))
applied = set(p if isinstance(p, str) else p.get("name") for p in report.get("appliedPatches", []))
expected = set()
for kt in pathlib.Path(sys.argv[2]).rglob("*.kt"):
    for m in re.finditer(r'(?:bytecodePatch|resourcePatch)\(\s*name = "([^"]+)",.*?default = (true|false)', kt.read_text(), re.S):
        if m.group(2) == "true":
            expected.add(m.group(1))
missing = sorted(expected - applied)
failed = report.get("failedPatches") or []
for name in sorted(applied):
    print(f"  ok   {name}")
for name in missing:
    print(f"  FAIL {name}: not applied")
for f in failed:
    print(f"  FAIL {f if isinstance(f, str) else f.get('name')}")
sys.exit(1 if (missing or failed or not report.get("success")) else 0)
EOF

echo "==> [5/5] Artifact"
CERT=""
if [ -x "$APKSIGNER" ]; then
    CERT="$("$APKSIGNER" verify --print-certs "$OUT" 2>/dev/null | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)"
    [ -n "$CERT" ] && ok "signature verifies (certificate $CERT)" || fail "signature does not verify"
fi
APK_SHA="$(sha256sum "$OUT" | cut -d' ' -f1)"
INPUT_SHA="$(sha256sum "$BASE" | cut -d' ' -f1)"
(cd "$OUTDIR" && sha256sum "$APK_NAME" > "$APK_NAME.sha256")
COMMIT="$(git rev-parse HEAD 2>/dev/null || echo unknown)"
DIRTY="$(git status --porcelain --untracked-files=no 2>/dev/null | head -1)"
python3 - "$OUTDIR/release-manifest.json" "$FEUR_NAME" "$FEUR_CODE" "$INSTAGRAM" "$INPUT_SHA" "$APK_SHA" "$(stat -c %s "$OUT")" "$CERT" "$COMMIT" "${DIRTY:+dirty}" "$REPORT" <<'EOF'
import json, sys, datetime
out, name, code, ig, in_sha, sha, size, cert, commit, dirty, report = sys.argv[1:12]
applied = json.load(open(report)).get("appliedPatches", [])
json.dump({
    "feurstagram": name,
    "versionCode": int(code),
    "instagram": ig,
    "inputSha256": in_sha,
    "sha256": sha,
    "size": int(size),
    "signingCertificateSha256": cert,
    "gitCommit": commit,
    "gitDirty": dirty == "dirty",
    "builtAt": datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds"),
    "patches": [p if isinstance(p, str) else p.get("name") for p in applied],
}, open(out, "w"), indent=2)
EOF
ok "sha256 $APK_SHA"
ok "manifest $OUTDIR/release-manifest.json"
[ -n "$DIRTY" ] && warn "uncommitted changes: commit before publishing so the build is traceable"

PUBLISHED_SHA="$(python3 -c "import json,sys;print(json.load(open(sys.argv[1])).get('sha256',''))" "$MANIFEST")"
MANIFEST_NAME="$(python3 -c "import json,sys;print(json.load(open(sys.argv[1])).get('versionName',''))" "$MANIFEST")"
if [ "$MANIFEST_NAME" != "$FEUR_NAME" ]; then
    fail "$MANIFEST describes $MANIFEST_NAME, this build is $FEUR_NAME (use --beta for a pre-release)"
fi
if [ "$PUBLISHED_SHA" != "$APK_SHA" ]; then
    if [ "$WRITE_VERSION_JSON" -eq 1 ]; then
        python3 - "$APK_SHA" "$MANIFEST" <<'EOF'
import json, sys
d = json.load(open(sys.argv[2], encoding="utf-8"))
order = ["versionCode", "versionName", "apkUrl", "sha256", "releaseNotes"]
d["sha256"] = sys.argv[1]
d = {k: d[k] for k in order if k in d} | {k: v for k, v in d.items() if k not in order}
open(sys.argv[2], "w", encoding="utf-8").write(json.dumps(d, ensure_ascii=False, indent=2) + "\n")
EOF
        ok "$MANIFEST sha256 updated"
        # The published artifacts, one line each, kept in the repository: what
        # to reinstall (and check against) to go back to an earlier version.
        python3 - "$DIR/release-history.json" "$OUTDIR/release-manifest.json" "$([ "$BETA" -eq 1 ] && echo beta || echo stable)" <<'EOF'
import json, os, sys
path, manifest, channel = sys.argv[1], json.load(open(sys.argv[2])), sys.argv[3]
history = json.load(open(path, encoding="utf-8")) if os.path.exists(path) else []
history = [h for h in history if not (h.get("feurstagram") == manifest["feurstagram"] and h.get("channel") == channel)]
history.insert(0, {
    "feurstagram": manifest["feurstagram"],
    "versionCode": manifest["versionCode"],
    "channel": channel,
    "instagram": manifest["instagram"],
    "sha256": manifest["sha256"],
    "gitCommit": manifest["gitCommit"],
    "builtAt": manifest["builtAt"],
})
open(path, "w", encoding="utf-8").write(json.dumps(history, ensure_ascii=False, indent=2) + "\n")
EOF
        ok "release-history.json updated"
    else
        warn "$MANIFEST sha256 differs from this build (rerun with --write-version-json before publishing)"
    fi
fi

if [ "$FAILED" -ne 0 ]; then
    echo "==> NOT releasable: see the FAIL lines above"
    exit 1
fi
echo "==> Releasable: upload $OUT, then $MANIFEST"
