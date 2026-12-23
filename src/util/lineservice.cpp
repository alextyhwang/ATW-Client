#include "lineservice.h"

#include <QCoreApplication>
#include <QFile>
#include <QJsonDocument>
#include <QThreadPool>

#include <cstdio>
#include <thread>

#ifdef Q_OS_WIN
#include <fcntl.h>
#include <io.h>
#endif

int LineService::run(int argc, char* argv[], const std::function<std::function<void(const QJsonObject&)>()>& make) {
    QCoreApplication app(argc, argv);
#ifdef Q_OS_WIN
    _setmode(_fileno(stdin), _O_BINARY);
    _setmode(_fileno(stdout), _O_BINARY);
#endif
    const auto obey = make();
    std::thread([&app, &obey]() {
        QFile in;
        if (in.open(stdin, QIODevice::ReadOnly)) {
            for (QByteArray line = in.readLine(); !line.isEmpty(); line = in.readLine())
                QMetaObject::invokeMethod(&app, [&obey, line]() { obey(QJsonDocument::fromJson(line).object()); }, Qt::QueuedConnection);
        }
        QMetaObject::invokeMethod(&app, &QCoreApplication::quit, Qt::QueuedConnection);
    }).detach();
    const int code = QCoreApplication::exec();
    QThreadPool::globalInstance()->waitForDone();
    return code;
}

void LineService::send(const QJsonObject& message) {
    const QByteArray line = QJsonDocument(message).toJson(QJsonDocument::Compact) + '\n';
    fwrite(line.constData(), 1, size_t(line.size()), stdout);
    fflush(stdout);
}
