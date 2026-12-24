// Stands in for atw-launch in setup_test: does what the lines of game.txt beside it say, one after the other. A number is a pause in
// milliseconds, a name one of the files of src/launch/launchshow.h, "-name" takes it away. Then it ends. Nothing else is started.
#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QThread>

int main(int argc, char* argv[]) {
    QCoreApplication app(argc, argv);
    const QString root = QCoreApplication::applicationDirPath(), signs = root + QStringLiteral("/data/tmp/launch-show/");
    QDir().mkpath(signs);
    QFile script(root + QStringLiteral("/game.txt"));
    if (!script.open(QIODevice::ReadOnly))
        return 1;
    for (const QByteArray& line : script.readAll().split('\n')) {
        const QString word = QString::fromLatin1(line.trimmed());
        bool pause = false;
        const int ms = word.toInt(&pause);
        if (pause)
            QThread::msleep(ulong(ms));
        else if (word.startsWith('-'))
            QFile::remove(signs + word.mid(1));
        else if (!word.isEmpty())
            QFile(signs + word).open(QIODevice::WriteOnly);
    }
    return 0;
}
