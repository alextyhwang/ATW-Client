"""Presses and moves the mouse for a test game on Linux through the X server's own test input, on order over loopback, and answers with the time (System.nanoTime)."""
import ctypes, os, socket, struct, threading, time
X, T = ctypes.CDLL('libX11.so.6'), ctypes.CDLL('libXtst.so.6'); X.XInitThreads(); X.XOpenDisplay.restype = ctypes.c_void_p
D = ctypes.c_void_p(X.XOpenDisplay(None)); L = ctypes.c_ulong; lock = threading.Lock(); X.XDefaultRootWindow.restype = L; ROOT = L(X.XDefaultRootWindow(D))
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.bind(('127.0.0.1', 25577))
spot, often, until, way, sent = [400, 300], 0, 0, None, 0
def window():
    """The picture's place and size: the window that has the keys."""
    w, r = L(), ctypes.c_int(); X.XGetInputFocus(D, ctypes.byref(w), ctypes.byref(r)); a = [ctypes.c_int() for _ in range(4)]; b = [ctypes.c_uint() for _ in range(4)]; root, child = L(), L()
    if w.value < 2: return None
    X.XGetGeometry(D, w, ctypes.byref(root), ctypes.byref(a[0]), ctypes.byref(a[1]), *[ctypes.byref(q) for q in b]); X.XTranslateCoordinates(D, w, ROOT, 0, 0, ctypes.byref(a[2]), ctypes.byref(a[3]), ctypes.byref(child))
    return a[2].value, a[3].value, b[0].value, b[1].value
def to(x, y): T.XTestFakeMotionEvent(D, -1, int(x), int(y), L(0))
def moving():
    global often, way, spot, sent
    side = 0; due = time.perf_counter()
    while True:
        now = time.perf_counter(); n = often if now < until else 0
        if way and not n: n = 125
        if not n: due = now; time.sleep(.002); continue
        if now - due > .1: due = now
        with lock:
            while due <= now:
                due += 1 / n; side = -side or 1; sent += 1
                if way:
                    p = min(1, (now - way[2]) / .3); spot = [way[0][i] + (way[1][i] - way[0][i]) * p for i in (0, 1)]; to(*spot)
                    if p == 1: way = None
                else: T.XTestFakeRelativeMotionEvent(D, side, 0, L(0))
            X.XFlush(D)
        time.sleep(.0002)
threading.Thread(target=moving, daemon=True).start()
while True:
    d, who = s.recvfrom(64); what, _, x, y = d[:2], *struct.unpack('>qii', d[2:18]); at = time.monotonic_ns(); ok = True; down = int(what[1:] == b'1')
    with lock:
        if what[:1] in b'LR': T.XTestFakeButtonEvent(D, 1 if what[:1] == b'L' else 3, down, L(0))
        elif what[:1] == b'S': T.XTestFakeKeyEvent(D, X.XKeysymToKeycode(D, L(0xffe1)), down, L(0))
        elif what[:1] == b'F':
            r = window(); ok = bool(r)
            if r: spot = [r[0] + r[2] // 2, r[1] + r[3] // 2]; to(*spot)
        elif what[:1] in b'PD':
            r = window(); ok = bool(r)
            if r:
                goal = [r[0] + r[2] * x / 10000, r[1] + r[3] * y / 10000]
                if what[:1] == b'P': spot = goal; to(*goal)
                else: way = (list(spot), goal, time.perf_counter())
        elif what[:1] == b'M':
            if not x: print('moved', sent, flush=True)
            sent = 0; often = abs(x); until = time.perf_counter() + 20
        X.XFlush(D)
    s.sendto(struct.pack('>q', at if ok else -1), who)
