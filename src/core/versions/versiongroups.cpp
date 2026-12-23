#include "versiongroups.h"

#include <QVersionNumber>

QString GameVersions::groupOf(const QString& version) {
    return version.section(QLatin1Char('.'), 0, 1);
}

QString GameVersions::updateName(const QString& version) {
    // Each name counts from its first version on.
    static const struct { QVersionNumber since; const char* name; } names[] = {
        {{26, 4}, "Deep Freeze"},          {{26, 3}, "Wilderness Bound"},      {{26, 2}, "Chaos Cubed"},
        {{26, 1}, "Tiny Takeover"},        {{1, 21, 11}, "Mounts of Mayhem"},  {{1, 21, 9}, "The Copper Age"},
        {{1, 21, 6}, "Chase the Skies"},   {{1, 21, 5}, "Spring to Life"},     {{1, 21, 4}, "The Garden Awakens"},
        {{1, 21, 2}, "Bundles of Bravery"}, {{1, 21}, "Tricky Trials"},        {{1, 20, 5}, "Armored Paws"},
        {{1, 20, 3}, "Bats and Pots"},     {{1, 20}, "Trails & Tales"},        {{1, 19}, "The Wild Update"},
        {{1, 18}, "Caves & Cliffs II"},    {{1, 17}, "Caves & Cliffs I"},      {{1, 16}, "Nether Update"},
    };
    const QVersionNumber number = QVersionNumber::fromString(version);
    // A big version newer than this list has no name here yet, and must not get the last one's.
    if (number.majorVersion() > 26 || (number.majorVersion() == 26 && number.minorVersion() > 4))
        return {};
    for (const auto& each : names)
        if (number >= each.since)
            return QLatin1String(each.name);
    return {};
}

QVector<GameVersions::Group> GameVersions::groups(const QStringList& versions) {
    QVector<Group> result;
    for (const QString& version : versions) {
        const QString id = groupOf(version);
        if (result.isEmpty() || result.last().id != id)
            result.append({id, {}});
        result.last().versions << version;
    }
    return result;
}
