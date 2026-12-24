#include "lookclient.h"

#include <QDir>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QProcess>

#include "core/mods/weavemods.h"
#include "core/packs/packselection.h"
#include "util/fs.h"

namespace {
QString firstFile(const QStringList& paths) {
    for (const QString& path : paths)
        if (QFileInfo(path).isFile())
            return path;
    return {};
}

QString inPackage(const char* path) {
    return FS::combinePaths(FS::getPackageRoot(), QLatin1String(path));
}

QString javaProgram() {
#ifdef Q_OS_WIN
    return firstFile({inPackage("runtime/java/bin/javaw.exe"), inPackage("runtime/java/bin/java.exe")});
#else
    return firstFile({inPackage("runtime/java/bin/java"), inPackage("runtime/java/Contents/Home/bin/java"),
                      inPackage("runtime/java/Home/bin/java")});
#endif
}

QString modFile() {
    for (const Mod& mod : Atw::Core::WeaveMods::list())
        if (mod.id == QLatin1String("atw-rebrand"))
            return mod.path;
    return {};
}

// The JSON reader Minecraft brings along; Mac packages keep it in another folder.
QString jsonLibrary() {
    const QString inside = QStringLiteral("/libraries/com/google/code/gson/gson/2.2.4/gson-2.2.4.jar");
    return firstFile({inPackage("data/home/AppData/Roaming/.minecraft") + inside,
                      inPackage("data/home/Library/Application Support/minecraft") + inside});
}

QImage image(const QJsonValue& value) {
    return QImage::fromData(QByteArray::fromBase64(value.toString().toLatin1()), "PNG").convertToFormat(QImage::Format_ARGB32);
}

LookSkin skin(const QJsonValue& value) {
    const QJsonObject from = value.toObject();
    return {from["skin"].toString(), from["picture"].toString(), from["slim"].toBool(), from["name"].toString(), from["worn"].toBool()};
}

QVector<LookSide> sides(const QJsonValue& value) {
    constexpr int numbers = 3 + 4 * 5;
    const QJsonArray from = value.toArray();
    QVector<LookSide> result(from.size() / numbers);
    for (int i = 0; i < result.size(); ++i) {
        for (int n = 0; n < 3; ++n)
            result[i].normal[n] = float(from[i * numbers + n].toDouble());
        for (int n = 0; n < 20; ++n)
            result[i].corner[n / 5][n % 5] = float(from[i * numbers + 3 + n].toDouble());
    }
    return result;
}
}

QString LookState::wornCape() const {
    for (const LookCape& cape : capes)
        if (cape.worn)
            return cape.id;
    return {};
}

LookClient::LookClient(QObject* parent) : QObject(parent) {}

LookClient::~LookClient() {
    stop();
}

bool LookClient::isTest() {
    return !qEnvironmentVariableIsEmpty("ATW_LOOK_TEST");
}

bool LookClient::start() {
    if (process)
        return true;
    const QString java = javaProgram(), mod = modFile(), json = jsonLibrary();
    if (java.isEmpty() || mod.isEmpty() || json.isEmpty())
        return false;
    // Minecraft's own file has the two default skins.
    const QString jars = QStringList{mod, json, inPackage("runtime/weave/vanilla-1.8.9.jar")}.join(QDir::listSeparator());
    QStringList arguments{QStringLiteral("-Xmx96m"), QStringLiteral("-XX:TieredStopAtLevel=1"), QStringLiteral("-XX:+UseSerialGC"),
                          QStringLiteral("-Djava.awt.headless=true"), QStringLiteral("-cp"), QDir::toNativeSeparators(jars),
                          QStringLiteral("com.atw.rebrand.look.LookService"),
                          QDir::toNativeSeparators(FS::getPackageRoot())};
    if (isTest())
        arguments << qEnvironmentVariable("ATW_LOOK_TEST");
    now = {};
    pictures.clear();
    // Not a child object: it may outlive this window for a moment, see stop().
    process = new QProcess();
    process->setStandardErrorFile(QProcess::nullDevice());
    connect(process, &QProcess::readyReadStandardOutput, this, &LookClient::read);
    auto gone = [this]() {
        process->deleteLater();
        process = nullptr;
        PackSelection::setHelper(0);
        emit ended();
    };
    connect(process, &QProcess::finished, this, gone);
    connect(process, &QProcess::errorOccurred, this, [gone](QProcess::ProcessError error) {
        if (error == QProcess::FailedToStart)
            gone();
    });
    connect(process, &QProcess::started, this, [this]() { PackSelection::setHelper(process->processId()); });
    process->start(java, arguments);
    return true;
}

void LookClient::stop() {
    if (!process)
        return;
    QProcess* leaving = process;
    process = nullptr;
    leaving->disconnect(this);
    // It ends by itself once its input closes. Destroying it now would kill it in the
    // middle of a change, so if the launcher closes first it is simply left alone.
    QObject::connect(leaving, &QProcess::finished, leaving, &QObject::deleteLater);
    leaving->closeWriteChannel();
}

void LookClient::send(const QJsonObject& order) {
    if (process)
        process->write(QJsonDocument(order).toJson(QJsonDocument::Compact) + '\n');
}

void LookClient::open(const QString& id, const QString& token) {
    send({{"do", "open"}, {"id", id}, {"token", token}});
}

void LookClient::again() {
    send({{"do", "again"}});
}

void LookClient::openFile(const QString& path) {
    send({{"do", "file"}, {"path", QDir::toNativeSeparators(path)}});
}

void LookClient::wear(const LookSkin& skin) {
    send({{"do", "wear"}, {"skin", skin.id}, {"slim", skin.slim}});
}

void LookClient::remove(const LookSkin& skin) {
    send({{"do", "remove"}, {"skin", skin.id}, {"slim", skin.slim}});
}

void LookClient::wearCape(const QString& id) {
    send({{"do", "cape"}, {"cape", id.isEmpty() ? QJsonValue(QJsonValue::Null) : QJsonValue(id)}});
}

void LookClient::read() {
    bool news = false;
    while (process && process->canReadLine()) {
        take(QJsonDocument::fromJson(process->readLine()).object());
        news = true;
    }
    if (news)
        emit changed();
}

void LookClient::take(const QJsonObject& message) {
    const QString what = message["is"].toString();
    if (what == QLatin1String("model")) {
        shape.tall = float(message["tall"].toDouble(32));
        shape.classic = sides(message["classic"]);
        shape.classicOuter = sides(message["classicOuter"]);
        shape.slim = sides(message["slim"]);
        shape.slimOuter = sides(message["slimOuter"]);
        shape.cape = sides(message["cape"]);
    } else if (what == QLatin1String("picture")) {
        pictures.insert(message["picture"].toString(), {image(message["whole"]), image(message["front"]), image(message["slim"])});
    } else if (what == QLatin1String("state")) {
        LookState next;
        next.account = message["id"].toString();
        next.name = message["name"].toString();
        next.text = message["text"].toString();
        next.loaded = message["loaded"].toBool();
        next.busy = message["busy"].toBool();
        next.ready = message["ready"].toBool();
        next.problem = message["problem"].toBool();
        next.signIn = message["signIn"].toBool();
        next.again = message["again"].toBool();
        next.result = message["result"].toBool();
        next.worn = skin(message["worn"]);
        next.opened = skin(message["opened"]);
        next.stock = skin(message["stock"]);
        for (const QJsonValue& each : message["skins"].toArray())
            next.skins << skin(each);
        for (const QJsonValue& each : message["capes"].toArray())
            next.capes << LookCape{each["id"].toString(), each["name"].toString(), each["picture"].toString(), each["worn"].toBool()};
        now = next;
    }
}
