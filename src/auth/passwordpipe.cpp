#include "passwordpipe.h"

#include <QLocalSocket>
#include <QTimer>
#include <QUuid>

#if defined(Q_OS_WIN)
#include <windows.h>
#else
#include <sys/socket.h>
#include <sys/un.h>
#endif

namespace {
constexpr int kOpenMs = 30000, kAnswerMs = 3000;

// The program at the other end, 0 when the system does not say.
qint64 processOf(const QLocalSocket& socket) {
#if defined(Q_OS_WIN)
    ULONG pid = 0;
    return GetNamedPipeClientProcessId(HANDLE(socket.socketDescriptor()), &pid) ? qint64(pid) : 0;
#elif defined(Q_OS_MACOS)
    pid_t pid = 0;
    socklen_t size = sizeof(pid);
    return getsockopt(int(socket.socketDescriptor()), SOL_LOCAL, LOCAL_PEERPID, &pid, &size) == 0 ? qint64(pid) : 0;
#else
    struct ucred who = {};
    socklen_t size = sizeof(who);
    return getsockopt(int(socket.socketDescriptor()), SOL_SOCKET, SO_PEERCRED, &who, &size) == 0 ? qint64(who.pid) : 0;
#endif
}
}

PasswordPipe::PasswordPipe(const QString& password, QObject* parent) : QObject(parent), password(password) {
    door.setSocketOptions(QLocalServer::UserAccessOption);
    door.listen(QStringLiteral("atw-") + QUuid::createUuid().toString(QUuid::Id128));
    connect(&door, &QLocalServer::newConnection, this, &PasswordPipe::tell);
    QTimer::singleShot(kOpenMs, this, &QObject::deleteLater);
}

void PasswordPipe::answer(qint64 pid) {
    reader = pid;
    tell();
}

void PasswordPipe::tell() {
    if (reader <= 0)
        return;
    while (QLocalSocket* socket = door.nextPendingConnection()) {
        connect(socket, &QLocalSocket::disconnected, socket, &QObject::deleteLater);
        if (processOf(*socket) == reader && !password.isEmpty()) {
            socket->write(password.toUtf8() + '\n');
            password.fill(QChar(0));
            password.clear();
            connect(socket, &QLocalSocket::disconnected, this, &QObject::deleteLater);
        }
        socket->disconnectFromServer();     // after what was written
    }
}

QString PasswordPipe::read(const QString& name) {
    QLocalSocket socket;
    socket.connectToServer(name, QIODevice::ReadOnly);
    if (!socket.waitForConnected(kAnswerMs))
        return {};
    while (!socket.canReadLine() && socket.waitForReadyRead(kAnswerMs)) { }
    QByteArray said = socket.readLine(4096);
    if (!said.endsWith('\n'))
        return {};
    said.chop(1);
    return QString::fromUtf8(said);
}
