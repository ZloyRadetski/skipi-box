#!/bin/bash
# Behavioural tests of packaging/linux/build-appimage.sh: it packs an application directory that holds
# what jpackage produces today and refuses one without the launcher or the Core library.
set -u
here="$(cd "$(dirname "$0")" && pwd)"
build="$here/../linux/build-appimage.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

# Stands in for appimagetool: writes the output file it is asked for.
printf '#!/bin/sh\n: > "$2"\n' > "$work/appimagetool"
chmod +x "$work/appimagetool"

app_dir() { # app_dir <name>: an application directory; hev is not in it, SKIPI Core carries it
  mkdir -p "$work/$1/bin" "$work/$1/lib/app/resources"
  printf '#!/bin/sh\n' > "$work/$1/bin/SKIPI"
  chmod +x "$work/$1/bin/SKIPI"
  : > "$work/$1/lib/app/resources/libskipicore.so"
  echo "$work/$1"
}

expect() { # expect <name> <expected-exit> <app-dir>
  local name="$1" want="$2" got
  APPIMAGETOOL="$work/appimagetool" bash "$build" "$3" "$work/out.AppImage" >"$work/log" 2>&1
  got=$?
  if [ "$got" -ne "$want" ]; then
    echo "FAIL: $name (exit $got, wanted $want)"; cat "$work/log"; failures=$((failures + 1))
  else
    echo "ok:   $name"
  fi
}

expect "a complete application directory is packed" 0 "$(app_dir full)"
no_core="$(app_dir no-core)"; rm "$no_core/lib/app/resources/libskipicore.so"
expect "a directory without the Core library is refused" 1 "$no_core"
no_launcher="$(app_dir no-launcher)"; rm "$no_launcher/bin/SKIPI"
expect "a directory without the launcher is refused" 1 "$no_launcher"

# AppRun: glibc arenas are capped before the JVM starts its threads, unless the person chose a limit.
apprun_dir="$work/apprun"
mkdir -p "$apprun_dir/SKIPI/bin"
cp "$here/../linux/AppRun" "$apprun_dir/AppRun"
printf '#!/bin/sh\necho "arenas=${MALLOC_ARENA_MAX:-unset} args=$*"\n' > "$apprun_dir/SKIPI/bin/SKIPI"
chmod +x "$apprun_dir/AppRun" "$apprun_dir/SKIPI/bin/SKIPI"
check_apprun() { # check_apprun <name> <expected-output> [env...]
  local name="$1" want="$2" got; shift 2
  got="$(env -u MALLOC_ARENA_MAX "$@" "$apprun_dir/AppRun" --hidden)"
  if [ "$got" != "$want" ]; then
    echo "FAIL: $name (got '$got', wanted '$want')"; failures=$((failures + 1))
  else
    echo "ok:   $name"
  fi
}
check_apprun "AppRun caps malloc arenas at two" "arenas=2 args=--hidden"
check_apprun "AppRun keeps the person's own arena limit" "arenas=8 args=--hidden" MALLOC_ARENA_MAX=8

exit $((failures > 0))
