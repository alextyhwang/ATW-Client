#include "versionstore.h"

#include "core/versions/gameversions.h"

VersionStore::VersionStore(QObject* parent) : QObject(parent) {}

VersionStore::State VersionStore::state(const QString& id) const {
    return GameVersions::problem(GameVersions::find(id)).isEmpty() ? State::Ready : State::Missing;
}

VersionStore::Progress VersionStore::progress(const QString&) const {
    return {};
}

qint64 VersionStore::missingBytes(const QString&) const {
    return 0;
}

void VersionStore::install(const QString& id) {
    emit failed(id, QStringLiteral("Downloading versions is not built yet."));
}

void VersionStore::cancel(const QString&) {}

void VersionStore::remove(const QString&) {}
