#include "motion.h"

#include <QBasicTimer>
#include <QCoreApplication>
#include <QElapsedTimer>
#include <QGuiApplication>
#include <QScreen>
#include <QTimerEvent>
#include <QVector>

#include "launch/launchshow.h"

class MotionClock : public QObject {
public:
    static MotionClock& instance() {
        static MotionClock* clock = new MotionClock(QCoreApplication::instance());
        return *clock;
    }

    void add(Motion* motion) {
        if (!moving.contains(motion))
            moving << motion;
        if (timer.isActive())
            return;
        // As often as the screen shows a picture.
        const QScreen* screen = QGuiApplication::primaryScreen();
        interval = qBound(6, screen && screen->refreshRate() > 1 ? int(1000 / screen->refreshRate()) : 16, 16);
        since.start();
        timer.start(interval, Qt::PreciseTimer, this);
    }

    void remove(Motion* motion) {
        moving.removeAll(motion);
        if (moving.isEmpty())
            timer.stop();
    }

protected:
    void timerEvent(QTimerEvent* event) override {
        if (event->timerId() != timer.timerId())
            return QObject::timerEvent(event);
        // Laying out a new page, or a processor busy with a download, makes a movement later but takes nothing out of it.
        const qreal passed = qMin<qreal>(since.nsecsElapsed() / 1e6, 2 * interval);
        since.start();
        const QVector<Motion*> all = moving;
        for (Motion* motion : all)
            if (moving.contains(motion))        // one may have ended another
                motion->step(passed);
    }

private:
    using QObject::QObject;

    QVector<Motion*> moving;
    QBasicTimer timer;
    QElapsedTimer since;
    int interval = 16;
};

Motion::~Motion() {
    if (running)
        MotionClock::instance().remove(this);
}

bool Motion::reduced() {
    return LaunchShow::reducedMotion();
}

void Motion::set(qreal to) {
    if (running) {
        running = false;
        MotionClock::instance().remove(this);
    }
    done = {};
    end = to;
    if (value == to)
        return;
    value = to;
    changed();
}

void Motion::to(qreal target, int ms, Curve how, std::function<void()> then) {
    if (running && target == end) {
        done = std::move(then);
        return;
    }
    if (target == value || reduced()) {
        set(target);
        if (then)
            then();
        return;
    }
    done = std::move(then);
    start(target, qMax<qreal>(40, ms * qMin<qreal>(1, qAbs(target - value))), how);
}

void Motion::follow(qreal target, int ms) {
    if (target == end)
        return;
    if (reduced())
        return set(target);
    start(target, ms, Curve::Linear);
}

void Motion::start(qreal target, qreal ms, Curve how) {
    begin = value;
    end = target;
    time = 0;
    length = ms;
    curve = how;
    running = true;
    MotionClock::instance().add(this);
}

void Motion::step(qreal ms) {
    time += ms;
    const qreal part = qMin<qreal>(1, time / length);
    value = begin + (end - begin) * (curve == Curve::Out ? easeOut(part) : part);
    if (part < 1)
        return changed();
    value = end;
    running = false;
    MotionClock::instance().remove(this);
    const std::function<void()> then = std::move(done);
    done = {};
    changed();
    if (then)
        then();
}
