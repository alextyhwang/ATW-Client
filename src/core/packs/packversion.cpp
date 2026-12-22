#include "packversion.h"

#include "core/versions/gameversions.h"

namespace {
struct Release {
    int format;
    const char* first;
    const char* last;
};

// Releases only; https://minecraft.wiki/w/Pack_format. A snapshot's format counts as the
// release that followed it.
const Release kReleases[] = {
    {1, "1.6", "1.8.9"},       {2, "1.9", "1.10.2"},      {3, "1.11", "1.12.2"},    {4, "1.13", "1.14.4"},
    {5, "1.15", "1.16.1"},     {6, "1.16.2", "1.16.5"},   {7, "1.17", "1.17.1"},    {8, "1.18", "1.18.2"},
    {9, "1.19", "1.19.2"},     {12, "1.19.3", "1.19.3"},  {13, "1.19.4", "1.19.4"}, {15, "1.20", "1.20.1"},
    {18, "1.20.2", "1.20.2"},  {22, "1.20.3", "1.20.4"},  {32, "1.20.5", "1.20.6"}, {34, "1.21", "1.21.1"},
    {42, "1.21.2", "1.21.3"},  {46, "1.21.4", "1.21.4"},  {55, "1.21.5", "1.21.5"}, {63, "1.21.6", "1.21.6"},
    {64, "1.21.7", "1.21.8"},  {69, "1.21.9", "1.21.10"}, {75, "1.21.11", "1.21.11"}, {84, "26.1", "26.1.2"},
    {88, "26.2", "26.2"},      {97, "26.3", "26.3"},      {104, "26.4", "26.4.1"},
};

const Release* releaseFor(int format) {
    for (const Release& release : kReleases)
        if (format <= release.format)
            return &release;
    return nullptr;   // newer than this table
}
}

namespace {
PackVersion::Game chosen{QString::fromLatin1(GameVersions::kClassic), 1};
}

const PackVersion::Game& PackVersion::current() {
    return chosen;
}

void PackVersion::setCurrent(const QString& version) {
    const GameVersions::Version& game = GameVersions::find(version);
    chosen = {game.id, game.packFormat};
}

bool PackVersion::classic() {
    return chosen.name == QLatin1String(GameVersions::kClassic);
}

QString PackVersion::describe(int minFormat, int maxFormat) {
    if (minFormat < 1)
        return {};
    const Release* from = releaseFor(minFormat);
    const Release* to = releaseFor(maxFormat);
    if (!from)
        return QStringLiteral("Newer than ") + QLatin1String(std::end(kReleases)[-1].last);
    const QString first = QLatin1String(from->first);
    if (!to)
        return first + QStringLiteral(" or newer");
    const QString last = QLatin1String(to->last);
    return first == last ? first : first + QStringLiteral(" - ") + last;
}
