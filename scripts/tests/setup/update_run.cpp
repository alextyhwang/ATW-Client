// The launcher with a hand that clicks through an update and writes down what it sees, for scripts/tests/test_update.py. It is a whole launcher, main() too.
//   ATW_DRIVE   what it does: click (the sign), again (once), later, play, look (nothing)
//   ATW_DRIVE_ENDS   seconds until it closes the window      ATW_DRIVE_UNTIL   closes it as soon as a note begins with this and the old files are gone
// Notes go to update-notes.txt in the package.
#define main launcherMain
#include "../../../src/apps/config_main.cpp"
#undef main

#include <QAbstractButton>
#include <QDateTime>
#include <QElapsedTimer>
#include <QFile>
#include <QTimer>

#include <algorithm>

#include "gui/widgets/updatescene.h"
#include "gui/widgets/updatesign.h"

static void note(const QString& words) {
    QFile file(FS::getPackageRoot() + "/update-notes.txt");
    if (file.open(QIODevice::Append))
        file.write(QByteArray::number(QCoreApplication::applicationPid()) + ' ' + words.toUtf8() + '\n');
}

static void drive() {
    auto* timer = new QTimer(qApp);
    auto* since = new QElapsedTimer;
    since->start();
    const QStringList orders = qEnvironmentVariable("ATW_DRIVE", "click").split(',');
    const double ends = qEnvironmentVariable("ATW_DRIVE_ENDS", "25").toDouble();
    note("starts" + QString(QCoreApplication::arguments().contains("--updated") ? " updated" : ""));
    QObject::connect(qApp, &QCoreApplication::aboutToQuit, []() { note("ends"); });
    QObject::connect(timer, &QTimer::timeout, qApp, [=]() {
        static QSet<QString> told;
        const auto once = [](const QString& words) {
            if (told.contains(words))
                return false;
            told << words;
            note(words);
            return true;
        };
        for (QWidget* window : QApplication::topLevelWidgets()) {
            if (!qobject_cast<MainWindow*>(window) || !window->isVisible())
                continue;
            once("window");
            auto* sign = window->findChild<UpdateSign*>();
            if (sign && sign->isVisible() && once("sign") && orders.contains("click"))
                sign->click();
            auto* scene = window->findChild<UpdateScene*>();
            if (!scene || !scene->isVisible())
                continue;
            once("scene");
            once("numbers " + scene->property("numbers").toString());
            for (QAbstractButton* each : scene->findChildren<QAbstractButton*>())
                if (each->isVisible() && once("button " + each->text() + (each->text() == "Not now" ? "" : ": " + scene->property("says").toString()))) {
                    if (each->text() == "Try again" && orders.contains("again"))
                        QTimer::singleShot(300, each, &QAbstractButton::click);
                    if (each->text() == "Not now" && orders.contains("later"))
                        QTimer::singleShot(300, each, &QAbstractButton::click);
                }
            if (const QString says = scene->property("says").toString(); !says.isEmpty())
                once("says " + says);
        }
        static const QString until = qEnvironmentVariable("ATW_DRIVE_UNTIL");
        static QElapsedTimer seen;
        if (!until.isEmpty() && !seen.isValid() && std::any_of(told.begin(), told.end(), [](const QString& each) { return each.startsWith(until); }))
            seen.start();
        const bool kept = QFile::exists(FS::getPackageRoot() + "/update-files/state") && until == "button Play";
        if (since->elapsed() > ends * 1000 || (seen.isValid() && seen.elapsed() > 300 && !kept)) {
            timer->stop();
            for (QWidget* window : QApplication::topLevelWidgets())
                window->close();
            QTimer::singleShot(500, qApp, &QCoreApplication::quit);
        }
    });
    timer->start(25);
}

int main(int argc, char* argv[]) {
    qAddPreRoutine([]() { QTimer::singleShot(0, qApp, drive); });
    return launcherMain(argc, argv);
}
