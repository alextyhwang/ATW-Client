#include "packbook.h"

#include <QCollator>
#include <QColor>
#include <QDir>

#include <algorithm>

#include "packversion.h"

namespace {
bool samePath(const QString& a, const QString& b) {
    return a.compare(b, Qt::CaseInsensitive) == 0;
}

// The pack's file name in the game's folder, if one of its copies is there.
QString installedName(const PackCatalog::Entry& entry, const QString& folder) {
    QStringList paths{entry.pack.info.path};
    paths += entry.otherPaths;
    for (const QString& path : paths) {
        const int slash = path.lastIndexOf(QLatin1Char('/'));
        if (samePath(path.left(slash), folder))
            return path.mid(slash + 1);
    }
    return {};
}

bool hasPath(const PackCatalog::Entry& entry, const QString& path) {
    return samePath(entry.pack.info.path, path)
        || std::any_of(entry.otherPaths.begin(), entry.otherPaths.end(), [&](const QString& other) { return samePath(other, path); });
}
}

QVector<PackSpan> PackText::spans(const QString& text) {
    // Minecraft's text colors. The darkest are lifted to stay readable on a dark list.
    static const QRgb colors[16] = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
                                    0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
    QVector<PackSpan> result;
    PackSpan span;
    auto flush = [&]() {
        if (!span.text.isEmpty())
            result << span;
        span.text.clear();
    };
    for (int i = 0; i < text.size(); ++i) {
        if (text[i] != QChar(0xA7)) {
            span.text += text[i];
            continue;
        }
        flush();
        const QChar code = ++i < text.size() ? text[i].toLower() : QChar();
        const int index = code.isNull() ? -1 : int(QStringLiteral("0123456789abcdef").indexOf(code));
        if (index >= 0) {
            QRgb color = colors[index];
            const int light = qGray(color);
            if (light < 90) {
                const double t = (90 - light) / 180.0 + 0.1;
                auto lift = [t](int part) { return qRound(part + (255 - part) * t); };
                color = qRgb(lift(qRed(color)), lift(qGreen(color)), lift(qBlue(color)));
            }
            span.color = int(color & 0xFFFFFF);
            span.bold = false;
        } else if (code == QLatin1Char('r')) {
            span.color = -1;
            span.bold = false;
        } else if (code == QLatin1Char('l')) {
            span.bold = true;
        }
    }
    flush();
    return result;
}

PackRow PackBook::rowFor(const PackCatalog::Entry& entry) const {
    const PackInfo& info = entry.pack.info;
    const PackVersion::Game& game = PackVersion::current();
    PackRow row;
    row.pack = entry.pack;
    row.text = PackText::displayName(info.fileName());
    row.installedName = installedName(entry, PackPlaces::gameFolder(gameDir));
    row.usable = info.listed;
    row.warn = !info.listed || !info.fits(game.format);
    row.version = PackVersion::describe(info.minFormat, info.maxFormat);
    if (info.state == PackInfo::State::Damaged)
        row.version = QStringLiteral("Damaged");
    row.note = entry.pack.place + (info.folder ? QStringLiteral(" folder") : QString());
    if (info.state == PackInfo::State::Ready && !info.listed)
        row.note = QStringLiteral("Can't be used in ") + game.name;
    row.description = PackText::plain(info.description).trimmed();
    QStringList tip;
    if (!info.description.isEmpty())
        tip << PackText::plain(info.description);
    tip << QDir::toNativeSeparators(info.path);
    for (const QString& path : entry.otherPaths.mid(0, 5))
        tip << QDir::toNativeSeparators(path);
    if (row.warn && row.usable)
        tip << QStringLiteral("Made for another version, so some textures may be missing in %1.").arg(game.name);
    row.tip = tip.join(QLatin1Char('\n'));
    return row;
}

void PackBook::invalidateRows() const {
    cachedEntryCount = -1;
    cachedGameDir.clear();
    cachedEntryRows.clear();
    cachedFittingOrder.clear();
    cachedOtherOrder.clear();
}

void PackBook::ensureRowsCache() const {
    const QVector<PackCatalog::Entry>& entries = catalog.entries();
    if (cachedEntryCount == entries.size() && cachedGameDir == gameDir)
        return;

    cachedEntryRows.clear();
    cachedEntryRows.reserve(entries.size());
    for (const PackCatalog::Entry& entry : entries)
        cachedEntryRows << rowFor(entry);

    cachedFittingOrder.resize(0);
    cachedOtherOrder.resize(0);
    for (int i = 0; i < cachedEntryRows.size(); ++i)
        (cachedEntryRows[i].warn ? cachedOtherOrder : cachedFittingOrder) << i;

    QCollator order;
    order.setCaseSensitivity(Qt::CaseInsensitive);
    order.setNumericMode(true);
    auto less = [&](int left, int right) {
        const PackRow& a = cachedEntryRows[left];
        const PackRow& b = cachedEntryRows[right];
        if (a.installedName.isEmpty() != b.installedName.isEmpty())
            return b.installedName.isEmpty();
        const int names = order.compare(PackText::plain(a.text), PackText::plain(b.text));
        return names ? names < 0 : a.pack.info.path < b.pack.info.path;
    };
    std::sort(cachedFittingOrder.begin(), cachedFittingOrder.end(), less);
    std::sort(cachedOtherOrder.begin(), cachedOtherOrder.end(), less);
    cachedEntryCount = entries.size();
    cachedGameDir = gameDir;
}

QVector<PackRow> PackBook::rows(const QString& search) const {
    const QString folder = PackPlaces::gameFolder(gameDir);
    const QVector<PackCatalog::Entry>& entries = catalog.entries();
    ensureRowsCache();
    QVector<PackRow> rows, fitting, others;
    auto header = [](const QString& text) {
        PackRow row;
        row.kind = PackRow::Kind::Header;
        row.text = text;
        return row;
    };

    rows << header(choice.packs.size() > 1 ? QStringLiteral("In use, top pack wins") : QStringLiteral("In use"));
    QVector<bool> taken(entries.size(), false);
    for (int i = int(choice.packs.size()) - 1; i >= 0; --i) {
        const QString& name = choice.packs[i];
        PackRow row;
        const auto entry = std::find_if(entries.begin(), entries.end(), [&](const PackCatalog::Entry& candidate) {
            return hasPath(candidate, folder + QLatin1Char('/') + name);
        });
        if (entry != entries.end()) {
            row = rowFor(*entry);
            taken[int(entry - entries.begin())] = true;
        } else {
            row.text = PackText::displayName(name);
            row.pack.info.path = folder + QLatin1Char('/') + name;
            row.warn = scanned;
            if (scanned)
                row.version = QStringLiteral("File is missing");
        }
        row.installedName = name;
        row.active = true;
        row.first = i == choice.packs.size() - 1;
        row.last = i == 0;
        rows << row;
    }
    if (choice.packs.isEmpty()) {
        PackRow hint;
        hint.kind = PackRow::Kind::Hint;
        hint.text = QStringLiteral("None. The game shows its own textures.");
        rows << hint;
    }

    const QString wanted = search.trimmed();
    auto addMatching = [&](const QVector<int>& order, QVector<PackRow>& destination) {
        for (const int i : order) {
            if (taken[i])
                continue;
            const PackRow& row = cachedEntryRows[i];
            if (!wanted.isEmpty() && !PackText::plain(row.text).contains(wanted, Qt::CaseInsensitive)
                    && !row.description.contains(wanted, Qt::CaseInsensitive))
                continue;
            destination << row;
        }
    };
    addMatching(cachedFittingOrder, fitting);
    addMatching(cachedOtherOrder, others);
    if (!fitting.isEmpty())
        rows << header(QStringLiteral("For ") + PackVersion::current().name) << fitting;
    if (!others.isEmpty())
        rows << header(QStringLiteral("For other versions")) << others;
    if (scanned && fitting.isEmpty() && others.isEmpty()) {
        PackRow hint;
        hint.kind = PackRow::Kind::Hint;
        hint.text = wanted.isEmpty() ? QStringLiteral("No other packs found on this computer.") : QStringLiteral("No pack matches.");
        rows << hint;
    }
    return rows;
}

QString PackBook::searchHint() const {
    return scanned ? QStringLiteral("Search %1 packs").arg(catalog.entries().size()) : QStringLiteral("Search");
}

bool PackBook::compatible(const PackInfo& pack) {
    return pack.format == PackVersion::current().format;
}

void PackBook::addInstalled(const PackInfo& pack, const QString& name) {
    FoundPack added;
    added.info = pack;
    added.info.path = PackPlaces::gameFolder(gameDir) + QLatin1Char('/') + name;
    added.place = QStringLiteral("ATW Client");
    added.rank = -1;
    catalog.add(added);
    invalidateRows();
}

void PackBook::use(PackSelection::Choice& choice, const QString& name, bool compatible) {
    choice.packs.removeAll(name);
    choice.packs << name;
    if (!compatible && !choice.incompatible.contains(name))
        choice.incompatible << name;
}

void PackBook::remove(PackSelection::Choice& choice, const QString& name) {
    choice.packs.removeAll(name);
    choice.incompatible.removeAll(name);
}

void PackBook::move(PackSelection::Choice& choice, const QString& name, int up) {
    const int from = int(choice.packs.indexOf(name)), to = from + up;
    if (from >= 0 && to >= 0 && to < choice.packs.size())
        choice.packs.move(from, to);
}
