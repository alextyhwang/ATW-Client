#include "downloads.h"

#include <QDir>
#include <QFileInfo>
#include <QHttp2Configuration>
#include <QNetworkReply>
#include <QUrl>

#include <algorithm>

#include "core/versions/versionfiles.h"

namespace {
// Measured in docs/DOWNLOADS.md. HTTP/2 puts many files on one connection, and a few connections use a fast line fully.
constexpr int kNetworks = 8, kLargeAtOnce = 6, kAtOnce = 160;
constexpr int kTries = 4;
// Asked for again: one file without a byte for this long, while others arrive, and all of them after a shorter silence.
constexpr qint64 kOneSilentMs = 60000, kAllSilentMs = 20000;

QCryptographicHash::Algorithm kind(const QByteArray& hash) {
    return hash.size() == 40 ? QCryptographicHash::Sha1 : hash.size() == 64 ? QCryptographicHash::Sha256 : QCryptographicHash::Sha512;
}
}

Downloads::Downloads(QObject* parent) : QObject(parent) {
    time.start();
    clock.setInterval(250);
    connect(&clock, &QTimer::timeout, this, &Downloads::tick);
    for (int i = 0; i < kNetworks; ++i)
        networks << new QNetworkAccessManager(this);
}

Downloads::~Downloads() {
    stop();
}

void Downloads::add(const Item& item) {
    waiting << item;
}

void Downloads::start() {
    // The large ones first: what is made from them can be made while the small ones arrive.
    std::stable_sort(waiting.begin(), waiting.end(), [](const Item& a, const Item& b) { return a.first != b.first ? b.first : a.size < b.size; });
    stopped = false;
    lastByte = time.elapsed();
    clock.start();
    next();
}

void Downloads::stop() {
    stopped = true;
    clock.stop();
    waiting.clear();
    const QList<QNetworkReply*> all = running.keys();
    running.clear();
    for (QNetworkReply* reply : all) {
        reply->disconnect(this);
        reply->abort();
        reply->deleteLater();
    }
}

void Downloads::next() {
    if (stopped || (lost > 1 && !running.isEmpty()))
        return;     // one at a time until the internet is back
    int large = int(std::count_if(running.begin(), running.end(), [](const Running& each) { return !each.item.part.isEmpty(); }));
    const qint64 now = time.elapsed();
    for (int i = int(waiting.size()) - 1; i >= 0 && running.size() < kAtOnce; --i) {
        if (waiting[i].notBefore > now || (!waiting[i].part.isEmpty() && large >= kLargeAtOnce))
            continue;
        large += !waiting[i].part.isEmpty();
        const Item item = waiting.takeAt(i);
        get(item);
        if (lost > 1 || stopped)
            break;
    }
}

void Downloads::get(Item item) {
    Running run{item};
    run.lastByte = time.elapsed();
    QNetworkRequest request{QUrl(item.url)};
    request.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
    request.setAttribute(QNetworkRequest::CacheLoadControlAttribute, QNetworkRequest::AlwaysNetwork);
    request.setAttribute(QNetworkRequest::CacheSaveControlAttribute, false);
    request.setRawHeader("User-Agent", "Mozilla/5.0");
    // Without this Qt asks for packed files and unpacks them, and the count of bytes would be off.
    request.setRawHeader("Accept-Encoding", "identity");
    // Without encryption Qt would hold files back on the first connection until it knows whether the server can do HTTP/2.
    request.setAttribute(QNetworkRequest::Http2AllowedAttribute, request.url().scheme() == QLatin1String("https"));
    QHttp2Configuration http2;
    http2.setSessionReceiveWindowSize(128 * 1024 * 1024);
    http2.setStreamReceiveWindowSize(16 * 1024 * 1024);
    request.setHttp2Configuration(http2);
    if (!item.part.isEmpty()) {
        QDir().mkpath(QFileInfo(item.part).path());
        run.file.reset(new QFile(item.part));
        run.sum.reset(new QCryptographicHash(kind(item.hash)));
        if (!run.file->open(QIODevice::ReadWrite))
            return giveUp(Problem::Disk, {}, 0);
        if (run.file->size() > item.size)
            run.file->resize(0);
        run.sum->addData(run.file.data());      // leaves the file at its end
        run.bytes = run.file->size();
        // Complete before, and only not used yet.
        if (run.bytes == item.size) {
            if (run.sum->result().toHex() == item.hash) {
                run.file->close();
                QMetaObject::invokeMethod(this, [this, hash = item.hash]() {
                    if (!stopped)
                        emit arrived(hash, {});
                }, Qt::QueuedConnection);
                return;
            }
            run.file->resize(0);
            run.file->seek(0);
            run.sum->reset();
            run.bytes = 0;
        }
        if (run.bytes > 0)
            request.setRawHeader("Range", "bytes=" + QByteArray::number(run.bytes) + '-');
    }
    turn = (turn + 1) % kNetworks;
    QNetworkReply* reply = networks[turn]->get(request);
    running.insert(reply, run);
    connect(reply, &QNetworkReply::readyRead, this, [this, reply]() { read(reply); });
    connect(reply, &QNetworkReply::finished, this, [this, reply]() { ended(reply); });
}

void Downloads::read(QNetworkReply* reply) {
    const auto found = running.find(reply);
    if (found == running.end())
        return;
    Running& run = *found;
    const int status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
    if (status != 200 && status != 206)
        return;
    lastByte = run.lastByte = time.elapsed();
    lost = 0;
    answered.insert(reply->url().host());
    if (!run.file) {
        moving += reply->bytesAvailable() - run.bytes;
        run.bytes = reply->bytesAvailable();
        if (run.bytes > run.item.size) {
            run.broken = true;
            reply->abort();
        }
        return;
    }
    if (!run.checked) {
        run.checked = true;
        // A server that does not know ranges sends all of it, and one that answers with another part is no use.
        const QByteArray wanted = "bytes " + QByteArray::number(run.bytes) + '-';
        if (status == 200 || !reply->rawHeader("Content-Range").startsWith(wanted)) {
            run.broken = status == 206;
            run.file->resize(0);
            run.file->seek(0);
            run.sum->reset();
            run.bytes = 0;
            moving -= run.item.counted;
            run.item.counted = 0;
        }
        if (run.broken)
            return reply->abort();
    }
    const QByteArray data = reply->readAll();
    if (run.bytes + data.size() > run.item.size) {
        run.broken = true;
        return reply->abort();
    }
    if (run.file->write(data) != data.size() || !run.file->flush())
        return giveUp(Problem::Disk, {}, 0);
    run.sum->addData(data);
    run.bytes += data.size();
    run.item.counted += data.size();
    moving += data.size();
}

void Downloads::ended(QNetworkReply* reply) {
    if (!running.contains(reply))
        return;
    if (reply->error() == QNetworkReply::NoError)
        read(reply);
    if (!running.contains(reply))
        return;     // read() gave up
    const Running run = running.take(reply);
    reply->deleteLater();
    Item item = run.item;
    const int status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
    const QString host = reply->url().host();
    if (reply->error() == QNetworkReply::NoError && !run.broken && run.bytes == item.size) {
        moving -= run.file ? 0 : run.bytes;
        if (!run.file) {
            done += run.bytes;
            given.insert(item.hash, item);
            emit arrived(item.hash, reply->readAll());
        } else if (run.sum->result().toHex() == item.hash) {
            run.file->close();
            emit arrived(item.hash, {});
        } else {
            run.file->resize(0);
            moving -= item.counted;
            item.counted = 0;
            item.tries++;
            item.tries < kTries ? retry(item, 1000) : giveUp(Problem::Damaged, host, status);
        }
        return next();
    }
    if (!run.file)
        moving -= run.bytes;    // the bytes in a part still count
    if (status >= 400 || run.broken || (status == 200 && reply->error() == QNetworkReply::NoError)) {
        // An answer, but not the file. Asking a busy server a little later often helps.
        item.tries++;
        lastByte = time.elapsed();
        if (status == 416)
            QFile::remove(item.part);
        if (item.tries < kTries)
            retry(item, 700 << item.tries);
        else if (item.optional)
            emit skipped(item.hash);
        else
            return giveUp(status >= 400 ? Problem::Server : Problem::Damaged, host, status);
        return next();
    }
    // No answer: the connection is gone, or was never there.
    if (item.optional && ++item.tries >= kTries) {
        emit skipped(item.hash);
        return next();
    }
    lost++;
    const qint64 silent = time.elapsed() - lastByte;
    if (silent > patience || (answered.isEmpty() && lost >= 4 && silent > qMin(patience, 6000)))
        return giveUp(reply->error() == QNetworkReply::SslHandshakeFailedError ? Problem::Clock : answered.isEmpty() || answered.contains(host) ? Problem::Offline : Problem::Server, host, 0);
    retry(item, qMin(4000, 300 * lost));
    next();
}

void Downloads::again(const QByteArray& hash) {
    Item item = given.take(hash);
    done -= item.size;
    item.tries++;
    if (item.tries >= kTries)
        return item.optional ? emit skipped(hash) : giveUp(Problem::Damaged, QUrl(item.url).host(), 200);
    retry(item, 1000);
}

void Downloads::retry(Item item, qint64 wait) {
    item.notBefore = time.elapsed() + wait;
    waiting << item;
}

void Downloads::giveUp(Problem problem, const QString& host, int status) {
    if (stopped)
        return;
    stop();
    emit failed(problem, host, status);
}

void Downloads::tick() {
    const qint64 now = time.elapsed();
    const bool all = now - lastByte > qMin<qint64>(kAllSilentMs, patience);
    for (auto each = running.begin(); each != running.end(); ++each)
        if (!each->silent && now - each->lastByte > (all ? qMin<qint64>(kAllSilentMs, patience) : kOneSilentMs)) {
            each->silent = true;
            QMetaObject::invokeMethod(each.key(), &QNetworkReply::abort, Qt::QueuedConnection);
        }
    next();
}
