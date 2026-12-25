// The flight by itself in a real window, on Windows and the Mac: no game, no launcher. By hand, because it needs a film (branding/film and branding/scenes of a
// package, put beside this program) and a graphics card.
//   film_test VERSION SECONDS [OUT] [WIDTHxHEIGHT] [spawn|hidden]     as if the game needed so long; OUT gets the picture it stopped at.
// hidden: only whether it can be played, and how soon, without anything on the screen.
#include <QApplication>
#include <QElapsedTimer>
#include <QEventLoop>
#include <QTextStream>
#include <QTimer>
#include <QWidget>

#include "core/look/scenes.h"
#include "launch/film.h"

int main(int argc, char* argv[]) {
    QApplication app(argc, argv);
    const QStringList arguments = QCoreApplication::arguments();
    QTextStream out(stdout);
    const QString version = arguments.value(1);
    const double seconds = arguments.value(2).toDouble();
    const QStringList size = arguments.value(4, QStringLiteral("1280x720")).split(QLatin1Char('x'));
    const FilmPlan plan = FilmPlan::of(version);
    if (!plan.valid() || size.size() != 2) {
        out << "There is no film of " << version << Qt::endl;
        return 2;
    }
    QWidget window;
    window.setWindowFlags(Qt::FramelessWindowHint | Qt::WindowDoesNotAcceptFocus);
    window.setAttribute(Qt::WA_ShowWithoutActivating);
    window.setGeometry(60, 60, size[0].toInt(), size[1].toInt());
    const bool hidden = arguments.contains(QStringLiteral("hidden"));
    if (hidden)
        window.winId();
    else
        window.show();
    const auto rest = [](int ms) {
        QEventLoop loop;
        QTimer::singleShot(ms, &loop, &QEventLoop::quit);
        loop.exec();
    };
    rest(200);
    const QRect all(QPoint(), window.size() * window.devicePixelRatioF());
    const QImage home = QImage(Scenes::file(version, Scenes::Kind::Home)).scaled(all.size(), Qt::KeepAspectRatioByExpanding, Qt::SmoothTransformation).copy(all).convertToFormat(QImage::Format_RGB32);
    Film film;
    QElapsedTimer time;
    time.start();
    if (!film.open(plan, quintptr(window.winId()), all, home)) {
        out << "It cannot be played here" << Qt::endl;
        return 1;
    }
    while (!film.ready() && !film.failed() && time.elapsed() < 10000)
        rest(5);
    out << "ready " << film.ready() << " after " << time.elapsed() << " ms" << Qt::endl;
    if (hidden) {
        const bool can = film.ready();
        out << film.report() << Qt::endl;
        film.close();
        return can ? 0 : 1;
    }
    if (film.ready()) {
        QImage bar(all.width() / 2, 12, QImage::Format_ARGB32_Premultiplied);
        bar.fill(QColor(118, 165, 255, 200));
        film.overlay(0, bar, QPoint(all.width() / 4, all.height() / 2));
        film.finale(arguments.contains(QStringLiteral("spawn")));
        film.show();
        time.restart();
        while (time.elapsed() < seconds * 1000 && !film.failed()) {
            film.expect(seconds - time.elapsed() / 1000., time.elapsed() > seconds * 600);
            rest(200);
        }
        film.hurry();
        time.restart();
        while (!film.arrived() && !film.failed() && time.elapsed() < 6000)
            rest(5);
        out << "arrived " << film.arrived() << " after " << time.elapsed() << " ms" << Qt::endl;
        if (const QString to = arguments.value(3); !to.isEmpty() && to != QLatin1String("-")) {
            film.seen().save(to + QStringLiteral("/seen.png"));
            home.save(to + QStringLiteral("/home.png"));
        }
        film.hide();
    }
    const bool good = film.arrived();
    out << film.report() << Qt::endl;
    film.close();
    return good ? 0 : 1;
}
