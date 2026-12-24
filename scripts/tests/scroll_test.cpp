// Made-up turns of the wheel through the launcher's own scrolling. Fingers move a list at once and exactly, a notch eases to where Qt would jump.
#include <QApplication>
#include <QElapsedTimer>
#include <QScrollArea>
#include <QScrollBar>
#include <QWheelEvent>
#include <cstdio>

#include "gui/widgets/smoothscroll.h"

static int bad = 0;
static quint64 now = 10000;

static void same(const char* what, int is, int wanted) {
    std::printf("%s %s: %d%s\n", is == wanted ? "ok  " : "BAD ", what, is, is == wanted ? "" : qPrintable(QStringLiteral(", wanted %1").arg(wanted)));
    bad += is != wanted;
}

static void turn(QWidget* on, int pixels, int units, int after = 8, Qt::ScrollPhase phase = Qt::ScrollUpdate) {
    QWheelEvent event(QPointF(5, 5), on->mapToGlobal(QPointF(5, 5)), QPoint(0, pixels), QPoint(0, units), Qt::NoButton, Qt::NoModifier, phase, false);
    event.setTimestamp(now += after);
    QApplication::sendEvent(on, &event);
}

static void wait(int ms) {
    QElapsedTimer time;
    time.start();
    while (time.elapsed() < ms)
        QApplication::processEvents(QEventLoop::AllEvents, 5);
}

int main(int argc, char** argv) {
    QApplication app(argc, argv);
    SmoothScroll::install(app, false);
    QScrollArea area;
    auto* page = new QWidget();
    page->setFixedSize(200, 5000);
    area.setWidget(page);
    area.resize(220, 300);
    area.show();
    QScrollBar* bar = area.verticalScrollBar();
    QWidget* view = area.viewport();

    int sent = 0;
    for (int step : {1, 2, 5, 12, 25, 40, 31, 22, 14, 9, 5, 3, 2, 1, 1}) {
        turn(view, -step, -2 * step);
        sent += step;
        if (bar->value() != sent)
            same("fingers, at once", bar->value(), sent);
    }
    same("fingers, in all", bar->value(), 173);
    wait(250);
    same("nothing runs on", bar->value(), 173);

    bar->setValue(0);
    turn(view, 0, -120, 900, Qt::NoScrollPhase);
    same("a notch does not jump", bar->value(), 0);
    wait(60);
    const int middle = bar->value();
    same("it is on its way", middle > 0 && middle < 60, 1);
    turn(view, 0, -120, 50, Qt::NoScrollPhase);
    wait(260);
    same("two notches", bar->value(), 2 * bar->singleStep() * QApplication::wheelScrollLines());

    bar->setValue(0);
    for (int i = 0; i < 10; ++i)
        turn(view, 0, -7, i ? 8 : 900, Qt::NoScrollPhase);
    same("a touchpad that sends parts of a notch", bar->value(), 35);
    turn(view, 0, -120, 8, Qt::NoScrollPhase);
    same("and a whole one among them", bar->value(), 95);

    turn(view, 0, -120, 900, Qt::NoScrollPhase);
    wait(40);
    bar->setValue(1000);
    wait(250);
    same("whoever moves it has the last word", bar->value(), 1000);

    double rest = 0;
    int rows = 0;
    for (int i = 0; i < 10; ++i) {
        QWheelEvent event(QPointF(), QPointF(), QPoint(0, -10), QPoint(0, -20), Qt::NoButton, Qt::NoModifier, Qt::ScrollUpdate, false);
        event.setTimestamp(now += 8);
        rows += SmoothScroll::rows(&event, 30, rest);
    }
    same("whole rows wait for enough", rows, -3);
    return bad ? 1 : 0;
}
