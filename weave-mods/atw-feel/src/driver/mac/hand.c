// Presses the mouse as macOS would, on order over loopback, and answers with the time (the counter behind System.nanoTime).
// Orders: L1 L0 R1 R0 as hand.py, C1 C0 holds Control, F1 clicks once, so that the game gets the keys. Every click goes to a place where the game's own window is on top, or nowhere.
#include <ApplicationServices/ApplicationServices.h>
#include <arpa/inet.h>
#include <time.h>
#include <unistd.h>
#include <pthread.h>
#include <stdatomic.h>
// M1 with a number: that many small movements a second, there and back or, below 0, always to the right, until 0 or 20 s have passed.
static atomic_int often; static atomic_bool held; static atomic_ullong until;
static CGPoint spot;
static void* moving(void* none) {
    CGEventSourceRef from = CGEventSourceCreate(kCGEventSourceStateHIDSystemState); uint64_t next = 0; int way = 1;
    for (;;) {
        int n = often; if (n < 0) n = -n; uint64_t now = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
        if (!n || now > until) { often = 0; next = 0; usleep(2000); continue; }
        if (!next || now > next + 50000000) next = now;
        if (now < next) { if (next - now > 200000) usleep(50); continue; }
        next += 1000000000ull / n; way = often < 0 ? 1 : -way;
        CGPoint at = spot;
        CGEventRef e = CGEventCreateMouseEvent(from, held ? kCGEventLeftMouseDragged : kCGEventMouseMoved, at, kCGMouseButtonLeft);
        CGEventSetIntegerValueField(e, kCGMouseEventDeltaX, way); CGEventPost(kCGHIDEventTap, e); CFRelease(e);
    }
    return none;
}
// A place where the game's own window is on top of everything, dialogs of the system too. False if there is none: then nothing is clicked.
static bool game(CGPoint* at) {
    struct { CGRect r; bool ours; } w[256]; int n = 0; CGRect big = {};
    CFArrayRef all = CGWindowListCopyWindowInfo(kCGWindowListOptionOnScreenOnly, kCGNullWindowID);
    for (CFIndex i = 0; all && i < CFArrayGetCount(all) && n < 256; i++) {
        CFDictionaryRef one = CFArrayGetValueAtIndex(all, i); int layer = 0; char name[64] = "";
        CFNumberGetValue(CFDictionaryGetValue(one, kCGWindowLayer), kCFNumberIntType, &layer);
        CGRectMakeWithDictionaryRepresentation(CFDictionaryGetValue(one, kCGWindowBounds), &w[n].r);
        CFStringRef owner = CFDictionaryGetValue(one, kCGWindowOwnerName); if (owner) CFStringGetCString(owner, name, sizeof name, kCFStringEncodingUTF8);
        if (layer > 2000000000) continue;       // the pointer itself
        w[n].ours = !layer && w[n].r.size.width > 600 && (!strcmp(name, "ATW Client") || !strcmp(name, "java"));
        if (w[n].ours && !big.size.width) big = w[n].r;
        n++;
    }
    if (all) CFRelease(all);
    if (!big.size.width) return false;
    for (int k = 0; k < 40; k++) {
        CGPoint p = {big.origin.x + big.size.width * (.12 + .19 * (k % 5)), big.origin.y + big.size.height * (.82 - .08 * (k / 5))}; int i = 0;
        // 20 points of room to whatever lies above.
        while (i < n && !CGRectContainsPoint(CGRectInset(w[i].r, w[i].ours ? 0 : -20, w[i].ours ? 0 : -20), p)) i++;
        if (i < n && w[i].ours) { *at = p; return true; }
    }
    return false;
}
int main(void) {
    pthread_t t; pthread_create(&t, NULL, moving, NULL); int s = socket(AF_INET, SOCK_DGRAM, 0); struct sockaddr_in me = {.sin_family = AF_INET, .sin_port = htons(25577)}; me.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    if (bind(s, (void*)&me, sizeof me)) return 1;
    bool control = false; CGEventSourceRef from = CGEventSourceCreate(kCGEventSourceStateHIDSystemState);
    for (;;) {
        unsigned char d[64]; struct sockaddr_in who; socklen_t n = sizeof who;
        if (recvfrom(s, d, sizeof d, 0, (void*)&who, &n) < 18) continue;
        int x, y; memcpy(&x, d + 10, 4); memcpy(&y, d + 14, 4); CGPoint at = spot;
        if (d[0] != 'C' && d[0] != 'M' && !game(&at)) {
            if (d[1] == '1') { int64_t no = -1; sendto(s, &no, 8, 0, (void*)&who, n); continue; }
            CGEventRef now = CGEventCreate(NULL); at = CGEventGetLocation(now); CFRelease(now);      // let go in any case
        }
        spot = at; bool down = d[1] == '1'; CGEventFlags flags = control ? kCGEventFlagMaskControl | 0x1 : 0;
        uint64_t time = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
        if (d[0] == 'M') { until = time + 20000000000ull; often = x = (int)ntohl(x); }
        else if (d[0] == 'C') { control = down; CGEventRef e = CGEventCreateKeyboardEvent(from, 59, down); CGEventSetFlags(e, down ? kCGEventFlagMaskControl | 0x1 : 0); CGEventPost(kCGHIDEventTap, e); CFRelease(e); }
        else if (d[0] == 'F') for (int k = 0; k < 2; k++) { CGEventRef e = CGEventCreateMouseEvent(from, k ? kCGEventLeftMouseUp : kCGEventLeftMouseDown, at, kCGMouseButtonLeft); CGEventPost(kCGHIDEventTap, e); CFRelease(e); usleep(60000); }
        else {
            bool left = d[0] == 'L'; if (left) held = down; CGEventRef e = CGEventCreateMouseEvent(from, left ? down ? kCGEventLeftMouseDown : kCGEventLeftMouseUp : down ? kCGEventRightMouseDown : kCGEventRightMouseUp, at, left ? kCGMouseButtonLeft : kCGMouseButtonRight);
            if (control) CGEventSetFlags(e, flags); CGEventPost(kCGHIDEventTap, e); CFRelease(e);
        }
        uint64_t big = CFSwapInt64HostToBig(time); sendto(s, &big, 8, 0, (void*)&who, n);
    }
}
