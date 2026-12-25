#include "lookstore.h"

#include <QCryptographicHash>
#include <QDir>
#include <QFile>
#include <QNetworkReply>
#include <QSaveFile>
#include <QSet>

#include <algorithm>

#include "shaderfiles.h"
#include "util/fs.h"

namespace {
constexpr int kSilentMs = 15000;    // no byte for this long: another time

// One name in a line: everything that ever arrived here.
QString listOf(const QString& folder) { return folder + QStringLiteral("/had.txt"); }

QStringList had(const QString& folder) {
    QFile file(listOf(folder));
    return file.open(QIODevice::ReadOnly) ? QString::fromUtf8(file.readAll()).split(QLatin1Char('\n'), Qt::SkipEmptyParts) : QStringList();
}

bool write(const QString& path, const QByteArray& bytes) {
    QSaveFile file(path);
    return file.open(QIODevice::WriteOnly) && file.write(bytes) == bytes.size() && file.commit();
}
}

LookStore::LookStore(const QString& folder, QObject* parent) : QObject(parent), folder(folder) {
    silence.setSingleShot(true);
    silence.setInterval(kSilentMs);
    connect(&silence, &QTimer::timeout, this, [this]() {
        if (reply)
            reply->abort();
    });
}

QString LookStore::place() {
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/looks"));
}

QVector<ShaderLook::File> LookStore::offered(const QString& version, const QString& gameDir) {
    const ShaderFiles files(version, gameDir);
    QVector<ShaderLook::File> found;
    if (files.renderer() == QLatin1String(ShaderFiles::kMetal) && !files.metalRunsPacks())
        return found;
    for (const ShaderLook& look : ShaderLooks::all())
        if (const ShaderLook::File* file = look.file(version, files.renderer()))
            found << *file;
    return found;
}

bool LookStore::right(const QByteArray& bytes, const ShaderLook::File& file) {
    return bytes.size() == file.size && QCryptographicHash::hash(bytes, QCryptographicHash::Sha512).toHex() == file.sha512;
}

QByteArray LookStore::take(const QString& folder, const ShaderLook::File& file) {
    QFile there(folder + QLatin1Char('/') + file.name);
    const QByteArray bytes = there.size() == file.size && there.open(QIODevice::ReadOnly) ? there.readAll() : QByteArray();
    return right(bytes, file) ? bytes : QByteArray();
}

bool LookStore::keep(const QString& folder, const ShaderLook::File& file, const QByteArray& bytes) {
    QDir().mkpath(folder);
    QStringList names = had(folder);
    if (!names.contains(file.name))
        names << file.name;
    return write(folder + QLatin1Char('/') + file.name, bytes) && write(listOf(folder), names.join(QLatin1Char('\n')).toUtf8() + '\n');
}

void LookStore::want(const QVector<ShaderLook::File>& files) {
    if (reply)
        return;
    waiting.clear();
    const QStringList before = had(folder);
    QStringList kept;
    for (const QString& name : before) {
        const bool used = ShaderLooks::ofFile(name) || std::any_of(files.begin(), files.end(), [&name](const ShaderLook::File& file) { return file.name == name; });
        // Only names from our own list, and only inside this folder.
        if (used)
            kept << name;
        else if (!name.contains(QLatin1Char('/')) && !name.contains(QLatin1Char('\\')))
            QFile::remove(folder + QLatin1Char('/') + name);
    }
    if (kept != before)
        write(listOf(folder), kept.join(QLatin1Char('\n')).toUtf8() + (kept.isEmpty() ? "" : "\n"));
    QSet<QString> asked;
    for (const ShaderLook::File& file : files) {
        if (asked.contains(file.name))
            continue;
        asked << file.name;
        const QString path = folder + QLatin1Char('/') + file.name;
        // A damaged one comes again; its size is enough here, because take() looks at the rest.
        if (QFile::exists(path) ? QFile(path).size() != file.size : !kept.contains(file.name))
            waiting << file;
    }
    next();
}

void LookStore::next() {
    if (waiting.isEmpty())
        return emit done();
    now = waiting.takeFirst();
    QNetworkRequest request{QUrl(now.url)};
    request.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
    request.setPriority(QNetworkRequest::LowPriority);
    reply = network.get(request);
    connect(reply, &QNetworkReply::downloadProgress, this, [this](qint64 received, qint64) {
        if (reply && received > now.size)
            return reply->abort();
        silence.start();
    });
    connect(reply, &QNetworkReply::finished, this, &LookStore::finish);
    silence.start();
}

void LookStore::finish() {
    silence.stop();
    QNetworkReply* ended = reply;
    reply = nullptr;
    ended->deleteLater();
    const QByteArray bytes = ended->error() == QNetworkReply::NoError ? ended->readAll() : QByteArray();
    if (right(bytes, now))
        keep(folder, now, bytes);
    else if (!ended->attribute(QNetworkRequest::HttpStatusCodeAttribute).isValid())
        waiting.clear();        // no internet
    next();
}
