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

ShaderDesk::ShaderDesk(const GraphicsCard& card, QObject* parent) : QObject(parent), card(card), files(QString(), QString()) {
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
    off.line = QStringLiteral("Minecraft as it is, and the most frames per second");
    off.active = active.isEmpty();
    rows << off;
    QStringList shown;
    for (const ShaderLook& look : ShaderLooks::all()) {
        const ShaderLook::File* file = look.file(files.version(), renderer);
        if (!file)
            continue;
        ShaderRow row;
        row.kind = ShaderRow::Kind::Look;
        row.key = look.id;
        row.name = look.name;
        row.line = look.line;
        row.note = look.weight == ShaderLook::Weight::Light ? QStringLiteral("Light") : weak() ? QStringLiteral("Too heavy here") : QStringLiteral("Heavy");
        row.active = active == file->name;
        if (fetching && fetching->id == look.id) {
            row.progress = progress;
            row.note = QStringLiteral("%1%").arg(int(progress * 100));
        }
        shown << file->name;
        rows << row;
    }
    // Iris is not in the game then, so a pack could not be loaded either.
    if (renderer == QLatin1String(ShaderFiles::kMetal))
        return rows << ShaderRow{ShaderRow::Kind::Hint, {}, QStringLiteral("Metal is the fastest here, but shader packs need OpenGL.")};
    if (rows.size() == 1)
        rows << ShaderRow{ShaderRow::Kind::Hint, {}, QStringLiteral("No look was tried on this version yet. Your own packs work.")};
    QVector<ShaderRow> own;
    for (const QString& name : files.packs()) {
        if (shown.contains(name))
            continue;
        ShaderRow row;
        row.kind = ShaderRow::Kind::Pack;
        row.key = name;
        row.name = plainName(name);
        // One of our looks that is not offered here, or an older file of it.
        row.line = ShaderLooks::ofFile(name) ? QStringLiteral("Not tried on this version") : QStringLiteral("Your own pack");
        row.active = active == name;
        own << row;
    }
    rows << ShaderRow{ShaderRow::Kind::Header, {}, QStringLiteral("Your own")};
    if (own.isEmpty())
        rows << ShaderRow{ShaderRow::Kind::Hint, {}, QStringLiteral("Put shader packs into the folder and they show up here.")};
    return rows + own;
}

QString ShaderDesk::status() const {
    if (fetching)
        return QStringLiteral("Getting %1...").arg(fetching->name);
    if (!problem.isEmpty())
        return problem;
    if (!waiting.isEmpty())
        return QStringLiteral("%1 starts with the next game start.").arg(rendererName(waiting));
    const QString said = files.said();
    if (!said.isEmpty())
        return said;
    if (!inGame)
        return QStringLiteral("See and try them in the game, under Shaders.");
    if (active.isEmpty() && weak())
        if (const ShaderLook* look = light())
            return QStringLiteral("On this computer %1 runs best.").arg(look->name);
    return active.isEmpty() ? QStringLiteral("A look costs frames. Off brings them back.")
         : fps > 0 ? QStringLiteral("%1 runs at %2 FPS here.").arg(nameOf(active)).arg(fps)
         : hasLevels() ? QStringLiteral("Low is the fastest, High the prettiest.") : QString();
}

// The lightest look this version has, or nothing.
const ShaderLook* ShaderDesk::light() const {
    for (const ShaderLook& look : ShaderLooks::all())
        if (look.weight == ShaderLook::Weight::Light && look.file(files.version(), renderer))
            return &look;
    return nullptr;
}

ShaderOffer ShaderDesk::offer() const {
    using Action = ShaderOffer::Action;
    const QString gl = QString::fromLatin1(ShaderFiles::kOpenGl);
    const bool openGl = ShaderFiles::canChoose(files.version()) && renderer != gl && waiting.isEmpty()
        && (ShaderLooks::any(files.version(), gl) || renderer == QLatin1String(ShaderFiles::kMetal));
    if (openGl && !ShaderLooks::any(files.version(), renderer))
        return {QStringLiteral("Looks need OpenGL on this version."), QStringLiteral("Use OpenGL"), Action::OpenGl};
    if (openGl && troubled)
        return {QStringLiteral("Some computers draw looks better with OpenGL."), QStringLiteral("Use OpenGL"), Action::OpenGl};
#ifdef Q_OS_WIN
    if (openGl && card.amd)
        return {QStringLiteral("On AMD cards looks work better with OpenGL."), QStringLiteral("Use OpenGL"), Action::OpenGl};
#endif
    if (!waiting.isEmpty()) {
        return {QStringLiteral("Changed your mind?"), QStringLiteral("Keep %1").arg(rendererName(renderer)), waiting == gl ? Action::Vulkan : Action::OpenGl};
    }
    if (!active.isEmpty() && fps > 0 && fps < kComfortable) {
        const int now = level();
        if (hasLevels() && now != 0) {
            const int lighter = now < 0 ? 0 : now - 1;
            return {QStringLiteral("%1 FPS is low. %2 is faster.").arg(fps).arg(levelNames()[lighter]), QStringLiteral("Use %1").arg(levelNames()[lighter]), Action::Level, lighter};
        }
        const ShaderLook* mine = ShaderLooks::ofFile(active);
        const ShaderLook* lighter = light();
        if (lighter && mine && mine->weight == ShaderLook::Weight::Heavy)
            return {QStringLiteral("%1 FPS is low. %2 is lighter.").arg(fps).arg(lighter->name), QStringLiteral("Use %1").arg(lighter->name), Action::Look};
        return {QStringLiteral("%1 FPS is low. This computer is faster without a look.").arg(fps), QStringLiteral("Turn off"), Action::Off};
    }
    // Drawn with OpenGL only because it was asked for here.
    if (const QString usual = files.usualRenderer(); ShaderFiles::canChoose(files.version()) && renderer == gl && active.isEmpty() && usual != gl)
        return {QStringLiteral("This version draws with OpenGL now."), QStringLiteral("Use %1").arg(rendererName(usual)), Action::Vulkan};
    return {};
}

QStringList ShaderDesk::levelNames() {
    return {QStringLiteral("Low"), QStringLiteral("Medium"), QStringLiteral("High")};
}

int ShaderDesk::level() const {
    return active.isEmpty() ? -1 : files.level(active);
}

// What a pack starts with: by the memory of the graphics card, one step more for a light one.
int ShaderDesk::firstLevel(const ShaderLook* look) const {
    const int level = weak() ? 0 : card.megabytes < 7000 ? 1 : 2;
    return look && look->weight == ShaderLook::Weight::Light ? qMin(2, level + 1) : level;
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
        const ShaderLook::File* file = look.file(files.version(), renderer);
        if (!file)
            return;
        const QString path = files.folder() + QLatin1Char('/') + file->name;
        if (same(path, *file))
            return choose(file->name, &look);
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
    if (bytes.size() != wanted.size || QCryptographicHash::hash(bytes, QCryptographicHash::Sha512).toHex() != wanted.sha512) {
        problem = QStringLiteral("%1 arrived damaged and was thrown away. Try again.").arg(look->name);
        return emit changed();
    }
    const QString path = files.folder() + QLatin1Char('/') + wanted.name;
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
        problem = QStringLiteral("%1 could not be saved. Is the disk full?").arg(look->name);
        return emit changed();
    }
    choose(wanted.name, look);
}
