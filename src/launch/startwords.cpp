#include "startwords.h"

#include <QFile>

#include "launch/launchshow.h"

namespace {
const char* const kPreparing = "Preparing";
constexpr qint64 kAtOnce = 256 * 1024;
}

StartWords::StartWords(QObject* parent) : QObject(parent) {
    later.setSingleShot(true);
    connect(&later, &QTimer::timeout, this, [this]() { say(next); });
    reading.setInterval(150);
    connect(&reading, &QTimer::timeout, this, &StartWords::read);
}

void StartWords::say(const QString& words) {
    later.stop();
    if (words == said)
        return;
    said = words;
    if (LaunchShow::supported())
        LaunchShow::put("doing", words.toUtf8());
}

void StartWords::sayLater(const QString& words, int ms) {
    next = words;
    later.start(ms);
}

void StartWords::follow(const QString& log, bool isFirst) {
    path = log;
    first = isFirst;
    at = 0;
    preparing = false;
    rest.clear();
    reading.start();
}

QString StartWords::of(const QByteArray& line, bool first) {
    // Lunar keeps the classes of this start for the next ones, which takes several times as long as reading them.
    if (line.contains("Class cache: recording this launch") || line.contains("Class cache: made again"))
        return first ? QStringLiteral("Preparing Minecraft for the first start") : QStringLiteral("Preparing Minecraft with your mods");
    if (line.contains("Launching Minecraft ") || line.contains("Attached Weave"))
        return QStringLiteral("Loading mods");
    if (line.contains("Vanilla bootstrap took") || line.contains("Weave initialized in"))
        return QStringLiteral("Setting up the game");
    return {};
}

void StartWords::read() {
    // From here on the game speaks for itself.
    if (LaunchShow::has("at") || LaunchShow::has("drawn") || LaunchShow::has("stop"))
        return reading.stop();
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly) || file.size() < at || !file.seek(at))
        return;
    const QByteArray more = file.read(kAtOnce);
    at += more.size();
    rest += more;
    QString words;
    for (qsizetype end; (end = rest.indexOf('\n')) >= 0; rest.remove(0, end + 1)) {
        const QString now = of(rest.left(end), first);
        if (now.isEmpty() || (preparing && !now.startsWith(QLatin1String(kPreparing))))
            continue;
        preparing = now.startsWith(QLatin1String(kPreparing));
        words = now;
    }
    if (!words.isEmpty())
        say(words);
}
