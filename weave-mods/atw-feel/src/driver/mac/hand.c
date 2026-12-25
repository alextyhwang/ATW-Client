// Presses the mouse as macOS would, on order over loopback, and answers with the time (the counter behind System.nanoTime).
// Orders: L1 L0 R1 R0 as hand.py, C1 C0 holds Control, F0 clicks once at the given point of the screen. The rest goes where the pointer is.
#include <ApplicationServices/ApplicationServices.h>
#include <arpa/inet.h>
#include <time.h>
#include <unistd.h>
int main(void) {
    int s = socket(AF_INET, SOCK_DGRAM, 0); struct sockaddr_in me = {.sin_family = AF_INET, .sin_port = htons(25577)}; me.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    if (bind(s, (void*)&me, sizeof me)) return 1;
    bool control = false; CGEventSourceRef from = CGEventSourceCreate(kCGEventSourceStateHIDSystemState);
    for (;;) {
        unsigned char d[64]; struct sockaddr_in who; socklen_t n = sizeof who;
        if (recvfrom(s, d, sizeof d, 0, (void*)&who, &n) < 18) continue;
        int x, y; memcpy(&x, d + 10, 4); memcpy(&y, d + 14, 4); CGPoint at = {(int)ntohl(x), (int)ntohl(y)};
        if (d[0] != 'F') { CGEventRef now = CGEventCreate(NULL); at = CGEventGetLocation(now); CFRelease(now); }
        bool down = d[1] == '1'; CGEventFlags held = control ? kCGEventFlagMaskControl | 0x1 : 0;
        uint64_t time = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
        if (d[0] == 'C') { control = down; CGEventRef e = CGEventCreateKeyboardEvent(from, 59, down); CGEventSetFlags(e, down ? kCGEventFlagMaskControl | 0x1 : 0); CGEventPost(kCGHIDEventTap, e); CFRelease(e); }
        else if (d[0] == 'F') for (int k = 0; k < 2; k++) { CGEventRef e = CGEventCreateMouseEvent(from, k ? kCGEventLeftMouseUp : kCGEventLeftMouseDown, at, kCGMouseButtonLeft); CGEventPost(kCGHIDEventTap, e); CFRelease(e); usleep(60000); }
        else {
            bool left = d[0] == 'L'; CGEventRef e = CGEventCreateMouseEvent(from, left ? down ? kCGEventLeftMouseDown : kCGEventLeftMouseUp : down ? kCGEventRightMouseDown : kCGEventRightMouseUp, at, left ? kCGMouseButtonLeft : kCGMouseButtonRight);
            CGEventSetFlags(e, held); CGEventPost(kCGHIDEventTap, e); CFRelease(e);
        }
        uint64_t big = CFSwapInt64HostToBig(time); sendto(s, &big, 8, 0, (void*)&who, n);
    }
}
