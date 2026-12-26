#include "keyring.h"

#ifdef Q_OS_LINUX
#include <QDBusConnection>
#include <QDBusConnectionInterface>
#include <QDBusMessage>
#include <QDBusMetaType>
#include <QDBusObjectPath>
#include <QDBusReply>
#include <QDBusVariant>
#include <QDir>
#include <QEventLoop>
#include <QFile>
#include <QFileInfo>
#include <QMap>
#include <QRandomGenerator>
#include <QSaveFile>
#include <QStandardPaths>
#include <QTimer>

namespace {
constexpr int kBytes = 32, kAnswerMs = 5000, kPersonMs = 120000;     // a person has to type the keyring's password
const QString kService = QStringLiteral("org.freedesktop.secrets"), kRoot = QStringLiteral("/org/freedesktop/secrets");
const QString kLabel = QStringLiteral("ATW Client");

// The secret as it travels: session, parameters of its encryption, the secret, its kind.
struct Secret {
    QDBusObjectPath session;
    QByteArray parameters, value;
    QString kind;
};
QDBusArgument& operator<<(QDBusArgument& to, const Secret& s) {
    to.beginStructure();
    to << s.session << s.parameters << s.value << s.kind;
    to.endStructure();
    return to;
}
const QDBusArgument& operator>>(const QDBusArgument& from, Secret& s) {
    from.beginStructure();
    from >> s.session >> s.parameters >> s.value >> s.kind;
    from.endStructure();
    return from;
}
using Words = QMap<QString, QString>;
}
Q_DECLARE_METATYPE(Secret)

namespace {
Words attributes() { return {{QStringLiteral("application"), QStringLiteral("atw-client")}, {QStringLiteral("purpose"), QStringLiteral("unlock")}}; }

QDBusMessage call(const QString& path, const QString& interface, const QString& method, const QVariantList& arguments, int wait = kAnswerMs) {
    QDBusMessage message = QDBusMessage::createMethodCall(kService, path, QStringLiteral("org.freedesktop.Secret.") + interface, method);
    message.setArguments(arguments);
    return QDBusConnection::sessionBus().call(message, QDBus::BlockWithGui, wait);
}

bool answered(const QDBusMessage& reply, int arguments) {
    return reply.type() == QDBusMessage::ReplyMessage && reply.arguments().size() >= arguments;
}

QString pathIn(const QVariant& value) {
    const QString path = value.value<QDBusObjectPath>().path();
    return path == QLatin1String("/") ? QString() : path;
}

// The keyring shows its own window and tells when it is done.
class Prompt : public QObject {
    Q_OBJECT
public:
    // What came out, or an invalid value when it was closed.
    QVariant run(const QString& path) {
        QDBusConnection bus = QDBusConnection::sessionBus();
        bus.connect(kService, path, QStringLiteral("org.freedesktop.Secret.Prompt"), QStringLiteral("Completed"), this, SLOT(completed(bool,QDBusVariant)));
        if (answered(call(path, QStringLiteral("Prompt"), QStringLiteral("Prompt"), {QString()}), 0)) {
            QTimer::singleShot(kPersonMs, &loop, &QEventLoop::quit);
            if (!done)
                loop.exec();
        }
        return result;
    }

private slots:
    void completed(bool dismissed, const QDBusVariant& value) {
        done = true;
        if (!dismissed)
            result = value.variant();
        loop.quit();
    }

private:
    QEventLoop loop;
    QVariant result;
    bool done = false;
};

bool hasDesktop() {
    static const bool has = []() {
        const QDBusConnection bus = QDBusConnection::sessionBus();
        if (!bus.isConnected())
            return false;
        qDBusRegisterMetaType<Secret>();
        qDBusRegisterMetaType<Words>();
        if (bus.interface()->isServiceRegistered(kService))
            return true;
        // Not running yet, but the bus knows how to start it.
        const QDBusReply<QStringList> names = bus.interface()->call(QStringLiteral("ListActivatableNames"));
        return names.isValid() && names.value().contains(kService);
    }();
    return has;
}

struct Answer {
    QByteArray key;
    bool failed = false;    // the keyring is there but did not give an answer
    QString why;
};

Answer failed(const QString& why) { return {{}, true, why}; }

QString session() {
    static const QString open = []() {
        const QDBusMessage reply = call(kRoot, QStringLiteral("Service"), QStringLiteral("OpenSession"), {QStringLiteral("plain"), QVariant::fromValue(QDBusVariant(QString()))});
        return answered(reply, 2) ? pathIn(reply.arguments()[1]) : QString();
    }();
    return open;
}

bool unlock(const QString& path) {
    const QDBusMessage reply = call(kRoot, QStringLiteral("Service"), QStringLiteral("Unlock"), {QVariant::fromValue(QList<QDBusObjectPath>{QDBusObjectPath(path)})});
    if (!answered(reply, 2))
        return false;
    const QString prompt = pathIn(reply.arguments()[1]);
    return prompt.isEmpty() || Prompt().run(prompt).isValid();
}

Answer fromDesktop() {
    if (session().isEmpty())
        return failed(QStringLiteral("The keyring does not answer."));
    const QDBusMessage found = call(kRoot, QStringLiteral("Service"), QStringLiteral("SearchItems"), {QVariant::fromValue(attributes())});
    if (!answered(found, 2))
        return failed(found.errorMessage());
    const auto open = qdbus_cast<QList<QDBusObjectPath>>(found.arguments()[0]), locked = qdbus_cast<QList<QDBusObjectPath>>(found.arguments()[1]);
    if (open.isEmpty() && locked.isEmpty())
        return {};
    const QString item = (open.isEmpty() ? locked : open).first().path();
    if (open.isEmpty() && !unlock(item))
        return failed(QStringLiteral("The keyring stayed locked."));
    const QDBusMessage reply = call(item, QStringLiteral("Item"), QStringLiteral("GetSecret"), {QVariant::fromValue(QDBusObjectPath(session()))});
    if (!answered(reply, 1))
        return failed(reply.errorMessage());
    return {QByteArray::fromBase64(qdbus_cast<Secret>(reply.arguments()[0]).value), false, {}};
}

bool toDesktop(const QByteArray& key) {
    const QDBusMessage alias = call(kRoot, QStringLiteral("Service"), QStringLiteral("ReadAlias"), {QStringLiteral("default")});
    const QString collection = answered(alias, 1) ? pathIn(alias.arguments()[0]) : QString();
    if (session().isEmpty() || collection.isEmpty() || !unlock(collection))
        return false;
    const QVariantMap about{{QStringLiteral("org.freedesktop.Secret.Item.Label"), kLabel}, {QStringLiteral("org.freedesktop.Secret.Item.Attributes"), QVariant::fromValue(attributes())}};
    const Secret secret{QDBusObjectPath(session()), {}, key.toBase64(), QStringLiteral("text/plain")};
    const QDBusMessage reply = call(collection, QStringLiteral("Collection"), QStringLiteral("CreateItem"), {about, QVariant::fromValue(secret), true});
    if (!answered(reply, 2))
        return false;
    const QString prompt = pathIn(reply.arguments()[1]);
    return prompt.isEmpty() || Prompt().run(prompt).isValid();
}

QByteArray fromFile() {
    QFile file(Keyring::filePath());
    return file.open(QIODevice::ReadOnly) ? QByteArray::fromBase64(file.readAll().trimmed()) : QByteArray();
}

bool toFile(const QByteArray& key) {
    const QString folder = QFileInfo(Keyring::filePath()).path();
    if (!QDir().mkpath(folder) || !QFile::setPermissions(folder, QFile::ReadOwner | QFile::WriteOwner | QFile::ExeOwner))
        return false;
    QSaveFile file(Keyring::filePath());
    return file.open(QIODevice::WriteOnly) && file.setPermissions(QFile::ReadOwner | QFile::WriteOwner) && file.write(key.toBase64() + '\n') > 0 && file.commit();
}
}

QString Keyring::filePath() {
    return QStandardPaths::writableLocation(QStandardPaths::GenericDataLocation) + QStringLiteral("/atw-client/unlock.key");
}

Keyring::Place Keyring::place() {
    // One made before there was a keyring stays where it is.
    return QFile::exists(filePath()) || !hasDesktop() ? Place::File : Place::Desktop;
}

QByteArray Keyring::key(bool make, QString* error, bool*) {
    static QByteArray known;
    if (known.size() == kBytes)
        return known;
    if (const QByteArray kept = fromFile(); kept.size() == kBytes)
        return known = kept;
    const bool desktop = hasDesktop();
    if (desktop) {
        const Answer answer = fromDesktop();
        if (answer.key.size() == kBytes)
            return known = answer.key;
        if (answer.failed) {
            if (error)
                *error = answer.why;
            return {};
        }
    }
    if (!make) {
        if (error)
            *error = QStringLiteral("This computer has no key for it.");
        return {};
    }
    QByteArray fresh(kBytes, Qt::Uninitialized);
    QRandomGenerator::system()->generate(reinterpret_cast<quint32*>(fresh.data()), reinterpret_cast<quint32*>(fresh.data() + kBytes));
    if ((desktop && toDesktop(fresh)) || toFile(fresh))
        return known = fresh;
    if (error)
        *error = QStringLiteral("Cannot write %1").arg(filePath());
    return {};
}

#include "keyring.moc"
#endif

#ifdef Q_OS_MACOS
#include <QCoreApplication>
#include <QCryptographicHash>
#include <QFile>
#include <QMutex>
#include <QProcess>

namespace {
constexpr int kBytes = 32, kAnswerMs = 15000;

// src/mac/keychain: in atw-launch.app, and in its place nothing else, because an entry belongs to the program that made it.
QString helper() {
#ifdef ATW_TESTING
    if (qEnvironmentVariableIsSet("ATW_KEYCHAIN_HELPER"))
        return qEnvironmentVariable("ATW_KEYCHAIN_HELPER");
#endif
    return QCoreApplication::applicationDirPath() + QStringLiteral("/../Helpers/atw-keychain");
}
}

QByteArray Keyring::key(bool make, QString* error, bool* gone) {
    static QMutex lock;
    static QByteArray known;
    const QMutexLocker locker(&lock);
    if (known.size() == kBytes)
        return known;
    const auto fail = [error](const QString& why) {
        if (error)
            *error = why;
        return QByteArray();
    };
    QFile program(helper());
    if (!program.open(QIODevice::ReadOnly))
        return fail(QStringLiteral("A part of ATW is missing. Unpack ATW again."));
    // Named after the helper: should it ever be another file, it could neither read nor replace the entry of this one.
    // ATW_KEYCHAIN_SERVICE is for tests, which must not lie beside a player's own.
    const QString service = qEnvironmentVariable("ATW_KEYCHAIN_SERVICE", QStringLiteral("com.alextyhwang.atw-client.key.")
        + QString::fromLatin1(QCryptographicHash::hash(program.readAll(), QCryptographicHash::Sha256).toHex().left(12)));
    QProcess asked;
    asked.start(helper(), {make ? QStringLiteral("make") : QStringLiteral("get"), service}, QIODevice::ReadOnly);
    if (!asked.waitForFinished(kAnswerMs) || asked.exitStatus() != QProcess::NormalExit)
        return fail(QStringLiteral("The Keychain does not answer."));
    enum { None = 1, Locked, Refused };
    const QByteArray answer = asked.readAllStandardOutput();
    if (asked.exitCode() == 0 && answer.size() == kBytes)
        return known = answer;
    if (asked.exitCode() == Locked)
        return fail(QStringLiteral("Your login Keychain is locked. Unlock it in Keychain Access, then try again."));
    if (gone)
        *gone = asked.exitCode() == None || asked.exitCode() == Refused;
    return fail(QStringLiteral("The Keychain did not give the key (error %1).").arg(QString::fromLatin1(asked.readAllStandardError().trimmed())));
}
#endif
