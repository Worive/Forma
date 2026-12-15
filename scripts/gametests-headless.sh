#!/usr/bin/env bash
# Xvfb has no window manager to focus the game window, and Forma's editor ignores input while
# Display.isActive() is false, so the Xlib loop below keeps the largest window focused.
set -euo pipefail
cd "$(dirname "$0")/.."
selector=${1:?usage: scripts/gametests-headless.sh <selector> [gradle args]}
shift
case ${GAMETEST_JAVA:-8} in
    8) task=runClient ;;
    25) task=runClient25 ;;
    *) echo "GAMETEST_JAVA must be 8 or 25" >&2; exit 2 ;;
esac
display=:${GAMETEST_DISPLAY:-77}

Xvfb "$display" -screen 0 "${GAMETEST_SIZE:-1920x1080}x24" -nolisten tcp >/dev/null 2>&1 &
xvfb=$!
sleep 1
kill -0 "$xvfb" 2>/dev/null || { echo "Cannot start private Xvfb on $display" >&2; exit 1; }
python3 -I - "$display" <<'PY' &
import ctypes, sys, time
x = ctypes.cdll.LoadLibrary("libX11.so.6")
x.XOpenDisplay.restype = ctypes.c_void_p
d = ctypes.c_void_p(x.XOpenDisplay(sys.argv[1].encode()))
if not d: sys.exit("Cannot connect to private Xvfb")
ignore = ctypes.CFUNCTYPE(ctypes.c_int, ctypes.c_void_p, ctypes.c_void_p)(lambda a, b: 0)
x.XSetErrorHandler(ignore)
root = ctypes.c_ulong(x.XDefaultRootWindow(d))
class Attributes(ctypes.Structure):
    _fields_ = [("x", ctypes.c_int), ("y", ctypes.c_int), ("w", ctypes.c_int), ("h", ctypes.c_int),
                ("rest", ctypes.c_byte * 256)]
while True:
    parent, children, count = ctypes.c_ulong(), ctypes.POINTER(ctypes.c_ulong)(), ctypes.c_uint()
    x.XQueryTree(d, root, ctypes.byref(ctypes.c_ulong()), ctypes.byref(parent), ctypes.byref(children), ctypes.byref(count))
    largest, area = None, 0
    for i in range(count.value):
        a = Attributes()
        x.XGetWindowAttributes(d, ctypes.c_ulong(children[i]), ctypes.byref(a))
        if a.w * a.h > area:
            largest, area = children[i], a.w * a.h
    if largest:
        x.XSetInputFocus(d, ctypes.c_ulong(largest), 1, 0)
        x.XSync(d, 0)
    time.sleep(0.3)
PY
focus=$!
trap 'kill $focus $xvfb 2>/dev/null || true' EXIT
DISPLAY=$display WAYLAND_DISPLAY= ./gradlew "$task" -Pgametests="$selector" "$@"
