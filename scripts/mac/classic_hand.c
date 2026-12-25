// For classic_measure.py: a real mouse, as macOS sees one. clang -framework ApplicationServices. Has to be started over SSH or by a program that may post events.
// move X Y | click X Y | right X Y | wheel LINES | turn POINTS TIMES_A_SECOND | where       places are points of the screen
#include <ApplicationServices/ApplicationServices.h>
#include <time.h>
#include <unistd.h>

static CGEventSourceRef from;

static CGPoint where(void) {
    CGEventRef now = CGEventCreate(NULL);
    CGPoint at = CGEventGetLocation(now);
    CFRelease(now);
    return at;
}

static void post(CGEventType type, CGPoint at, CGMouseButton button, int across) {
    CGEventRef event = CGEventCreateMouseEvent(from, type, at, button);
    CGEventSetIntegerValueField(event, kCGMouseEventDeltaX, across);
    CGEventPost(kCGHIDEventTap, event);
    CFRelease(event);
}

int main(int count, char** words) {
    if (count < 2) return 2;
    from = CGEventSourceCreate(kCGEventSourceStateHIDSystemState);
    const char* what = words[1];
    double a = count > 2 ? atof(words[2]) : 0, b = count > 3 ? atof(words[3]) : 0;
    if (!strcmp(what, "move") || !strcmp(what, "click") || !strcmp(what, "right")) {
        CGPoint at = {a, b};
        post(kCGEventMouseMoved, at, kCGMouseButtonLeft, 1);
        usleep(150000);
        if (strcmp(what, "move")) {
            bool left = !strcmp(what, "click");
            post(left ? kCGEventLeftMouseDown : kCGEventRightMouseDown, at, left ? kCGMouseButtonLeft : kCGMouseButtonRight, 0);
            usleep(60000);
            post(left ? kCGEventLeftMouseUp : kCGEventRightMouseUp, at, left ? kCGMouseButtonLeft : kCGMouseButtonRight, 0);
        }
    } else if (!strcmp(what, "wheel")) {
        CGEventRef event = CGEventCreateScrollWheelEvent(from, kCGScrollEventUnitLine, 1, (int)a);
        CGEventPost(kCGHIDEventTap, event);
        CFRelease(event);
    } else if (!strcmp(what, "turn")) {
        CGPoint at = where();
        uint64_t next = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
        for (int i = 0; i < abs((int)a); i++) {
            while (clock_gettime_nsec_np(CLOCK_UPTIME_RAW) < next) usleep(30);
            next += (uint64_t)(1e9 / b);
            post(kCGEventMouseMoved, at, kCGMouseButtonLeft, a < 0 ? -1 : 1);
        }
    }
    usleep(100000);
    CGPoint at = where();
    printf("%.1f %.1f\n", at.x, at.y);
    return 0;
}
