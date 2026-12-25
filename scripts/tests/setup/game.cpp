// Stands in for atw-launch in setup_test: does what the lines of game.txt beside it say, one after the other. A number is a pause in
// milliseconds, a name one of the files of src/launch/launchshow.h, "-name" takes it away. "window" opens one that comes to the front, as a game does. Then it ends. Nothing else is started.
#include <QDir>
#include <QEventLoop>
#include <QFile>
#include <QGuiApplication>
#include <QRasterWindow>
#include <QTimer>

int main(int argc, char* argv[]) {
    QGuiApplication app(argc, argv);
    QRasterWindow window;
    QString root = QCoreApplication::applicationDirPath();
    if (const qsizetype bundle = root.indexOf(QLatin1String("/atw-launch.app/")); bundle > 0)
        root.truncate(bundle);
    const QString signs = root + QStringLiteral("/data/tmp/launch-show/");
    QDir().mkpath(signs);
    QFile script(root + QStringLiteral("/game.txt"));
    if (!script.open(QIODevice::ReadOnly))
        return 1;
    for (const QByteArray& line : script.readAll().split('\n')) {
        const QString word = QString::fromLatin1(line.trimmed());
        bool pause = false;
        const int ms = word.toInt(&pause);
        if (pause) {
            QEventLoop wait;
            QTimer::singleShot(ms, &wait, &QEventLoop::quit);
            wait.exec();
        } else if (word == QLatin1String("window")) {
            window.setTitle(QStringLiteral("A made-up game"));
            window.resize(854, 480);
            window.show();
            window.raise();
            window.requestActivate();
        } else if (word.startsWith('-'))
            QFile::remove(signs + word.mid(1));
        else if (!word.isEmpty()) {
            QFile sign(signs + word);
            if (sign.open(QIODevice::WriteOnly) && word == QLatin1String("pid"))
                sign.write(QByteArray::number(QCoreApplication::applicationPid()));
        }
    }
    return 0;
}
