#include "shaderdesk.h"

#include <QCryptographicHash>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QNetworkReply>
#include <QSaveFile>

#include "core/versions/gameversions.h"

namespace {
constexpr int kSilentMs = 15000;    // no byte for this long means no internet
constexpr int kComfortable = 50;    // below this many frames per second the page offers something lighter

// A pack's file name without what only its makers need.
QString plainName(QString file) {
    if (file.endsWith(QLatin1String(".zip"), Qt::CaseInsensitive))
        file.chop(4);
    return file.replace(QLatin1Char('_'), QLatin1Char(' '));
}
}

ShaderDesk::ShaderDesk(const GraphicsCard& card, QObject* parent, const QString& store) : QObject(parent), store(store), card(card), files(QString(), QString()) {
    silence.setSingleShot(true);
    silence.setInterval(kSilentMs);
    connect(&silence, &QTimer::timeout, this, [this]() {
        if (reply)
            reply->abort();
    });
}

void ShaderDesk::open(const QString& version, const QString& gameDir, const QString& now, const QString& pack, bool game) {
    const ShaderFiles next(version, gameDir);
    if (next.gameDir() != files.gameDir()) {
        if (reply)
            reply->abort();
        problem.clear();
        waiting.clear();
        troubled = false;
        fps = -1;
    }
    files = next;
    metalRunsPacks = files.metalRunsPacks();
    renderer = now;
    active = pack;
    inGame = game;
    profiles = active.isEmpty() ? QStringList() : files.profiles(active);
    emit changed();
}

static QString rendererName(const QString& renderer) {
    return renderer == QLatin1String(ShaderFiles::kMetal) ? QStringLiteral("Metal") : renderer == QLatin1String("vulkan") ? QStringLiteral("Vulkan") : QStringLiteral("OpenGL");
}

QString ShaderDesk::nameOf(const QString& pack) const {
    const ShaderLook* look = ShaderLooks::ofFile(pack);
    return look ? look->name : plainName(pack);
}

QVector<ShaderRow> ShaderDesk::rows() const {
    QVector<ShaderRow> rows;
    ShaderRow off;
    off.kind = ShaderRow::Kind::Off;
    off.name = QStringLiteral("Off");
    off.active = active.isEmpty();
    rows << off;
    QStringList shown;
    const ShaderLook* first = best();
    QVector<const ShaderLook*> looks;
    if (first)
        looks << first;
    for (const ShaderLook& look : ShaderLooks::all())
        if (&look != first)
            looks << &look;
    for (const ShaderLook* each : looks) {
        const ShaderLook& look = *each;
        const ShaderLook::File* file = offered(look);
        if (!file)
            continue;
        ShaderRow row;
        row.kind = ShaderRow::Kind::Look;
        row.key = look.id;
        row.name = look.name;
        row.line = look.line;
        row.note = each == first ? QStringLiteral("Best here") : look.weight == ShaderLook::Weight::Light ? QStringLiteral("Light") : weak() ? QStringLiteral("Too heavy here") : QStringLiteral("Heavy");
        row.active = active == file->name;
        if (fetching && fetching->id == look.id) {
            row.progress = progress;
            row.note = QStringLiteral("%1%").arg(int(progress * 100));
        }
        shown << file->name;
        rows << row;
    }
    // With Metal Iris is not in the game, so a pack could not be loaded either. The game's page has the offer to change that, if a restart leads to anything.
    const bool without = !packsRun();
    if (without && !openGlHelps())
        return rows.size() > 1 ? rows : rows << ShaderRow{ShaderRow::Kind::Hint, {}, QStringLiteral("No shaders for this version on the Mac yet")};
    if (without)
        return inGame ? rows : rows << ShaderRow{ShaderRow::Kind::Hint, {}, QStringLiteral("Shaders need OpenGL. The game's Shaders page turns it on.")};
    QVector<ShaderRow> own;
    for (const QString& name : files.packs()) {
        if (shown.contains(name))
            continue;
        ShaderRow row;
        row.kind = ShaderRow::Kind::Pack;
        row.key = name;
        row.name = plainName(name);
        // One of our looks that is not offered here, or an older file of it.
        row.line = ShaderLooks::ofFile(name) ? QStringLiteral("Not tested on this version") : QString();
        row.active = active == name;
        own << row;
    }
    if (own.isEmpty())
        return rows.size() > 1 ? rows : rows << ShaderRow{ShaderRow::Kind::Hint, {}, QStringLiteral("No shader packs")};
    if (rows.size() > 1)
        rows << ShaderRow{ShaderRow::Kind::Header, {}, QStringLiteral("Your own")};
    return rows + own;
}

QString ShaderDesk::status() const {
    if (fetching)
        return QStringLiteral("Downloading %1...").arg(fetching->name);
    if (!problem.isEmpty())
        return problem;
    const QString said = files.said();
    if (!said.isEmpty())
        return said;
    // Less than that is in the offer.
    return !active.isEmpty() && fps >= kComfortable ? QStringLiteral("%1 FPS").arg(fps) : QString();
}

// The lightest look this version has, or nothing.
const ShaderLook* ShaderDesk::light() const {
    for (const ShaderLook& look : ShaderLooks::all())
        if (look.weight == ShaderLook::Weight::Light && offered(look))
            return &look;
    return nullptr;
}

// How much one RTX 4070 draws in a second, in millions of pixels, by the chip's own time for its slowest frames in a hundred, measured with the slowest look of each kind (docs/SHADERS.md).
static constexpr double kHeavyHigh = 600, kHeavyMedium = 720, kHeavyLow = 1000, kLightHigh = 720;

// A stable 144 is the aim, also on a faster screen, which would cost the looks a level.
static constexpr int kFastest = 144;

// Only the RTX 4070 was measured. Its memory says roughly how other cards compare.
double ShaderDesk::demand() const {
    return card.screen * qMin(card.rate, kFastest) / (card.megabytes < 5900 ? 0.35 : card.megabytes < 10000 ? 0.55 : card.megabytes < 20000 ? 1 : 1.5);
}

// Light where frames are short, Complementary everywhere else (docs/SHADERS.md).
const ShaderLook* ShaderDesk::best() const {
    const bool little = weak() || demand() > kHeavyLow || (files.classic() && renderer == QLatin1String("apple"));
    const ShaderLook* found = nullptr;
    for (const ShaderLook& look : ShaderLooks::all())
        if (offered(look) && look.id == (little ? QLatin1String("makeup") : QLatin1String("reimagined")))
            found = &look;
    return found || !little ? found : light();
}

// Whether what draws now lets packs run at all: Metal does only with our own build of the mod for it.
bool ShaderDesk::packsRun() const {
    return renderer != QLatin1String(ShaderFiles::kMetal) || metalRunsPacks;
}

const ShaderLook::File* ShaderDesk::offered(const ShaderLook& look) const {
    return packsRun() ? look.file(files.version(), renderer) : nullptr;
}

// Whether a start with OpenGL has a look or a pack of the player's own to offer.
bool ShaderDesk::openGlHelps() const {
    return ShaderLooks::any(files.version(), QString::fromLatin1(ShaderFiles::kOpenGl)) || (!packsRun() && !files.packs().isEmpty());
}

ShaderOffer ShaderDesk::offer() const {
    using Action = ShaderOffer::Action;
    const QString gl = QString::fromLatin1(ShaderFiles::kOpenGl);
    const bool openGl = ShaderFiles::canChoose(files.version()) && renderer != gl && waiting.isEmpty() && openGlHelps();
    if (openGl && !(ShaderLooks::any(files.version(), renderer) && packsRun()))
        return {QStringLiteral("Shaders need OpenGL on this version."), QStringLiteral("Use OpenGL"), Action::OpenGl};
    if (openGl && troubled)
        return {QStringLiteral("Shaders may work better with OpenGL."), QStringLiteral("Use OpenGL"), Action::OpenGl};
#ifdef Q_OS_WIN
    if (openGl && card.amd)
        return {QStringLiteral("Shaders work better with OpenGL on AMD cards."), QStringLiteral("Use OpenGL"), Action::OpenGl};
#endif
    if (!waiting.isEmpty()) {
        return {QStringLiteral("Restart the game to use %1.").arg(rendererName(waiting)), QStringLiteral("Keep %1").arg(rendererName(renderer)), waiting == gl ? Action::Vulkan : Action::OpenGl};
    }
    if (!active.isEmpty() && fps > 0 && fps < kComfortable) {
        const int now = level();
        if (hasLevels() && now != 0) {
            const int lighter = now < 0 ? 0 : now - 1;
            return {QStringLiteral("Only %1 FPS").arg(fps), QStringLiteral("Use %1").arg(levelNames()[lighter]), Action::Level, lighter};
        }
        const ShaderLook* mine = ShaderLooks::ofFile(active);
        const ShaderLook* lighter = light();
        if (lighter && mine && mine->weight == ShaderLook::Weight::Heavy)
            return {QStringLiteral("Only %1 FPS").arg(fps), QStringLiteral("Use %1").arg(lighter->name), Action::Look};
        return {QStringLiteral("Only %1 FPS").arg(fps), QStringLiteral("Turn off"), Action::Off};
    }
    // Drawn with OpenGL only because it was asked for here.
    if (const QString usual = files.usualRenderer(); ShaderFiles::canChoose(files.version()) && renderer == gl && active.isEmpty() && usual != gl)
        return {QStringLiteral("Only shaders need OpenGL."), QStringLiteral("Use %1").arg(rendererName(usual)), Action::Vulkan};
    return {};
}

QStringList ShaderDesk::levelNames() {
    return {QStringLiteral("Low"), QStringLiteral("Medium"), QStringLiteral("High")};
}

int ShaderDesk::level() const {
    return active.isEmpty() ? -1 : files.level(active);
}

// What a pack starts with, by the memory of the graphics card and what the screen asks of it (docs/SHADERS.md has the table).
int ShaderDesk::firstLevel(const ShaderLook* look) const {
    const bool light = look && look->weight == ShaderLook::Weight::Light, apple = renderer == QLatin1String("apple");
    if (weak() || (apple && files.classic()))
        return 0;
    // A Mac shares its memory with the graphics chip, so its size says little: an M3 Pro draws Complementary at 92 FPS on Low and 63 on Medium.
    if (apple || renderer == QLatin1String(ShaderFiles::kMetal))
        return light ? 1 : 0;
    // Cards sold with 6 GB say a little less.
    if (light)
        return demand() > kLightHigh ? 1 : 2;
    return qMin(card.megabytes < 5900 ? 0 : card.megabytes < 10000 ? 1 : 2, demand() > kHeavyMedium ? 0 : demand() > kHeavyHigh ? 1 : 2);
}

// ---- Choosing ----

void ShaderDesk::use(const QString& key) {
    problem.clear();
    if (reply) {
        // Another choice while one is on its way ends that one; the same again changes nothing.
        if (fetching && fetching->id == key)
            return;
        reply->abort();
        problem.clear();
    }
    if (key.isEmpty())
        return choose(QString(), nullptr);
    for (const ShaderLook& look : ShaderLooks::all()) {
        if (look.id != key)
            continue;
        const ShaderLook::File* file = offered(look);
        if (!file)
            return;
        const QString path = files.folder() + QLatin1Char('/') + file->name;
        if (same(path, *file))
            return choose(file->name, &look);
        const QByteArray here = LookStore::take(store, *file);
        if (!here.isEmpty())
            return put(*file, here) ? choose(file->name, &look) : emit changed();
        return fetch(look, *file);
    }
    if (files.packs().contains(key))
        choose(key, nullptr);
}

void ShaderDesk::choose(const QString& pack, const ShaderLook* look) {
    files.say(QString());
    fps = -1;
    if (!pack.isEmpty() && files.level(pack) < 0) {
        // The player's own pack keeps its own settings.
        const QStringList known = look ? files.profiles(pack) : QStringList();
        if (!known.isEmpty() && files.setProfile(pack, known[firstLevel(look)]))
            files.setLevel(pack, firstLevel(look));
    }
    active = pack;
    profiles = pack.isEmpty() ? QStringList() : files.profiles(pack);
    emit load(pack);
    emit changed();
}

void ShaderDesk::setLevel(int level) {
    if (active.isEmpty() || level < 0 || level >= profiles.size() || level == files.level(active))
        return;
    if (!files.setProfile(active, profiles[level])) {
        problem = QStringLiteral("Couldn't save that. Check that the ATW folder is writable.");
        return emit changed();
    }
    files.setLevel(active, level);
    fps = -1;
    emit load(active);
    emit changed();
}

void ShaderDesk::take(ShaderOffer::Action action, int level) {
    switch (action) {
    case ShaderOffer::Action::OpenGl:
    case ShaderOffer::Action::Vulkan: {
        // Vulkan here means away from OpenGL: to what draws now, or else to what the version draws with by itself.
        const QString usual = files.usualRenderer(), gl = QString::fromLatin1(ShaderFiles::kOpenGl);
        const QString next = action == ShaderOffer::Action::OpenGl ? gl : renderer != gl ? renderer : usual != gl ? usual : QStringLiteral("vulkan");
        troubled = false;
        // In the launcher the next start is the only one there is, so it is simply that from now on.
        waiting = inGame && next != renderer ? next : QString();
        if (!inGame)
            renderer = next;
        // The game knows Apple's OpenGL as opengl too.
        emit rendererWanted(next == gl ? QStringLiteral("opengl") : next);
        break;
    }
    case ShaderOffer::Action::Level: return setLevel(level);
    case ShaderOffer::Action::Off: return use(QString());
    case ShaderOffer::Action::Look: return use(light() ? light()->id : QString());
    case ShaderOffer::Action::None: break;
    }
    emit changed();
}

void ShaderDesk::failed(const QString& pack) {
    active.clear();
    profiles.clear();
    troubled = true;
    fps = -1;
    files.say(QStringLiteral("%1 does not work here, so shaders are off again.").arg(nameOf(pack)));
    emit changed();
}

void ShaderDesk::measured(int now) {
    fps = now;
    emit changed();
}

// ---- Getting a pack ----

bool ShaderDesk::same(const QString& path, const ShaderLook::File& file) {
    QFile there(path);
    QCryptographicHash hash(QCryptographicHash::Sha512);
    return there.size() == file.size && there.open(QIODevice::ReadOnly) && hash.addData(&there) && hash.result().toHex() == file.sha512;
}

void ShaderDesk::fetch(const ShaderLook& look, const ShaderLook::File& file) {
    fetching = &look;
    wanted = file;
    progress = 0;
    QNetworkRequest request{QUrl(file.url)};
    request.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
    reply = network.get(request);
    connect(reply, &QNetworkReply::downloadProgress, this, [this](qint64 received, qint64) {
        if (received > wanted.size)
            return reply->abort();
        silence.start();
        const double now = double(received) / double(wanted.size);
        if (int(now * 100) == int(progress * 100))
            return;
        progress = now;
        emit changed();
    });
    connect(reply, &QNetworkReply::finished, this, &ShaderDesk::finish);
    silence.start();
    emit changed();
}

void ShaderDesk::finish() {
    silence.stop();
    const ShaderLook* look = fetching;
    QNetworkReply* done = reply;
    reply = nullptr;
    fetching = nullptr;
    done->deleteLater();
    const QByteArray bytes = done->error() == QNetworkReply::NoError ? done->readAll() : QByteArray();
    const bool answered = done->attribute(QNetworkRequest::HttpStatusCodeAttribute).isValid();
    if (bytes.isEmpty()) {
        problem = answered ? QStringLiteral("%1 could not be downloaded. Try again later.").arg(look->name)
                           : QStringLiteral("No internet. %1 has to be downloaded once.").arg(look->name);
        return emit changed();
    }
    if (!LookStore::right(bytes, wanted)) {
        problem = QStringLiteral("%1 arrived damaged and was thrown away. Try again.").arg(look->name);
        return emit changed();
    }
    LookStore::keep(store, wanted, bytes);      // for the other versions
    if (!put(wanted, bytes))
        return emit changed();
    choose(wanted.name, look);
}

bool ShaderDesk::put(const ShaderLook::File& pack, const QByteArray& bytes) {
    const QString path = files.folder() + QLatin1Char('/') + pack.name;
    QDir().mkpath(files.folder());
    // A file of this name that is not the one we know belongs to the player, or was cut off once. It stays, under another name.
    if (QFileInfo::exists(path)) {
        QString kept;
        for (int number = 1; kept.isEmpty() || QFileInfo::exists(kept); ++number)
            kept = path.chopped(4) + (number == 1 ? QStringLiteral(" (old).zip") : QStringLiteral(" (old %1).zip").arg(number));
        QFile::rename(path, kept);
    }
    QSaveFile file(path);
    if (!file.open(QIODevice::WriteOnly) || file.write(bytes) != bytes.size() || !file.commit()) {
        problem = QStringLiteral("%1 could not be saved. Is the disk full?").arg(nameOf(pack.name));
        return false;
    }
    return true;
}
