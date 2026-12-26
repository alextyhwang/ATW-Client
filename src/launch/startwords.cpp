#include "startwords.h"

#include <QFile>

#include "launch/launchshow.h"
#include "launch/startlines.h"

namespace {
constexpr qint64 kAtOnce = 256 * 1024;
}

StartWords::StartWords(QObject* parent) : QObject(parent) {
    later.setSingleShot(true);
    connect(&later, &QTimer::timeout, this, [this]() { explain(next); });
    reading.setInterval(150);
    connect(&reading, &QTimer::timeout, this, &StartWords::read);
}

void StartWords::step(const QString& name) {
    if (name == now)
        return;
    now = name;
    if (LaunchShow::supported())
        LaunchShow::put("doing", name.toUtf8());
}

void StartWords::explain(const QString& why) {
    later.stop();
    if (why == said)
        return;
    said = why;
    if (LaunchShow::supported())
        LaunchShow::put("why", why.toUtf8());
}

void StartWords::explainLater(const QString& why, int ms) {
    next = why;
    later.start(ms);
}

void StartWords::follow(const QString& log, bool firstOfMany) {
    path = log;
    first = firstOfMany;
    at = 0;
    rest.clear();
    reading.start();
}

bool StartWords::records(const QByteArray& line) { return line.contains("Class cache: recording this launch") || line.contains("Class cache: made again"); }

QString StartWords::of(const QByteArray& line) {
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
    QString last;
    for (qsizetype end; (end = rest.indexOf('\n')) >= 0; rest.remove(0, end + 1)) {
        const QByteArray line = rest.left(end);
        if (records(line))
            explain(QLatin1String(first ? StartLines::kFirst : StartLines::kOnce));
        else if (const QString name = of(line); !name.isEmpty())
            last = name;
    }
    if (!last.isEmpty())
        step(last);
}
