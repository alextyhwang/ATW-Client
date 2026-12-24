//
// Everything that moves in the launcher's windows moves with this: a number on its way to another one, short and eased.
// Called again it turns around from where it is, so nobody has to wait for it. All of them share one clock, which runs only
// while something moves. The rules are in docs/UI_DESIGN.md.
//

#ifndef ATW_GUI_MOTION_H
#define ATW_GUI_MOTION_H

#include <QtGlobal>

#include <functional>

class Motion {
public:
    // In milliseconds: an answer to the hand, a change of state, another page.
    static constexpr int kQuick = 120, kShort = 180, kPage = 240, kLong = 280;
    enum class Curve { Out, Linear };

    // changed is called with each step, and has only to say what needs painting.
    explicit Motion(std::function<void()> changed) : changed(std::move(changed)) {}
    ~Motion();
    Q_DISABLE_COPY(Motion)

    // Goes there from wherever it is now. What is left of the way decides how long it takes. With less motion wanted in the
    // system, it is there at once.
    void to(qreal target, int ms, Curve curve = Curve::Out, std::function<void()> done = {});
    // Reaches a target that keeps moving on, always after this time.
    void follow(qreal target, int ms);
    void set(qreal value);

    qreal now() const { return value; }
    qreal target() const { return end; }
    bool moving() const { return running; }

    // The system's switch for less motion.
    static bool reduced();
    // cubic-bezier(.23,1,.32,1), nearly: for things arriving or answering.
    static qreal easeOut(qreal x) { return 1 - (1 - x) * (1 - x) * (1 - x); }
    // For things that go from one place to another.
    static qreal easeInOut(qreal x) { return x < 0.5 ? 4 * x * x * x : 1 - 4 * (1 - x) * (1 - x) * (1 - x); }

private:
    friend class MotionClock;
    void step(qreal ms);
    void start(qreal target, qreal ms, Curve curve);

    std::function<void()> changed, done;
    qreal value = 0, begin = 0, end = 0, time = 0, length = 1;
    Curve curve = Curve::Out;
    bool running = false;
};

#endif // ATW_GUI_MOTION_H
