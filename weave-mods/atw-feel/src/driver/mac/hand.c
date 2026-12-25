// Presses the mouse as macOS would, on order over loopback, and answers with the time (the counter behind System.nanoTime).
// Orders: L1 L0 R1 R0 as hand.py, C1 C0 holds Control, F1 clicks once, so that the game gets the keys. Every click goes to a place where the game's own window is on top, or nowhere.
#include <ApplicationServices/ApplicationServices.h>
#include <arpa/inet.h>
#include <time.h>
#include <unistd.h>
#include <pthread.h>
#include <stdatomic.h>
// M1 with a number: that many small movements a second, there and back or, below 0, always to the right, until 0 or 20 s have passed.
static atomic_int often, posted; static atomic_bool held; static atomic_ullong until;
static CGPoint spot, goal, start; static atomic_ullong left_at;     // a way from start to goal, and when it began
static const double WAY = 300e6;
static void* moving(void* none) {
    CGEventSourceRef from = CGEventSourceCreate(kCGEventSourceStateHIDSystemState); uint64_t next = 0; int way = 1;
    for (;;) {
        int n = often; if (n < 0) n = -n;
        if (left_at && !n) { n = 125; until = left_at + 400000000ull; } uint64_t now = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
        if (!n || (now > until && !left_at)) { often = 0; next = 0; usleep(2000); continue; }
        if (!next || now > next + 50000000) next = now;
        if (now < next) { if (next - now > 200000) usleep(50); continue; }
        next += 1000000000ull / n; way = often < 0 ? 1 : -way;
        if (left_at) {
            double part = (now - left_at) / WAY; if (part >= 1) { part = 1; left_at = 0; }
            spot = CGPointMake(start.x + (goal.x - start.x) * part, start.y + (goal.y - start.y) * part); way = -1;
        }
        CGPoint at = CGPointMake(spot.x + (way > 0), spot.y);
        CGEventRef e = CGEventCreateMouseEvent(from, held ? kCGEventLeftMouseDragged : kCGEventMouseMoved, at, kCGMouseButtonLeft);
        CGEventSetIntegerValueField(e, kCGMouseEventDeltaX, way); CGEventPost(kCGHIDEventTap, e); CFRelease(e); posted++;
    }
    return none;
}
// The windows from the front, and the game's own among them.
static struct { CGRect r; bool ours; } w[256]; static int windows; static CGRect big;
static bool look(void) {
    windows = 0; big = CGRectZero;
    CFArrayRef all = CGWindowListCopyWindowInfo(kCGWindowListOptionOnScreenOnly, kCGNullWindowID);
    for (CFIndex i = 0; all && i < CFArrayGetCount(all) && windows < 256; i++) {
        CFDictionaryRef one = CFArrayGetValueAtIndex(all, i); int layer = 0; char name[64] = ""; int n = windows;
        CFNumberGetValue(CFDictionaryGetValue(one, kCGWindowLayer), kCFNumberIntType, &layer);
        CGRectMakeWithDictionaryRepresentation(CFDictionaryGetValue(one, kCGWindowBounds), &w[n].r);
        CFStringRef owner = CFDictionaryGetValue(one, kCGWindowOwnerName); if (owner) CFStringGetCString(owner, name, sizeof name, kCFStringEncodingUTF8);
        if (layer > 2000000000) continue;       // the pointer itself
        w[n].ours = !layer && w[n].r.size.width > 400 && (!strcmp(name, "ATW Client") || !strcmp(name, "java"));
        if (w[n].ours && !big.size.width) big = w[n].r;
        windows++;
    }
    if (all) CFRelease(all);
    return big.size.width > 0;
}
// Whether the game's window is on top there, dialogs of the system counted, with 8 points of room to them.
static bool ours(CGPoint p) {
    for (int i = 0; i < windows; i++) if (CGRectContainsPoint(CGRectInset(w[i].r, w[i].ours ? 0 : -8, w[i].ours ? 0 : -8), p)) return w[i].ours;
    return false;
}
// Such a place, or false: then nothing is clicked.
static bool game(CGPoint* at) {
    for (int k = 0; look() && k < 40; k++) {
        CGPoint p = {big.origin.x + big.size.width * (.12 + .19 * (k % 5)), big.origin.y + big.size.height * (.82 - .08 * (k / 5))};
        if (ours(p)) { *at = p; return true; }
    }
    return false;
}
int main(void) {
    pthread_t t; pthread_create(&t, NULL, moving, NULL); int s = socket(AF_INET, SOCK_DGRAM, 0); struct sockaddr_in me = {.sin_family = AF_INET, .sin_port = htons(25577)}; me.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    if (bind(s, (void*)&me, sizeof me)) return 1;
    bool control = false, shift = false, placed = false; CGEventSourceRef from = CGEventSourceCreate(kCGEventSourceStateHIDSystemState);
    for (;;) {
        unsigned char d[64]; struct sockaddr_in who; socklen_t n = sizeof who;
        if (recvfrom(s, d, sizeof d, 0, (void*)&who, &n) < 18) continue;
        int x, y; memcpy(&x, d + 10, 4); memcpy(&y, d + 14, 4); CGPoint at = spot;
        if (d[0] == 'P' || d[0] == 'D') {
            // A place in the picture, in ten thousandths, or the way there in 300 ms. The title has 28 points.
            bool there = look(); x = (int)ntohl(x); y = (int)ntohl(y); at = CGPointMake(big.origin.x + big.size.width * x / 10000, big.origin.y + 28 + (big.size.height - 28) * y / 10000);
            if (!there || !ours(at)) { int64_t no = -1; sendto(s, &no, 8, 0, (void*)&who, n); continue; }
            uint64_t now = clock_gettime_nsec_np(CLOCK_UPTIME_RAW); placed = true;
            if (d[0] == 'D') { start = spot; goal = at; left_at = now; }
            else { spot = at; CGEventRef e = CGEventCreateMouseEvent(from, kCGEventMouseMoved, at, kCGMouseButtonLeft); CGEventPost(kCGHIDEventTap, e); CFRelease(e); }
            now = CFSwapInt64HostToBig(now); sendto(s, &now, 8, 0, (void*)&who, n); continue;
        }
        if (d[0] == 'W') {
            // The window's lower right corner, 120 and 90 points inwards.
            bool there = look(); CGPoint corner = CGPointMake(CGRectGetMaxX(big) - 3, CGRectGetMaxY(big) - 3), end = CGPointMake(corner.x - 120, corner.y - 90);
            if (!there || !ours(corner)) { int64_t no = -1; sendto(s, &no, 8, 0, (void*)&who, n); continue; }
            uint64_t now = CFSwapInt64HostToBig(clock_gettime_nsec_np(CLOCK_UPTIME_RAW)); sendto(s, &now, 8, 0, (void*)&who, n);
            CGEventRef e = CGEventCreateMouseEvent(from, kCGEventMouseMoved, corner, kCGMouseButtonLeft); CGEventPost(kCGHIDEventTap, e); CFRelease(e); usleep(100000);
            e = CGEventCreateMouseEvent(from, kCGEventLeftMouseDown, corner, kCGMouseButtonLeft); CGEventPost(kCGHIDEventTap, e); CFRelease(e);
            spot = start = corner; goal = end; held = true; left_at = clock_gettime_nsec_np(CLOCK_UPTIME_RAW); usleep(400000);
            e = CGEventCreateMouseEvent(from, kCGEventLeftMouseUp, end, kCGMouseButtonLeft); CGEventPost(kCGHIDEventTap, e); CFRelease(e); held = false; placed = false; continue;
        }
        if (d[0] == 'F') placed = false;
        if (placed && (d[0] == 'L' || d[0] == 'R')) { if (d[1] == '1' && !(look() && ours(at))) { int64_t no = -1; sendto(s, &no, 8, 0, (void*)&who, n); continue; } }
        else if (d[0] != 'C' && d[0] != 'S' && d[0] != 'M' && !game(&at)) {
            if (d[1] == '1') { int64_t no = -1; sendto(s, &no, 8, 0, (void*)&who, n); continue; }
            CGEventRef now = CGEventCreate(NULL); at = CGEventGetLocation(now); CFRelease(now);      // let go in any case
        }
        spot = at; bool down = d[1] == '1'; CGEventFlags flags = control ? kCGEventFlagMaskControl | 0x1 : 0;
        uint64_t time = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
        if (d[0] == 'M') { static uint64_t began; if (often) printf("posted %.0f movements a second\n", posted / ((time - began) / 1e9)); fflush(stdout); posted = 0; began = time; until = time + 20000000000ull; often = x = (int)ntohl(x); }
        else if (d[0] == 'C') { control = down; CGEventRef e = CGEventCreateKeyboardEvent(from, 59, down); CGEventSetFlags(e, down ? kCGEventFlagMaskControl | 0x1 : 0); CGEventPost(kCGHIDEventTap, e); CFRelease(e); }
        else if (d[0] == 'S') { shift = down; CGEventRef e = CGEventCreateKeyboardEvent(from, 56, down); CGEventSetFlags(e, down ? kCGEventFlagMaskShift | 0x2 : 0); CGEventPost(kCGHIDEventTap, e); CFRelease(e); }
        else if (d[0] == 'F') for (int k = 0; k < 2; k++) { CGEventRef e = CGEventCreateMouseEvent(from, k ? kCGEventLeftMouseUp : kCGEventLeftMouseDown, at, kCGMouseButtonLeft); CGEventPost(kCGHIDEventTap, e); CFRelease(e); usleep(60000); }
        else {
            bool left = d[0] == 'L'; if (left) held = down; CGEventRef e = CGEventCreateMouseEvent(from, left ? down ? kCGEventLeftMouseDown : kCGEventLeftMouseUp : down ? kCGEventRightMouseDown : kCGEventRightMouseUp, at, left ? kCGMouseButtonLeft : kCGMouseButtonRight);
            if (control) CGEventSetFlags(e, flags); if (shift) CGEventSetFlags(e, kCGEventFlagMaskShift | 0x2);
            // How long macOS itself needs until it counts the click. That part of a delay is not the game's.
            uint32_t was = CGEventSourceCounterForEventType(kCGEventSourceStateHIDSystemState, kCGEventLeftMouseDown);
            CGEventPost(kCGHIDEventTap, e); CFRelease(e);
            if (left && down) {
                while (CGEventSourceCounterForEventType(kCGEventSourceStateHIDSystemState, kCGEventLeftMouseDown) == was && clock_gettime_nsec_np(CLOCK_UPTIME_RAW) - time < 600000000ull) usleep(200);
                printf("click counted by macOS after %.1f ms, movements asked for %d\n", (clock_gettime_nsec_np(CLOCK_UPTIME_RAW) - time) / 1e6, (int)often); fflush(stdout);
            }
        }
        uint64_t big = CFSwapInt64HostToBig(time); sendto(s, &big, 8, 0, (void*)&who, n);
    }
}
