#include "shaderfiles.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSaveFile>
#include <QVersionNumber>

#include <algorithm>

#include "core/mods/gamemods.h"
#include "core/versions/gameversions.h"
#include "shaderlooks.h"
#include "util/jarentry.h"

namespace {
const QByteArray kBackend = "preferredGraphicsBackend:";
constexpr qint64 kMaxFile = 1024 * 1024;

QByteArray content(const QString& path) {
    QFile file(path);
    return file.open(QIODevice::ReadOnly) && file.size() <= kMaxFile ? file.readAll() : QByteArray();
}

bool replace(const QString& path, const QByteArray& bytes, QString* error = nullptr) {
    QDir().mkpath(QFileInfo(path).path());
    QSaveFile file(path);
    if (file.open(QIODevice::WriteOnly) && file.write(bytes) == bytes.size() && file.commit())
        return true;
    if (error)
        *error = QStringLiteral("Couldn't write %1. Check that the ATW folder is writable.").arg(QFileInfo(path).fileName());
    return false;
}

// ---- Java's .properties: "key=value" lines. Only what these files use.

QString unescaped(const QByteArray& text) {
    const QString from = QString::fromLatin1(text);
    QString out;
    for (qsizetype i = 0; i < from.size(); ++i) {
        if (from[i] != QLatin1Char('\\') || i + 1 == from.size()) {
            out += from[i];
        } else if (from[++i] == QLatin1Char('u') && i + 4 < from.size()) {
            out += QChar(from.mid(i + 1, 4).toUShort(nullptr, 16));
            i += 4;
        } else {
            out += from[i];
        }
    }
    return out;
}

QByteArray escaped(const QString& text) {
    QByteArray out;
    for (const QChar c : text) {
        if (c == QLatin1Char('\\') || (c == QLatin1Char(' ') && out.isEmpty()))
            out += '\\';
        if (c.unicode() < 0x20 || c.unicode() > 0x7E)
            out += "\\u" + QByteArray::number(c.unicode(), 16).rightJustified(4, '0');
        else
            out += char(c.unicode());
    }
    return out;
}

// Where a key's value stands: after its = or :, up to the end of the line.
bool isLineOf(const QByteArray& line, const QByteArray& key) {
    return line.startsWith(key) && line.size() > key.size() && (line[key.size()] == '=' || line[key.size()] == ':');
}

QString value(const QByteArray& text, const QByteArray& key) {
    for (const QByteArray& line : text.split('\n'))
        if (isLineOf(line.trimmed(), key))
            return unescaped(line.trimmed().mid(key.size() + 1));
    return {};
}

void setValue(QByteArray& text, const QByteArray& key, const QByteArray& to) {
    QList<QByteArray> lines = text.split('\n');
    bool found = false;
    for (QByteArray& line : lines) {
        if (!isLineOf(line.trimmed(), key))
            continue;
        const bool windows = line.endsWith('\r');
        line = line.left(line.indexOf(key) + key.size() + 1) + to + (windows ? "\r" : "");
        found = true;
    }
    text = lines.join('\n');
    if (!found) {
        if (!text.isEmpty() && !text.endsWith('\n'))
            text += '\n';
        text += key + '=' + to + '\n';
    }
}

// OptiFine refuses shaders while one of these is on. What they were stays in atw-optifine-before.properties until Off,
// for the game too (GameShaders.settle).
const QList<QPair<QByteArray, QByteArray>> kInTheWay{{"ofFastRender", "false"}, {"ofAaLevel", "0"}, {"ofAfLevel", "1"}};

QJsonObject remembered(const QString& dir) {
    return QJsonDocument::fromJson(content(dir + QStringLiteral("/atw-shaders.json"))).object();
}

void remember(const QString& dir, const QJsonObject& values) {
    if (values != remembered(dir))
        replace(dir + QStringLiteral("/atw-shaders.json"), QJsonDocument(values).toJson());
}
}

const char* const ShaderFiles::kMetal = "metal";
#ifdef Q_OS_MACOS
const char* const ShaderFiles::kOpenGl = "apple";
#else
const char* const ShaderFiles::kOpenGl = "opengl";
#endif

ShaderFiles::ShaderFiles(const QString& version, const QString& gameDir) : id(version), dir(QDir::cleanPath(QDir::fromNativeSeparators(gameDir))) {}

bool ShaderFiles::classic() const {
    return id == QLatin1String(GameVersions::kClassic);
}

QString ShaderFiles::folder() const {
    return dir + QStringLiteral("/shaderpacks");
}

QString ShaderFiles::active() const {
    if (classic()) {
        const QString pack = value(content(dir + QStringLiteral("/optionsshaders.txt")), "shaderPack");
        return pack == QLatin1String("OFF") || pack == QLatin1String("(internal)") ? QString() : pack;
    }
    const QByteArray iris = content(dir + QStringLiteral("/config/iris.properties"));
    return value(iris, "enableShaders") == QLatin1String("false") ? QString() : value(iris, "shaderPack");
}

bool ShaderFiles::use(const QString& pack, QString* error) const {
    if (!classic()) {
        const QString path = dir + QStringLiteral("/config/iris.properties");
        QByteArray iris = content(path);
        // Iris keeps the name of the last pack while shaders are off, and so do we.
        if (!pack.isEmpty())
            setValue(iris, "shaderPack", escaped(pack));
        else if (iris.isEmpty())
            return true;
        setValue(iris, "enableShaders", pack.isEmpty() ? "false" : "true");
        return replace(path, iris, error);
    }
    const QString path = dir + QStringLiteral("/optionsshaders.txt"), other = dir + QStringLiteral("/optionsof.txt");
    const QString keep = dir + QStringLiteral("/atw-optifine-before.properties");
    QByteArray shaders = content(path);
    const bool wasOff = active().isEmpty();
    if (pack.isEmpty() && wasOff)
        return true;
    setValue(shaders, "shaderPack", pack.isEmpty() ? QByteArray("OFF") : escaped(pack));
    QByteArray options = content(other), before = content(keep);
    for (const auto& [key, needed] : kInTheWay) {
        const QByteArray now = value(options, key).toLatin1(), then = value(before, key).toLatin1();
        if (!pack.isEmpty() && !now.isEmpty() && now != needed) {
            setValue(before, key, now);
            setValue(options, key, needed);
        } else if (pack.isEmpty() && !then.isEmpty()) {
            setValue(options, key, then);
        }
    }
    // Drawing the world at twice the size costs four times as much. Whoever wants it can turn it on again for the look.
    const QByteArray size = value(shaders, "renderResMul").toLatin1(), then = value(before, "renderResMul").toLatin1();
    if (!pack.isEmpty() && wasOff && size.toDouble() > 1) {
        setValue(before, "renderResMul", size);
        setValue(shaders, "renderResMul", "1.0");
    } else if (pack.isEmpty() && !then.isEmpty()) {
        setValue(shaders, "renderResMul", then);
    }
    if (!pack.isEmpty() && !before.isEmpty() && !replace(keep, before, error))
        return false;
    if (options != content(other) && !replace(other, options, error))
        return false;
    if (pack.isEmpty())
        QFile::remove(keep);
    return replace(path, shaders, error);
}

QStringList ShaderFiles::packs() const {
    QStringList names;
    for (const QFileInfo& each : QDir(folder()).entryInfoList(QDir::Files | QDir::Dirs | QDir::NoDotAndDotDot, QDir::Name | QDir::IgnoreCase))
        if (each.isDir() ? QFileInfo(each.filePath() + QStringLiteral("/shaders")).isDir() : each.suffix().compare(QLatin1String("zip"), Qt::CaseInsensitive) == 0)
            names << each.fileName();
    return names;
}

// ---- Profiles ----

namespace {
// Lines that go on after a backslash are one.
QList<QPair<QByteArray, QByteArray>> profileLines(const QByteArray& properties) {
    QList<QPair<QByteArray, QByteArray>> found;
    QByteArray whole;
    for (QByteArray line : properties.split('\n')) {
        line = line.trimmed();
        const bool more = line.endsWith('\\');
        whole += more ? line.chopped(1) + ' ' : line;
        if (more)
            continue;
        const qsizetype equals = whole.indexOf('=');
        if (whole.startsWith("profile.") && equals > 8)
            found << qMakePair(whole.mid(8, equals - 8).trimmed(), whole.mid(equals + 1).simplified());
        whole.clear();
    }
    return found;
}

void collect(const QList<QPair<QByteArray, QByteArray>>& all, const QByteArray& name, QMap<QString, QString>& into, int depth) {
    for (const auto& [each, words] : all) {
        if (each != name)
            continue;
        for (QByteArray word : words.split(' ')) {
            if (word.startsWith("profile.")) {
                // One profile builds on another.
                if (depth < 10)
                    collect(all, word.mid(8), into, depth + 1);
                continue;
            }
            const bool off = word.startsWith('!');
            if (off)
                word.remove(0, 1);
            if (word.isEmpty() || word.startsWith("program."))
                continue;   // switches a stage off by itself, not a setting
            const qsizetype equals = word.indexOf('=') >= 0 ? word.indexOf('=') : word.indexOf(':');
            into[QString::fromLatin1(equals > 0 ? word.left(equals) : word)] = off ? QStringLiteral("false") : equals > 0 ? QString::fromLatin1(word.mid(equals + 1)) : QStringLiteral("true");
        }
    }
}

QByteArray propertiesOf(const QString& pack) {
    return QFileInfo(pack).isDir() ? content(pack + QStringLiteral("/shaders/shaders.properties")) : JarEntry::read(pack, "shaders/shaders.properties");
}
}

QMap<QString, QString> ShaderFiles::profile(const QByteArray& properties, const QString& name) {
    QMap<QString, QString> values;
    collect(profileLines(properties), name.toLatin1(), values, 0);
    return values;
}

QStringList ShaderFiles::profiles(const QString& pack) const {
    const ShaderLook* look = ShaderLooks::ofFile(pack);
    const auto lines = profileLines(propertiesOf(folder() + QLatin1Char('/') + pack));
    // The names packs give their three levels, for the player's own.
    QVector<QStringList> known{{QStringLiteral("low"), QStringLiteral("medium"), QStringLiteral("high")}, {QStringLiteral("fast"), QStringLiteral("fancy"), QStringLiteral("fabulous")}};
    if (look && look->profiles.size() == 3)
        known = {look->profiles.join(QLatin1Char('\n')).toLower().split(QLatin1Char('\n'))};
    for (const QStringList& wanted : std::as_const(known)) {
        QStringList found{QString(), QString(), QString()};
        for (const auto& [name, words] : lines) {
            const int level = int(wanted.indexOf(QString::fromLatin1(name).toLower()));
            if (level >= 0)
                found[level] = QString::fromLatin1(name);
        }
        if (!found.contains(QString()))
            return found;
    }
    return {};
}

bool ShaderFiles::setProfile(const QString& pack, const QString& name) const {
    const QMap<QString, QString> values = profile(propertiesOf(folder() + QLatin1Char('/') + pack), name);
    if (values.isEmpty())
        return false;
    const QString path = folder() + QLatin1Char('/') + pack + QStringLiteral(".txt");
    QByteArray text = content(path);
    for (auto each = values.begin(); each != values.end(); ++each)
        setValue(text, each.key().toLatin1(), escaped(each.value()));
    return replace(path, text);
}

// ---- What the page remembers ----

int ShaderFiles::level(const QString& pack) const {
    return remembered(dir)["levels"].toObject()[pack].toInt(-1);
}

void ShaderFiles::setLevel(const QString& pack, int level) const {
    QJsonObject values = remembered(dir), levels = values["levels"].toObject();
    levels[pack] = level;
    values["levels"] = levels;
    remember(dir, values);
}

QString ShaderFiles::said() const {
    return remembered(dir)["said"].toString();
}

void ShaderFiles::say(const QString& text) const {
    QJsonObject values = remembered(dir);
    if (text.isEmpty())
        values.remove(QStringLiteral("said"));
    else
        values["said"] = text;
    remember(dir, values);
}

// ---- The renderer ----

bool ShaderFiles::canChoose(const QString& version) {
    return QVersionNumber::fromString(version) >= QVersionNumber(26, 2);
}

QString ShaderFiles::usualRenderer() const {
#ifdef Q_OS_WIN
    if (classic())
        return QStringLiteral("zink");
#endif
    const GameVersions::Version& version = GameVersions::find(id);
    if (canChoose(id) && Atw::Core::GameMods::rendererOf(version, dir + QStringLiteral("/mods")))
        return QLatin1String(kMetal);
#ifdef Q_OS_MACOS
    // Vulkan goes through MoltenVK there and stutters: its slowest frames took three times as long as with OpenGL (docs/METAL.md).
    return QString::fromLatin1(kOpenGl);
#else
    return version.vulkan ? QStringLiteral("vulkan") : QString::fromLatin1(kOpenGl);
#endif
}

bool ShaderFiles::metalRunsPacks() const {
    const auto& speed = GameVersions::find(id).speed;
    return std::any_of(speed.begin(), speed.end(), [this](const GameVersions::SpeedMod& mod) {
        return mod.without.contains(QStringLiteral("iris")) && Atw::Core::GameMods::besideInstead(dir + QStringLiteral("/mods"), mod.id, QStringLiteral("iris"));
    });
}

QString ShaderFiles::chosenRenderer() const {
    if (!canChoose(id))
        return {};
    for (const QByteArray& line : content(dir + QStringLiteral("/options.txt")).split('\n')) {
        if (!line.startsWith(kBackend))
            continue;
        if (line.contains("opengl"))
            return QString::fromLatin1(kOpenGl);
        if (line.contains("vulkan"))
            return QStringLiteral("vulkan");
    }
    return {};
}

QString ShaderFiles::renderer() const {
    const QString chosen = chosenRenderer();
    return chosen.isEmpty() ? usualRenderer() : chosen;
}

bool ShaderFiles::setRenderer(const QString& renderer) const {
    const QString path = dir + QStringLiteral("/options.txt");
    QList<QByteArray> lines = content(path).split('\n');
    lines.erase(std::remove_if(lines.begin(), lines.end(), [](const QByteArray& line) { return line.startsWith(kBackend) || line.trimmed().isEmpty(); }), lines.end());
    const QByteArray name = renderer == QLatin1String(kMetal) ? QByteArray("default") : renderer == QLatin1String(kOpenGl) ? QByteArray("opengl") : renderer.toLatin1();
    lines << kBackend + '"' + name + '"' << QByteArray();
    return replace(path, lines.join('\n'));
}

// ---- A game that died with a pack ----

QString ShaderFiles::markFile(const QString& gameDir) {
    return QDir(gameDir).filePath(QStringLiteral("atw-shader-loading"));
}

QString ShaderFiles::beforeStart() const {
    const QString mark = markFile(dir);
    if (!QFileInfo::exists(mark)) {
        // Iris for 26.2 (1.11) asks OpenGL for its limits while the game starts, and with Vulkan that ends the game. From 26.3 on it can do both.
        if (id != QLatin1String("26.2") || renderer() != QLatin1String("vulkan") || QDir(dir + QStringLiteral("/mods")).entryList({QStringLiteral("iris*.jar")}, QDir::Files).isEmpty()
                || !setRenderer(QString::fromLatin1(kOpenGl)))
            return {};
        say(QStringLiteral("26.2 needs OpenGL while Iris is on. Turn Iris off to use Vulkan."));
        return QStringLiteral("[Shaders] Iris cannot start with Vulkan on 26.2. Starting with OpenGL.");
    }
    const QStringList lines = QString::fromUtf8(content(mark)).split(QLatin1Char('\n'), Qt::SkipEmptyParts);
    const QString pack = lines.value(0).trimmed(), name = lines.value(1, pack).trimmed();
    use(QString());
    say(QStringLiteral("Shaders are off because the game stopped while it loaded %1.").arg(name.isEmpty() ? QStringLiteral("them") : name));
    QFile::remove(mark);
    return QStringLiteral("[Shaders] The game ended while it loaded %1. Starting without shaders.").arg(pack);
}
