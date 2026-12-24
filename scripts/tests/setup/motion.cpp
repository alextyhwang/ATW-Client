// How long the setup's and the launcher's movements take to paint, in the real window without a screen.
//   setup_motion [WIDTHxHEIGHT] [REPEATS] [ONLY] [PICTURES]    with QT_SCALE_FACTOR=2 for a screen at 200 %
// ONLY names some of the movements by a word in them (page|card|download|packs|launcher); "" are all, "+page" also tells what paints.
// For each movement: the paint events, in processor time of the window's thread and ("clock") as they were on the clock, with what other programs took
// from them; everything the window's thread did for a frame, and the pauses between two of them.
// "late" are the moments in which the window's thread did not come to a timer of 8 ms for longer than two pictures of the screen: a frame was lost.
// With ATW_BUSY=N in the environment, N threads unpack, check and write files meanwhile, as an install does. Then only that counts: one in a
// hundred at most.
// Ends with 1 when the slowest hundredth of the paint events needs more than kMost. PICTURES gets a few frames of each.
#include <QAbstractButton>
#include <QApplication>
#include <QCryptographicHash>
#include <QDir>
#include <QElapsedTimer>
#include <QEventLoop>
#include <QHoverEvent>
#include <QMap>
#include <QPaintEvent>
#include <QPainter>
#include <QPointer>
#include <QTabBar>
#include <QThread>
#include <QTextStream>
#include <QTimer>

#include <algorithm>
#include <atomic>
#include <cstdlib>
#include <functional>
#include <memory>
#include <thread>
#include <vector>

#ifdef Q_OS_WIN
#include <windows.h>
#else
#include <time.h>
#endif

#include "gui/mainwindow.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/setupcards.h"
#include "package.h"
#include "shop.h"
#include "store.h"

static constexpr double kMost = 4;      // ms

// What an install does to a computer, for as long as it lives.
class Busy {
public:
    explicit Busy(int count) {
        for (int i = 0; i < count; ++i)
            threads.emplace_back([this, i]() {
                QByteArray data(4 << 20, 0);
                for (int k = 0; k < data.size(); ++k)
                    data[k] = char((k * 31 + (k >> 9) * 7) & 63);
                const QByteArray packed = qCompress(data, 1);
                QFile file(Package::path(QStringLiteral("busy-%1").arg(i)));
                while (!stop) {
                    const QByteArray unpacked = qUncompress(packed);
                    QCryptographicHash::hash(unpacked, QCryptographicHash::Sha1);
                    if (file.open(QIODevice::WriteOnly)) {
                        file.write(unpacked);
                        file.close();
                    }
                }
                file.remove();
            });
    }
    ~Busy() {
        stop = true;
        for (std::thread& thread : threads)
            thread.join();
    }

private:
    std::atomic<bool> stop{false};
    std::vector<std::thread> threads;
};

// Processor time of this thread, in milliseconds.
static double ownTime() {
#ifdef Q_OS_WIN
    // In steps of a clock that has to be compared with the ordinary one first.
    static const double each = []() {
        QElapsedTimer timer;
        ULONG64 from = 0, to = 0;
        QueryThreadCycleTime(GetCurrentThread(), &from);
        timer.start();
        while (timer.elapsed() < 200) {}
        QueryThreadCycleTime(GetCurrentThread(), &to);
        return timer.nsecsElapsed() / 1e6 / double(to - from);
    }();
    ULONG64 now = 0;
    QueryThreadCycleTime(GetCurrentThread(), &now);
    return now * each;
#else
    timespec now;
    clock_gettime(CLOCK_THREAD_CPUTIME_ID, &now);
    return now.tv_sec * 1e3 + now.tv_nsec / 1e6;
#endif
}

// Times what the window's thread does.
class Watched : public QApplication {
public:
    using QApplication::QApplication;
    struct Frame { double at, paint, clock, work; QString painters; };
    QVector<Frame> frames;
    double worst = 0;       // the longest single event while something moves, and whose it was
    QString whose;
    bool watching = false;
    QMap<QString, double> painters;
    std::function<void()> afterFrame;

    void begin() { frames.clear(); worst = work = 0; clock.start(); watching = true; }
    QVector<Frame> end() { watching = false; return frames; }

    bool notify(QObject* receiver, QEvent* event) override {
        // Other threads have their own events; only this one paints.
        if (QThread::currentThread() != thread())
            return QApplication::notify(receiver, event);
        if (watching && depth && event->type() == QEvent::Paint) {
            QElapsedTimer timer;
            timer.start();
            const bool result = QApplication::notify(receiver, event);
            const double took = timer.nsecsElapsed() / 1e6;
            painters[receiver->metaObject()->className()] += took;
            if (took > 0.3)
            {
                const QRect part = static_cast<QPaintEvent*>(event)->region().boundingRect();
                now += QStringLiteral(" %1 %2 (%3 x %4 at %5, %6)").arg(QLatin1String(receiver->metaObject()->className())).arg(took, 0, 'f', 1)
                           .arg(part.width()).arg(part.height()).arg(part.x()).arg(part.y());
            }
            return result;
        }
        if (!watching || depth)
            return QApplication::notify(receiver, event);
        ++depth;
        const QEvent::Type type = event->type();
        const QString name = QStringLiteral("%1 of %2, event %3").arg(QLatin1String(receiver->metaObject()->className()),
            QLatin1String(receiver->parent() ? receiver->parent()->metaObject()->className() : "nobody")).arg(int(type));
        QElapsedTimer timer;
        timer.start();
        const double before = ownTime();
        const bool result = QApplication::notify(receiver, event);
        const double own = ownTime() - before, took = timer.nsecsElapsed() / 1e6;
        --depth;
        work += took;
        if (!frames.isEmpty() && took > worst) {
            worst = took;
            whose = name;
        }
        if (type == QEvent::UpdateRequest && took > 0.02) {
            frames.append({clock.nsecsElapsed() / 1e6, own, took, work, now});
            now.clear();
            work = 0;
            if (afterFrame) {
                ++depth;
                afterFrame();
                --depth;
            }
        }
        return result;
    }

private:
    int depth = 0;
    QString now;
    double work = 0;
    QElapsedTimer clock;
};

static void rest(int ms) {
    QEventLoop loop;
    QTimer::singleShot(ms, Qt::PreciseTimer, &loop, &QEventLoop::quit);
    loop.exec();
    QApplication::sendPostedEvents(nullptr, QEvent::DeferredDelete);
}

static double part(QVector<double> values, double where) {
    if (values.isEmpty())
        return 0;
    std::sort(values.begin(), values.end());
    return values[qMin(int(values.size()) - 1, int(where * values.size()))];
}

static QAbstractButton* find(QWidget* window, const QString& text) {
    for (QAbstractButton* button : window->findChildren<QAbstractButton*>())
        if (button->isVisible() && button->isEnabled() && (button->text() == text || button->accessibleName().startsWith(text)))
            return button;
    return nullptr;
}

int main(int argc, char* argv[]) {
    Watched app(argc, argv);
    const QStringList arguments = app.arguments();
    const QStringList sides = arguments.value(1, QStringLiteral("1920x1040")).split('x');
    const QSize size(sides[0].toInt(), sides.value(1).toInt());
    const int repeats = arguments.value(2, QStringLiteral("12")).toInt();
    const bool detailed = arguments.value(3).startsWith('+');
    const QStringList only = arguments.value(3).mid(detailed ? 1 : 0).split('|', Qt::SkipEmptyParts);
    const QString pictures = arguments.value(4);
    auto wanted = [&](const QString& name) { return only.isEmpty() || std::any_of(only.begin(), only.end(), [&](const QString& word) { return name.contains(word); }); };
    MadeUpShop shop;
    qputenv("ATW_PACKS_TEST", shop.address.toUtf8());
    Package::make();
    QApplication::setApplicationName(QStringLiteral("atw-config"));
    AtwTheme::installApplicationTheme(app);
    ownTime();
    const int load = qEnvironmentVariableIntValue("ATW_BUSY");
    const std::unique_ptr<Busy> busy(load > 0 ? new Busy(load) : nullptr);

    QPointer<MainWindow> window;
    auto open = [&](bool played = false) {
        delete window;
        Package::clean();
        if (played)
            Package::minecraft();
        MadeUpStore::queue.clear();
        MadeUpStore::here.clear();
        window = new MainWindow();
        window->setMinimumSize(200, 200);
        window->resize(size);
        window->show();
        rest(1500);
    };
    auto press = [&](const QString& text) {
        QAbstractButton* button = find(window, text);
        if (!button) {
            QTextStream(stdout) << "There is no button " << text << Qt::endl;
            std::exit(2);
        }
        button->click();
    };

    QTextStream out(stdout);
    out << QStringLiteral("%1 x %2 at %3 %, %4 times each").arg(size.width()).arg(size.height()).arg(int(qApp->devicePixelRatio() * 100)).arg(repeats) << Qt::endl
        << "movement               frames  paint: median    99%    max  clock 99%   work 99%   first  longest beat  late" << Qt::endl;
    bool good = true;
    auto measure = [&](const QString& name, int ms, const QVector<std::function<void()>>& turns, int times, const std::function<void()>& prepare = {}) {
        if (!wanted(name)) {
            if (name != QLatin1String("page"))
                return;
            times = 1;
        }
        app.painters.clear();
        QVector<double> paint, clocks, work, first, pauses, beats;
        double worst = 0;
        QString whose;
        QStringList slow;
        for (int i = 0; i < times; ++i)
            for (int turn = 0; turn < turns.size(); ++turn) {
                if (prepare)
                    prepare();
                int shot = 0;
                app.afterFrame = nullptr;
                QList<QPair<QString, QImage>> taken;
                if (!pictures.isEmpty() && i == 0)
                    app.afterFrame = [&]() {
                        QImage image(window->size(), QImage::Format_RGB32);
                        image.fill(QColor(0x1a, 0x1c, 0x22));
                        QPainter painter(&image);
                        window->render(&painter);
                        painter.end();
                        taken.append({QStringLiteral("%1-%2-%3.png").arg(name).arg(turn).arg(shot++, 2, 10, QLatin1Char('0')), image});
                    };
                app.begin();
                turns[turn]();
                QTimer heart;
                QElapsedTimer beat;
                beat.start();
                heart.setTimerType(Qt::PreciseTimer);
                QObject::connect(&heart, &QTimer::timeout, [&]() {
                    beats << beat.nsecsElapsed() / 1e6;
                    beat.start();
                });
                heart.start(8);
                rest(ms);
                heart.stop();
                const QVector<Watched::Frame> frames = app.end();
                for (const auto& each : taken)
                    each.second.save(QDir(pictures).filePath(each.first));
                if (app.worst > worst) {
                    worst = app.worst;
                    whose = app.whose;
                }
                for (int k = 0; k < frames.size(); ++k) {
                    // The first one also has the new page to lay out, before anything moves.
                    if (k == 0) {
                        first << frames[k].work;
                        continue;
                    }
                    paint << frames[k].paint;
                    clocks << frames[k].clock;
                    if (detailed && frames[k].paint > 3)
                        slow << QStringLiteral("frame %1 of %2, %3 ms:%4").arg(k).arg(frames.size()).arg(frames[k].paint, 0, 'f', 1).arg(frames[k].painters);
                    work << frames[k].work;
                    pauses << frames[k].at - frames[k - 1].at;
                }
                rest(120);
            }
        const double p99 = part(paint, 0.99);
        const int late = int(std::count_if(beats.begin(), beats.end(), [](double beat) { return beat > 34; }));
        good &= busy ? late * 100 <= paint.size() : p99 < kMost;
        auto number = [](double value, int width) { return QStringLiteral("%1").arg(value, width, 'f', 2); };
        out << name.leftJustified(22) << QStringLiteral("%1").arg(paint.size(), 7) << number(part(paint, 0.5), 15) << number(p99, 7) << number(part(paint, 1), 7) << number(part(clocks, 0.99), 11)
            << number(part(work, 0.99), 11) << number(part(first, 0.5), 8) << number(part(beats, 1), 12) << QStringLiteral("%1").arg(late, 7) << (busy || p99 < kMost ? "" : "  TOO SLOW") << (worst > 8 ? QStringLiteral("  one event %1 ms: %2").arg(worst, 0, 'f', 1).arg(whose) : QString()) << Qt::endl;
        for (const QString& line : slow)
            out << "    " << line << Qt::endl;
        if (detailed)
            for (auto each = app.painters.cbegin(); each != app.painters.cend(); ++each)
                if (each.value() / paint.size() > 0.1)
                    out << "    " << each.key() << ": " << number(each.value() / paint.size(), 0) << " ms a frame" << Qt::endl;
    };
    auto hover = [](QWidget* widget, bool on) {
        QHoverEvent event(on ? QEvent::HoverEnter : QEvent::HoverLeave, on ? QPointF(9, 9) : QPointF(-1, -1), on ? QPointF(-1, -1) : QPointF(9, 9));
        QApplication::sendEvent(widget, &event);
    };

    open();
    MadeUpStore::megabytesPerSecond = 0;
    // Nothing moves here, but all of it changes: "first" is what a click takes.
    measure(QStringLiteral("color"), 200, {[&]() { press(QStringLiteral("Green")); }, [&]() { press(QStringLiteral("Blue")); }}, qMax(1, repeats / 2));
    measure(QStringLiteral("page"), 330, {[&]() { press(QStringLiteral("Continue")); }, [&]() { press(QStringLiteral("Back")); }}, repeats);
    measure(QStringLiteral("page, pressed fast"), 330, {[&]() {
        press(QStringLiteral("Continue"));
        rest(90);
        press(QStringLiteral("Back"));
        rest(90);
        press(QStringLiteral("Continue"));
        rest(90);
        press(QStringLiteral("Back"));
    }}, qMax(1, repeats / 3));
    press(QStringLiteral("Continue"));
    rest(500);
    QList<VersionCard*> cards = window->findChildren<VersionCard*>();
    measure(QStringLiteral("card, pointer"), 200, {[&]() { hover(cards[0], true); }, [&]() { hover(cards[0], false); }}, repeats);
    measure(QStringLiteral("card, chosen"), 200, {[&]() { cards[1]->click(); }}, repeats * 2);
    MadeUpStore::megabytesPerSecond = 60;
    measure(QStringLiteral("download"), 1200, {[]() {}}, qMax(1, repeats / 2));
    MadeUpStore::megabytesPerSecond = 30;
    press(QStringLiteral("Continue"));
    rest(500);
    press(QStringLiteral("Later"));
    rest(500);
    measure(QStringLiteral("packs, version"), 260, {[&]() {
        if (QWidget* tabs = window->findChild<QWidget*>(QStringLiteral("packVersions"))) {
            QKeyEvent key(QEvent::KeyPress, Qt::Key_Right, Qt::NoModifier);
            QApplication::sendEvent(tabs, &key);
        }
    }, [&]() {
        if (QWidget* tabs = window->findChild<QWidget*>(QStringLiteral("packVersions"))) {
            QKeyEvent key(QEvent::KeyPress, Qt::Key_Left, Qt::NoModifier);
            QApplication::sendEvent(tabs, &key);
        }
    }}, repeats);
    measure(QStringLiteral("to the launcher"), 480, {[&]() { press(QStringLiteral("Finish")); }}, qMax(2, repeats / 2), [&]() {
        // Again from the start each time, to have enough frames.
        if (find(window, QStringLiteral("Finish")))
            return;
        open();
        while (find(window, QStringLiteral("Finish")) == nullptr) {
            press(find(window, QStringLiteral("Continue")) ? QStringLiteral("Continue") : QStringLiteral("Later"));
            rest(350);
        }
    });
    measure(QStringLiteral("import"), 420, {[&]() { press(QStringLiteral("Bring everything over")); }}, qMax(2, repeats / 2), [&]() {
        open(true);
        press(QStringLiteral("Continue"));
        rest(400);
    });
    // At rest nothing may be painted.
    MadeUpStore::megabytesPerSecond = 0;
    rest(1500);
    app.begin();
    rest(1000);
    const int still = int(app.end().size());
    out << "at rest: " << still << " frames in a second" << Qt::endl;
    good &= still == 0;
    delete window;
    return good ? 0 : 1;
}
