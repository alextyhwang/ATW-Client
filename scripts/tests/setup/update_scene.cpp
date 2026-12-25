// Pictures and a film of an update's scene, in the real window without a screen, with made-up news.
// time: how long a picture takes to paint, in the real window, the median, the slowest hundredth and the slowest of each part.
//   update_scene OUT [stages|film|retell|small|wide|calm|time] [ACCENT] [plain]     stages: one picture of each moment; film: every picture of 60 in a second, as raw frames for ffmpeg; plain: as players see it, without our own numbers
// With QT_SCALE_FACTOR=2 for a screen at 200 %.
#include <QApplication>
#include <QDir>
#include <QElapsedTimer>
#include <QJsonObject>
#include <QPainter>
#include <QResizeEvent>
#include <QTextStream>

#include <algorithm>
#include <cstdio>
#include <functional>
#include <vector>

#ifdef Q_OS_WIN
#include <fcntl.h>
#include <io.h>
#include <windows.h>
#else
#include <time.h>
#endif

#include "core/look/scenes.h"
#include "gui/mainwindow.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/updatescene.h"
#include "gui/widgets/updatesign.h"
#include "gui/widgets/windowframe.h"
#include "package.h"

using Step = UpdateNews::Step;

// Processor time of this thread in milliseconds, so that other programs do not count.
static double ownTime() {
#ifdef Q_OS_WIN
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

static const QColor kDesk(0x2E, 0x3A, 0x4C);

class Stage {
public:
    Stage(const QString& out, bool film, QSize size, bool plain) : out(out), film(film) {
        window.show();
        if (size.isValid())
            window.resize(size);
        QCoreApplication::processEvents();
        news.old = news.version = "1.0.0";
        news.big = true;
        if (!plain) {
            news.oldName = "v9";
            news.newName = "v10";
        }
        news.news = QStringList{"The launcher updates itself", "Starts without stutter", "See a pack before you use it"};
        sign = window.findChild<UpdateSign*>();
        frame = window.findChild<WindowFrame*>();
        QElapsedTimer pause;            // the picture of the header comes from another thread
        for (pause.start(); pause.elapsed() < 900;)
            QCoreApplication::processEvents(QEventLoop::AllEvents, 20);
        picture = frame->sceneImage();
    }

    QPixmap shot(QWidget* what) {
        QPixmap whole(window.size() * window.devicePixelRatioF());
        whole.setDevicePixelRatio(window.devicePixelRatioF());
        whole.fill(kDesk);
        QPainter painter(&whole);
        const QPixmap now = what->grab();
        painter.drawPixmap(0, 0, now);
        return whole;
    }
    void keep(const QString& name) {
        if (!film)
            shot(scene ? static_cast<QWidget*>(scene) : &window).save(out + '/' + name + ".png");
    }
    // One picture of the film.
    void frameOut() {
        const QImage image = shot(scene ? static_cast<QWidget*>(scene) : &window).toImage().convertToFormat(QImage::Format_RGB888);
        for (int y = 0; y < image.height(); ++y)
            fwrite(image.constScanLine(y), 1, size_t(image.width()) * 3, stdout);
    }

    const QString out;
    const bool film;
    MainWindow window;
    UpdateScene* scene = nullptr;
    UpdateSign* sign;
    WindowFrame* frame;
    UpdateNews news;
    QImage picture;
};

int main(int argc, char* argv[]) {
#ifdef Q_OS_WIN
    _setmode(_fileno(stdout), _O_BINARY);
#endif
    QApplication app(argc, argv);
    const QStringList arguments = app.arguments();
    const QString out = QDir(arguments.value(1)).absolutePath(), what = arguments.value(2, "stages");
    QDir().mkpath(out);
    Package::make();
    Package::put("config/theme.json", "{\"sounds\": false, \"accent\": \"" + arguments.value(3, "blue").toLatin1() + "\"}");
    Package::put("config/settings.json", "{\"gameVersion\": \"1.21.11\"}");
    AtwTheme::installApplicationTheme(app);
    const bool film = what == "film" || what == "retell";       // retell: only the new launcher, after one that could not show the numbers
    // MainWindow keeps no scene of its own here: these are driven by hand, so that every picture is the same each time.
    Stage stage(out, film, what == "small" ? QSize(608, 596) : what == "wide" ? QSize(1000, 900) : film ? QSize(608, 785) : QSize(), arguments.contains("plain"));
    const auto nothing = [](double) {};
    {
        QResizeEvent placed(stage.window.size(), stage.window.size());
        QCoreApplication::sendEvent(&stage.window, &placed);
    }
    stage.sign->offer(stage.news.version);
    stage.keep("0-sign");
    if (film)
        for (int i = 0; i < 40; ++i) {
            QCoreApplication::processEvents(QEventLoop::AllEvents, 5);
            stage.frameOut();
        }
    const QRect from(stage.sign->mapTo(&stage.window, stage.sign->face().topLeft()), stage.sign->face().size());
    const QPixmap before = stage.window.grab();
    const auto begin = [&]() {
        delete stage.scene;
        stage.scene = new UpdateScene(stage.news, stage.picture, &stage.window);
    };
    double total = 0;
    const auto go = [&](double seconds, const std::function<void(double)>& each) {
        for (int i = 0; i < qRound(seconds * 60); ++i) {
            each(total);
            total += 1 / 60.;
            stage.scene->advance(1 / 60.);
            if (film)
                stage.frameOut();
        }
    };
    const auto work = [&](double t) {
        const double part = std::clamp((t - 1.0) / 3.1, 0., 1.);
        stage.news.step = part >= 1 ? Step::Done : part < 0.6 ? Step::Checking : Step::Swapping;
        stage.news.done = part < 0.6 ? part / 0.6 : (part - 0.6) / 0.4;
        stage.scene->tell(stage.news, false);
    };

    if (what == "time") {
        QTextStream say(stderr);
        const auto part = [&](const char* name, double seconds, const std::function<void(double)>& each) {
            std::vector<double> took;
            for (int i = 0; i < qRound(seconds * 60); ++i) {
                each(total);
                total += 1 / 60.;
                const double from = ownTime();
                stage.scene->advance(1 / 60.);
                stage.scene->repaint();
                took.push_back(ownTime() - from);
            }
            std::sort(took.begin(), took.end());
            say << name << ": " << took[took.size() / 2] << " ms, " << took[took.size() * 99 / 100] << " ms, " << took.back() << " ms" << Qt::endl;
        };
        QElapsedTimer making;
        begin();
        making.start();
        stage.scene->open(before, from);
        say << stage.window.width() * stage.window.devicePixelRatioF() << " pixels wide; the first picture takes " << making.elapsed() << " ms to make" << Qt::endl;
        part("spreads", 0.65, work);
        part("breaks and builds", 4.0, work);
        part("light", 1.2, work);
        part("folds", 0.5, work);
        begin();
        stage.scene->arrive(before);
        part("unfolds", 0.7, nothing);
        part("news", 1.5, nothing);
        stage.scene->leave(before);
        part("leaves", 0.6, nothing);
        return 0;
    }
    if (what == "calm") {
        qputenv("ATW_TEST_CALM", "1");
        begin();
        stage.scene->open(before, from);
        stage.news.step = Step::Checking;
        stage.scene->tell(stage.news, false);
        stage.keep("calm-1");
        stage.news.step = Step::Swapping;
        stage.news.done = 0.4;
        stage.scene->tell(stage.news, false);
        stage.keep("calm-2");
        stage.news.step = Step::Done;
        stage.scene->tell(stage.news, false);
        stage.keep("calm-3");
        begin();
        stage.scene->arrive(before);
        stage.keep("calm-4");
        return 0;
    }

    if (what == "retell") {
        stage.news.step = Step::Done;
        stage.news.retells = true;
        begin();
        stage.scene->arrive(before);
        go(7.5, nothing);
        // Play comes by the real clock, and a film is made faster than that.
        for (QElapsedTimer pause = QElapsedTimer(); !pause.isValid() || pause.elapsed() < 320;) {
            if (!pause.isValid())
                pause.start();
            QCoreApplication::processEvents();
        }
        go(1.5, nothing);
        return 0;
    }
    begin();
    stage.scene->open(before, from);
    struct Moment { double until; const char* name; };
    total = 0;
    for (const Moment& each : std::initializer_list<Moment>{{0.16, "1-spreads"}, {0.36, "2-spreads"}, {0.85, "3-old"}, {1.15, "4-breaks"}, {1.6, "5-circles"}, {2.5, "6-builds"}, {3.5, "7-builds"}, {4.65, "8-whole"},
                                                       {5.0, "9-light"}, {5.25, "10-light"}, {5.8, "11"}, {5.95, "12-folds"}, {6.1, "13-folds"}, {6.7, "14-logo"}}) {
        go(each.until - total, work);
        stage.keep(each.name);
    }
    if (film)
        go(0.35, nothing);
    begin();
    stage.scene->arrive(before);
    total = 0;
    for (const Moment& each : std::initializer_list<Moment>{{0.05, "20-logo"}, {0.36, "21-unfolds"}, {0.55, "22-unfolds"}, {0.95, "23-news"}, {1.3, "24-news"}, {1.7, "25-news"}, {2.6, "26-news"}}) {
        go(each.until - total, nothing);
        for (QElapsedTimer pause; !pause.isValid() || pause.elapsed() < (film ? 0 : 15);) {
            if (!pause.isValid())
                pause.start();
            QCoreApplication::processEvents(QEventLoop::AllEvents, 5);
        }
        if (each.until > 2)
            for (QElapsedTimer pause; !pause.isValid() || pause.elapsed() < (film ? 0 : 320);) {
                if (!pause.isValid())
                    pause.start();
                QCoreApplication::processEvents(QEventLoop::AllEvents, 5);
            }
        stage.keep(each.name);
    }
    if (film) {
        for (int i = 0; i < 110; ++i) {
            QCoreApplication::processEvents(QEventLoop::AllEvents, 5);
            go(1 / 60., nothing);
        }
        stage.sign->take();
        stage.scene->leave(stage.frame->grab());
        go(0.6, nothing);
        return 0;
    }
    stage.scene->leave(before);
    go(0.25, nothing);
    stage.keep("27-leaves");

    // What can go wrong, and the game that runs.
    begin();
    stage.scene->open(before, from);
    total = 0;
    go(2.0, [&](double) { stage.news.step = Step::Checking; stage.news.done = 0.4; stage.scene->tell(stage.news, false); });
    stage.news.step = Step::Waiting;
    stage.scene->tell(stage.news, true);
    go(0.5, nothing);
    stage.keep("30-game");
    stage.news.step = Step::Failed;
    stage.news.problem = "The internet connection was lost.";
    stage.scene->tell(stage.news, false);
    go(0.3, nothing);
    stage.keep("31-fails");
    go(1.0, nothing);
    stage.keep("32-failed");
    stage.news.problem = "1.0.3 did not start. You still have the old one.";
    stage.scene->tell(stage.news, false);
    go(0.1, nothing);
    stage.keep("33-back");
    return 0;
}
