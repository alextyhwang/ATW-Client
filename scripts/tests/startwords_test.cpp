// What the loading picture says before the game speaks: src/launch/startwords.cpp. The lines are from real logs.
#include "launch/launchshow.h"
#include "launch/startwords.h"
#include "util/fs.h"

#include <QApplication>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QTemporaryDir>
#include <QTextStream>

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static QString doing() {
    QFile file(LaunchShow::file("doing"));
    return file.open(QIODevice::ReadOnly) ? QString::fromUtf8(file.readAll()) : QString();
}

static bool comes(const QString& words, int ms = 3000) {
    QElapsedTimer time;
    for (time.start(); time.elapsed() < ms && doing() != words;)
        QCoreApplication::processEvents(QEventLoop::AllEvents | QEventLoop::WaitForMoreEvents, 20);
    return doing() == words;
}

int main(int argc, char* argv[]) {
    QApplication app(argc, argv);
    const char* launching = "[10:36:40] [Genesis/GameBootstrap/main/INFO] Launching Minecraft 1.21.11 v1_21_11 (parsed from 1.21.11)";
    const char* recording = "[10:36:42] [Genesis/main/INFO] Class cache: recording this launch into cache/1932fbe8";
    const char* bootstrap = "[13:43:35] [main/INFO]: Vanilla bootstrap took 3104 milliseconds";
    CHECK(StartWords::of(launching, false) == "Loading mods");
    CHECK(StartWords::of(recording, true) == "Preparing Minecraft for the first start");
    CHECK(StartWords::of(recording, false) == "Preparing Minecraft with your mods");
    CHECK(StartWords::of(bootstrap, false) == "Setting up the game");
    CHECK(StartWords::of("[10:29:39] [main/INFO] [net.weavemc.loader.impl.WeaveLoader]: Weave initialized in 1120ms", false) == "Setting up the game");
    CHECK(StartWords::of("[10:36:40] [Genesis/main/INFO] Found external file: pets.json", false).isEmpty());

    LaunchShow::clear();
    QTemporaryDir place;
    const QString log = place.path() + QStringLiteral("/renderer.log");
    auto write = [&log](const QByteArray& text) {
        QFile file(log);
        file.open(QIODevice::Append);
        file.write(text);
    };
    StartWords words;
    words.say(QStringLiteral("Renewing your sign-in"));
    CHECK(doing() == "Renewing your sign-in");
    words.sayLater(QStringLiteral("Waiting for Microsoft"), 100);
    CHECK(doing() == "Renewing your sign-in");
    CHECK(comes(QStringLiteral("Waiting for Microsoft")));
    words.sayLater(QStringLiteral("Waiting for Xbox Live"), 50);
    words.say(QStringLiteral("Starting Minecraft"));     // the answer was quicker
    CHECK(!comes(QStringLiteral("Waiting for Xbox Live"), 300));

    words.follow(log, true);        // before Java has made the file
    write(QByteArray(launching).left(40));
    CHECK(!comes(QStringLiteral("Loading mods"), 400));     // half a line says nothing
    write(QByteArray(launching).mid(40) + '\n');
    CHECK(comes(QStringLiteral("Loading mods")));
    write(QByteArray(recording) + '\n' + bootstrap + '\n');
    CHECK(comes(QStringLiteral("Preparing Minecraft for the first start")));
    LaunchShow::put("at", "0.2 Loading textures");
    write(QByteArray(launching) + '\n');
    CHECK(!comes(QStringLiteral("Loading mods"), 400));     // the game speaks for itself now
    LaunchShow::clear();
    QTextStream(stdout) << (failures ? "FAILED" : "PASSED") << Qt::endl;
    return failures ? 1 : 0;
}
