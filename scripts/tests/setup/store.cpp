// A made-up store: every version has a size and arrives at a steady pace, one after the other. Nothing touches the internet.
#include "store.h"

#include <QTimer>

#include "core/versions/versionstore.h"

class VersionInstaller : public QObject {};

double MadeUpStore::megabytesPerSecond = 30;
double MadeUpStore::size = 1000;
QStringList MadeUpStore::queue;
QSet<QString> MadeUpStore::here;
bool MadeUpStore::fails = false;

namespace {
double got = 0;
}

VersionStore::VersionStore(QObject* parent) : QObject(parent), installer(nullptr) {
    got = 0;
    QTimer* beat = new QTimer(this);
    beat->setInterval(100);     // as often as the real one tells
    connect(beat, &QTimer::timeout, this, [this]() {
        if (MadeUpStore::queue.isEmpty() || MadeUpStore::megabytesPerSecond <= 0)
            return;
        const QString id = MadeUpStore::queue.first();
        got += MadeUpStore::megabytesPerSecond / 10;
        if (MadeUpStore::fails) {
            MadeUpStore::fails = false;
            got = 0;
            MadeUpStore::queue.removeFirst();
            emit changed(id);
            emit failed(id, QStringLiteral("No internet connection."));
            return;
        }
        if (got >= MadeUpStore::size) {
            got = 0;
            MadeUpStore::queue.removeFirst();
            MadeUpStore::here << id;
        }
        emit changed(id);
        if (!MadeUpStore::queue.isEmpty())
            emit changed(MadeUpStore::queue.first());
    });
    beat->start();
}

VersionStore::~VersionStore() = default;

VersionStore::State VersionStore::state(const QString& id) const {
    return MadeUpStore::here.contains(id) ? State::Ready : !MadeUpStore::queue.contains(id) ? State::Missing : MadeUpStore::queue.first() == id ? State::Loading : State::Waiting;
}

VersionStore::Progress VersionStore::progress(const QString& id) const {
    if (MadeUpStore::queue.isEmpty() || MadeUpStore::queue.first() != id)
        return {};
    return {qint64(got * 1e6), qint64(MadeUpStore::size * 1e6), QStringLiteral("Downloading")};
}

qint64 VersionStore::missingBytes(const QString& id) const { return MadeUpStore::here.contains(id) ? 0 : qint64(MadeUpStore::size * 1e6); }

void VersionStore::install(const QString& id) {
    if (state(id) != State::Missing)
        return;
    MadeUpStore::queue << id;
    emit changed(id);
}

void VersionStore::cancel(const QString& id) {
    if (!MadeUpStore::queue.contains(id))
        return;
    if (MadeUpStore::queue.first() == id)
        got = 0;
    MadeUpStore::queue.removeAll(id);
    emit changed(id);
}

void VersionStore::remove(const QString& id) {
    MadeUpStore::here.remove(id);
    emit changed(id);
}

void VersionStore::next() {}
void VersionStore::ended(const QString&, const QString&) {}
