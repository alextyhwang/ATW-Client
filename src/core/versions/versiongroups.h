//
// How the versions are shown to people who don't know their numbers: one group for each big
// version (1.21, 26.4) and the name Mojang gave each update.
//

#ifndef ATW_CORE_VERSIONS_VERSIONGROUPS_H
#define ATW_CORE_VERSIONS_VERSIONGROUPS_H

#include <QString>
#include <QStringList>
#include <QVector>

namespace GameVersions {

struct Group {
    QString id;                 // "1.21"; also names its picture in res/version-icons
    QStringList versions;       // newest first
};

// "1.21" for "1.21.11", "26.4" for "26.4.1".
QString groupOf(const QString& version);
// "Mounts of Mayhem" for "1.21.11".
QString updateName(const QString& version);
// Newest first, from versions that are sorted the same way.
QVector<Group> groups(const QStringList& versions);

} // namespace GameVersions

#endif // ATW_CORE_VERSIONS_VERSIONGROUPS_H
