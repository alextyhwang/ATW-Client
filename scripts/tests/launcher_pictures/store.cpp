// A made-up store: three versions are here, a download stands at 43 percent and nothing touches the internet.
#include "core/versions/versionstore.h"

#include <QMap>

class VersionInstaller : public QObject {};

namespace {
QMap<QString, qint64> here{{"1.8.9", 1}, {"1.21.11", 1}, {"1.20.1", 1}};
QMap<QString, qint64> coming;
constexpr qint64 kWhole = 820000000;
}

VersionStore::VersionStore(QObject* parent) : QObject(parent), installer(nullptr) {}
VersionStore::~VersionStore() = default;

VersionStore::State VersionStore::state(const QString& id) const {
    return here.contains(id) ? State::Ready : coming.contains(id) ? State::Loading : State::Missing;
}

VersionStore::Progress VersionStore::progress(const QString& id) const { return {coming.value(id), kWhole, QStringLiteral("Downloading")}; }
qint64 VersionStore::missingBytes(const QString& id) const { return here.contains(id) ? 0 : kWhole; }
void VersionStore::install(const QString& id) { coming[id] = kWhole * 43 / 100; emit changed(id); }
void VersionStore::cancel(const QString& id) { coming.remove(id); emit changed(id); }
void VersionStore::remove(const QString& id) { here.remove(id); emit changed(id); }
void VersionStore::next() {}
void VersionStore::ended(const QString&, const QString&) {}
