#include "crashreport.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QRegularExpression>
#include <QSysInfo>
#include <QVector>

#include <algorithm>
#include <utility>

using namespace CrashReport;

namespace {
constexpr qint64 kLogEnd = 256 * 1024, kReportMost = 2 * 1024 * 1024;
constexpr int kFrames = 40, kMergedFrames = 12;     // how far down a stack a mod still counts

QRegularExpression re(const char* pattern, QRegularExpression::PatternOptions options = QRegularExpression::NoPatternOption) {
    return QRegularExpression(QString::fromLatin1(pattern), options);
}

QString text(const QByteArray& bytes) {
    QString words = QString::fromUtf8(bytes);
    if (words.contains(QChar::ReplacementCharacter))
        words = QString::fromLocal8Bit(bytes);
    return words.remove(QLatin1Char('\r'));
}

QString start(const QString& path, qint64 most) {
    QFile file(path);
    return file.open(QIODevice::ReadOnly) ? text(file.read(most)) : QString();
}

QString end(const QString& path, qint64 most) {
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly))
        return {};
    const bool cut = file.size() > most;
    file.seek(qMax<qint64>(0, file.size() - most));
    QByteArray bytes = file.readAll();
    return text(cut ? bytes.mid(bytes.indexOf('\n') + 1) : bytes);
}

// One exception of a chain: what it says, and where it happened.
struct Frame { QString type, method; };
struct Thrown { QString head; QVector<Frame> frames; };

// "Genesis//net.minecraft.class_310.method_1514", "java.base@21.0.13.1/java.lang.Thread.run", "a.B$$Lambda/0x01.get"
Frame frame(QString call) {
    const int twice = int(call.lastIndexOf(QLatin1String("//")));
    if (twice >= 0)
        call = call.mid(twice + 2);
    else if (const int at = int(call.indexOf(QLatin1Char('@'))), slash = int(call.indexOf(QLatin1Char('/'), qMax(0, at))); at >= 0 && slash > at)
        call = call.mid(slash + 1);
    if (const int lambda = int(call.indexOf(QLatin1String("$$Lambda"))); lambda > 0)
        return {call.left(lambda), QString()};
    const int dot = int(call.lastIndexOf(QLatin1Char('.')));
    return {call.left(dot).replace(QLatin1Char('/'), QLatin1Char('.')), call.mid(dot + 1)};
}

QVector<Thrown> chain(const QString& trace) {
    static const QRegularExpression at(re(R"(^\s*at ([^(]+)\()"));
    QVector<Thrown> all;
    bool inFrames = true;
    for (const QString& line : trace.split(QLatin1Char('\n'))) {
        if (const QRegularExpressionMatch found = at.match(line); found.hasMatch()) {
            if (all.isEmpty())
                all.append(Thrown());
            all.last().frames << frame(found.captured(1).trimmed());
            inFrames = true;
        } else if (line.trimmed().isEmpty() || line.trimmed().startsWith(QLatin1String("... "))) {
            continue;
        } else if (inFrames || line.startsWith(QLatin1String("Caused by: "))) {
            all.append({line.trimmed(), {}});
            inFrames = false;
        } else {
            all.last().head += QLatin1Char('\n') + line.trimmed();      // a message of several lines
        }
    }
    return all;
}

// The Java frames of Java's own crash file.
QVector<Frame> fatalFrames(const QString& fatal) {
    static const QRegularExpression line(re(R"(^[Jjv]\s+(?:\d+%?\s+)?(?:!\s+)?(?:c[12]\s+)?([\w.$/+]+\.[\w$<>]+)\()"));
    QVector<Frame> all;
    const int java = int(fatal.indexOf(QLatin1String("\nJava frames:")));
    if (java < 0)
        return all;
    for (const QString& each : fatal.mid(java + 1).split(QLatin1Char('\n')).mid(1)) {
        if (each.trimmed().isEmpty())
            break;
        if (const QRegularExpressionMatch found = line.match(each); found.hasMatch())
            all << frame(found.captured(1));
    }
    return all;
}

// Mods put their methods into the game's classes, with their id in the name: "handler$bhe000$lomka$x", "lomka$x".
int merged(const Frame& at, const ModJars& jars) {
    static const QRegularExpression game(re(R"(^(?:net\.minecraft\.|com\.mojang\.|[a-z]{1,4}$))"));
    if (!game.match(at.type).hasMatch() || !at.method.contains(QLatin1Char('$')))
        return -1;
    for (QString part : at.method.split(QLatin1Char('$')).mid(0, 3)) {
        for (const char* kind : {"handler_", "redirect_", "modify_", "wrapOperation_", "wrapWithCondition_"})
            if (part.startsWith(QLatin1String(kind)))
                part = part.mid(int(qstrlen(kind)));
        if (const int mod = part.size() > 2 ? jars.byId(part) : -1; mod >= 0)
            return mod;
    }
    return -1;
}

struct Blame {
    int mod = -1;
    QString line;
    explicit operator bool() const { return mod >= 0; }
};

// Keeps the first mod that is not ours; ours only counts when no other one is found.
class Search {
public:
    explicit Search(const ModJars& jars) : jars(jars) {}
    bool found(int mod, const QString& line) {
        if (mod < 0)
            return false;
        if (jars.all()[mod].ours) {
            if (!ours)
                ours = {mod, line};
            return false;
        }
        other = {mod, line};
        return true;
    }
    Blame result() const { return other ? other : ours; }

private:
    const ModJars& jars;
    Blame ours, other;
};

bool search(Search& result, const QVector<Frame>& frames, const ModJars& jars, bool inside) {
    for (int i = 0; i < frames.size() && i < kFrames; ++i) {
        const Frame& at = frames[i];
        const QString line = at.type + QLatin1Char('.') + at.method;
        if (result.found(jars.byClass(at.type, inside), line) || (i < kMergedFrames && result.found(merged(at, jars), line)))
            return true;
    }
    return false;
}

QString firstLine(const QString& words) { return words.section(QLatin1Char('\n'), 0, 0).left(300); }

Blame blame(const QVector<Thrown>& thrown, const ModJars& jars) {
    static const QRegularExpression provided(re(R"(provided by '([a-z0-9_-]+)')")), mixin(re(R"(([\w.\-]+\.json)(?::[\w.$/]+)?(?: from mod ([a-z0-9_-]+))?)")),
        fromMod(re(R"((?:from|for|of|in) mod '?([a-z][a-z0-9_-]+)'?)")),
        type(re(R"((?:Could not initialize class |NoClassDefFoundError: (?!Could)|ClassNotFoundException: |UnsupportedClassVersionError: |VerifyError: .*Location:\s+)([\w.$/]+))"));
    Search result(jars);
    // What an exception says is surer than where it passed, and the first cause surer than what followed from it.
    for (int i = int(thrown.size()) - 1; i >= 0; --i) {
        const QString& head = thrown[i].head;
        if (const auto m = provided.match(head); m.hasMatch() && result.found(jars.byId(m.captured(1)), firstLine(head)))
            return result.result();
        for (auto it = mixin.globalMatch(head); it.hasNext();) {
            const auto m = it.next();
            if (result.found(jars.byId(m.captured(2)), firstLine(head)) || result.found(jars.byMixins(m.captured(1)), firstLine(head)))
                return result.result();
        }
        if (const auto m = fromMod.match(head); m.hasMatch() && result.found(jars.byId(m.captured(1)), firstLine(head)))
            return result.result();
        if (const auto m = type.match(head); m.hasMatch() && result.found(jars.byClass(m.captured(1)), firstLine(head)))
            return result.result();
    }
    for (const bool inside : {false, true})
        for (int i = int(thrown.size()) - 1; i >= 0; --i)
            if (search(result, thrown[i].frames, jars, inside))
                return result.result();
    return result.result();
}

bool says(const QVector<Thrown>& thrown, const QRegularExpression& words) {
    return std::any_of(thrown.begin(), thrown.end(), [&words](const Thrown& each) { return words.match(each.head).hasMatch(); });
}

const QRegularExpression& gameMemory() {
    static const QRegularExpression words(re(R"(OutOfMemoryError(?!: (?:unable to create|Metaspace|Cannot reserve|Direct buffer|Map failed)))"));
    return words;
}

const QRegularExpression& pcMemory() {
    static const QRegularExpression words(re(R"(OutOfMemoryError: (?:unable to create|Map failed)|insufficient memory for the Java Runtime|Native memory allocation|Could not reserve enough space|Out of Memory Error|paging file is too small)"));
    return words;
}

const QRegularExpression& badFile() {
    static const QRegularExpression words(re(R"(Zip(?:Exception|Error)|END header|(?:LOC|CEN) header|invalid stored block|invalid distance|Unexpected end of ZLIB|Truncated class file|Incompatible magic value|Invalid or corrupt jarfile|Could not find or load main class)"));
    return words;
}

// What only a start or a game that failed leaves in the log. Other exceptions are there on good days too.
const QRegularExpression& failed() {
    static const QRegularExpression words(re(R"x(Exception in thread "(?:main|Render thread|Client thread|Minecraft main thread)"|#@!@# Game crashed|Could not create the Java Virtual Machine|Error occurred during initialization of (?:VM|boot layer)|Error: (?:Could not find or load main class|Unable to initialize main class|Invalid or corrupt jarfile|A JNI error)|There is insufficient memory for the Java Runtime|A fatal error has been detected by the Java|Unreported exception thrown|An error occurred while launching Lunar Client|Failed to boot Minecraft)x"));
    return words;
}

// The exception that ended the start or the game: the last one at words that say so, or else the last of all.
QString lastTrace(const QString& log) {
    constexpr int kNear = 5;    // lines between the words and the exception
    const auto isFrame = [](const QString& line) { return line.startsWith(QLatin1String("\tat ")) || line.startsWith(QLatin1String("\t...")) || line.startsWith(QLatin1String("Caused by: ")); };
    const QStringList lines = log.split(QLatin1Char('\n'));
    int last = -1, said = -1;
    for (int i = 0; i + 1 < lines.size(); ++i) {
        if (isFrame(lines[i]) || !isFrame(lines[i + 1]))
            continue;
        last = i;
        for (int near = i; near >= 0 && near > i - kNear; --near)
            if (failed().match(lines[near]).hasMatch())
                said = i;
    }
    const int from = said < 0 ? last : said;
    if (from < 0)
        return {};
    int to = from + 1;
    while (to < lines.size() && isFrame(lines[to]))
        ++to;
    return lines.mid(from, to - from).join(QLatin1Char('\n'));
}

QString fabricMessage(const QString& log) {
    static const QRegularExpression begin(re(R"((?:Some of your mods are incompatible with the game or each other|Incompatible mods found|Mod resolution encountered an incompatible mod set)[^\n]*\n)"));
    qsizetype at = -1;
    for (auto it = begin.globalMatch(log); it.hasNext();)
        at = it.next().capturedStart();
    if (at < 0)
        return {};
    QStringList kept;
    for (const QString& line : log.mid(at).split(QLatin1Char('\n')).mid(0, 200)) {
        if (line.startsWith(QLatin1String("\tat ")) || line.startsWith(QLatin1String("Caused by:")))
            break;
        kept << line;
    }
    return kept.join(QLatin1Char('\n'));
}

QString joined(const QStringList& names) {
    return names.size() < 2 ? names.join(QString()) : names.mid(0, names.size() - 1).join(QStringLiteral(", ")) + QStringLiteral(" and ") + names.last();
}

// Fills in what "Start without it" does: the mod and the player's mods that need it. A library or a mod of ours
// alone is never offered.
void offer(Cause& cause, const ModJars& jars, const QVector<int>& mods) {
    QStringList along;
    for (const int mod : mods) {
        const ModJars::Mod& each = jars.all()[mod];
        if (each.ours || each.library)
            continue;
        if (!cause.off.contains(each.file))
            cause.off << each.file;
        for (const int other : jars.needing(mod))
            if (!mods.contains(other) && !jars.all()[other].library && !cause.off.contains(jars.all()[other].file)) {
                cause.off << jars.all()[other].file;
                along << jars.all()[other].name;
            }
    }
    if (!along.isEmpty())
        cause.advice += QStringLiteral(" %1 %2 it and stays off too.").arg(joined(along), along.size() == 1 ? QStringLiteral("needs") : QStringLiteral("need"));
    if (cause.off.isEmpty())
        cause.onlyOurs = jars.others();
}

Cause ofFabric(const QString& message, const ModJars& jars, const QString& version) {
    static const QRegularExpression line(re(R"(-\s+Mod '([^']+)' \(([a-z0-9_-]+)\) (\S+) (requires|is incompatible with|conflicts with|breaks) (.+)$)", QRegularExpression::CaseInsensitiveOption));
    static const QRegularExpression target(re(R"(^(.*?)\s*\bof (?:mod )?(?:'([^']+)' \(([a-z0-9_-]+)\)|([a-z0-9_-]+)))"));
    struct Problem { int mod; QString name, verb, wanted, otherName, other, line; bool missing; };
    QVector<Problem> all;
    const auto added = [&jars](int mod) { return !jars.all()[mod].ours && !jars.all()[mod].speed; };
    for (const QString& each : message.split(QLatin1Char('\n'))) {
        const QRegularExpressionMatch found = line.match(each);
        if (!found.hasMatch())
            continue;
        const QString rest = found.captured(5);
        const QRegularExpressionMatch of = target.match(rest);
        const QString other = of.captured(3).isEmpty() ? of.captured(4) : of.captured(3);
        const int mod = jars.byId(found.captured(2));
        const int there = jars.byId(other);
        Problem problem{mod, mod >= 0 ? jars.all()[mod].name : found.captured(1), found.captured(4).toLower(), of.captured(1),
                        there >= 0 ? jars.all()[there].name : of.captured(2).isEmpty() ? other : of.captured(2), other, each.trimmed(),
                        rest.contains(QLatin1String("missing"))};
        // Sodium says that it does not go with VulkanMod. It was there first; the player added the other one.
        if (problem.verb != QLatin1String("requires") && mod >= 0 && !added(mod) && there >= 0 && added(there)) {
            std::swap(problem.name, problem.otherName);
            problem.mod = there;
            problem.other = found.captured(2);
        }
        all.append(problem);
    }
    Cause cause;
    cause.kind = Kind::Conflict;
    cause.found = firstLine(message);
    cause.sentence = QStringLiteral("Some mods probably do not work together.");
    cause.advice = QStringLiteral("Start it with ATW's mods only, then switch the others on one by one in the Mods tab.");
    if (all.isEmpty()) {
        cause.onlyOurs = jars.others();
        return cause;
    }
    // A mod the player added says more than one of ours that is upset by it.
    const auto theirs = [&added](const Problem& p) { return p.mod >= 0 && added(p.mod); };
    std::stable_sort(all.begin(), all.end(), [&theirs](const Problem& a, const Problem& b) { return theirs(a) > theirs(b); });
    const Problem& first = all.first();
    cause.mod = first.mod;
    cause.found = first.line;
    QVector<int> mods;
    QStringList names;
    for (const Problem& each : all)
        if (each.mod >= 0 && !mods.contains(each.mod)) {
            mods << each.mod;
            names << each.name;
        }
    if (first.mod >= 0 && jars.all()[first.mod].ours) {
        cause.kind = Kind::Ours;
        cause.sentence = QStringLiteral("A part of ATW Client is probably missing: %1.").arg(first.otherName);
        cause.advice = QStringLiteral("Unpack ATW again to get the missing files back.");
        return cause;
    }
    const QString also = names.size() > 1 ? QStringLiteral(" %1 cannot start either.").arg(joined(names.mid(1))) : QString();
    if (first.other == QLatin1String("minecraft")) {
        cause.kind = Kind::OtherVersion;
        cause.sentence = QStringLiteral("It was probably %1. It is made for another Minecraft version, not for %2.").arg(first.name, version) + also;
        cause.advice = QStringLiteral("Look for a %1 made for %2, or start without it.").arg(first.name, version);
    } else if (first.other == QLatin1String("java")) {
        cause.kind = Kind::OtherVersion;
        cause.sentence = QStringLiteral("It was probably %1. It needs another Java than Minecraft %2 has.").arg(first.name, version) + also;
        cause.advice = QStringLiteral("Look for a %1 made for %2, or start without it.").arg(first.name, version);
    } else if (first.verb != QLatin1String("requires")) {
        cause.sentence = QStringLiteral("It was probably %1. It does not work together with %2.").arg(first.name, first.otherName) + also;
        cause.advice = QStringLiteral("Keep one of the two. You can switch mods in the Mods tab.");
    } else if (first.other == QLatin1String("fabricloader")) {
        cause.kind = Kind::OtherVersion;
        cause.sentence = QStringLiteral("It was probably %1. It needs a newer Fabric than this version has.").arg(first.name) + also;
        cause.advice = QStringLiteral("Look for an older %1, or start without it.").arg(first.name);
    } else {
        cause.kind = Kind::NeedsMod;
        cause.sentence = (first.missing ? QStringLiteral("It was probably %1. It needs the mod %2, which is not there.") : QStringLiteral("It was probably %1. It needs another version of %2."))
                             .arg(first.name, first.otherName) + also;
        cause.advice = (first.missing ? QStringLiteral("Put %2 into the mods folder (Mods tab, Manage), or start without %1.") : QStringLiteral("Look for a %1 that fits your %2, or start without it."))
                           .arg(first.name, first.otherName);
    }
    offer(cause, jars, mods);
    return cause;
}

Cause ofMod(const Blame& found, const QVector<Thrown>& thrown, const ModJars& jars, const QString& version) {
    static const QRegularExpression misfit(re(R"((?:NoSuchMethodError|NoSuchFieldError|NoClassDefFoundError|ClassNotFoundException|IncompatibleClassChangeError|AbstractMethodError|IllegalAccessError)\b.*(?:net[./]minecraft|class_\d+|com[./]mojang)|InvalidInjectionException|InjectionError|InvalidMixinException|MixinTargetAlreadyLoaded|ClassMetadataNotFound|InvalidAccessorException)"));
    static const QRegularExpression java(re(R"(UnsupportedClassVersionError|Unsupported class file (?:major )?version)")), lost(re(R"(ClassNotFoundException|NoClassDefFoundError: (?!Could not initialize))"));
    const ModJars::Mod& mod = jars.all()[found.mod];
    Cause cause;
    cause.mod = found.mod;
    cause.found = found.line;
    if (mod.ours) {
        cause.kind = Kind::Ours;
        cause.sentence = QStringLiteral("It was probably ATW Client itself.");
        cause.advice = QStringLiteral("Try again. If it happens again, copy the report and send it to the person you got ATW from.");
        return cause;
    }
    cause.kind = Kind::Mod;
    cause.sentence = QStringLiteral("It was probably %1.").arg(mod.name);
    cause.advice = QStringLiteral("Start without it. You can switch it on again in the Mods tab.");
    if (says(thrown, java)) {
        cause.kind = Kind::OtherVersion;
        cause.sentence = QStringLiteral("It was probably %1. It needs a newer Java than Minecraft %2 has.").arg(mod.name, version);
        cause.advice = QStringLiteral("Look for a %1 made for %2, or start without it.").arg(mod.name, version);
    } else if (says(thrown, misfit)) {
        cause.kind = Kind::OtherVersion;
        cause.sentence = QStringLiteral("It was probably %1. It does not seem to fit Minecraft %2.").arg(mod.name, version);
        cause.advice = QStringLiteral("Look for a newer %1 made for %2, or start without it.").arg(mod.name, version);
    } else if (says(thrown, lost)) {
        cause.kind = Kind::NeedsMod;
        cause.sentence = QStringLiteral("It was probably %1. Something it needs is not there.").arg(mod.name);
        cause.advice = QStringLiteral("See on its page which other mods it needs, or start without it.");
    } else if (mod.library) {
        cause.advice = QStringLiteral("Other mods need it, so it cannot be switched off alone. Start with ATW's mods only to see if that helps.");
    }
    offer(cause, jars, {found.mod});
    return cause;
}

Cause simple(Kind kind, const QString& found, int memoryMb) {
    Cause cause;
    cause.kind = kind;
    cause.found = firstLine(found);
    switch (kind) {
        case Kind::Memory:
            cause.sentence = QStringLiteral("Minecraft probably ran out of memory.");
            cause.advice = QStringLiteral("Give it more memory in the Game tab (now %1 GB), or use fewer mods and lighter resource packs.").arg(memoryMb / 1024.0, 0, 'g', 3);
            break;
        case Kind::PcMemory:
            cause.sentence = QStringLiteral("The computer probably ran out of memory.");
            cause.advice = QStringLiteral("Close other programs. If Minecraft has more than half of the computer's memory, give it less in the Game tab.");
            break;
        case Kind::Graphics:
            cause.sentence = QStringLiteral("It was probably the graphics driver.");
            cause.advice = QStringLiteral("Restart the computer and get the newest driver from NVIDIA, AMD or Intel.");
            break;
        case Kind::Capture:
            cause.sentence = QStringLiteral("It was probably a program that records or draws over the game.");
            cause.advice = QStringLiteral("Close OBS, Overwolf, RivaTuner and the like, then try again.");
            break;
        case Kind::Damaged:
            cause.sentence = QStringLiteral("A file of the game is probably damaged.");
            cause.advice = QStringLiteral("Remove this version in the launcher's version list and download it again. Worlds and settings stay.");
            break;
        case Kind::Arguments:
            cause.sentence = QStringLiteral("Java probably did not accept its settings.");
            cause.advice = QStringLiteral("Look at the Java arguments and the memory in the Game tab.");
            break;
        default:
            break;
    }
    return cause;
}

Cause unknown(const ModJars& jars) {
    Cause cause;
    cause.sentence = QStringLiteral("We don't know why.");
    cause.onlyOurs = jars.others();
    cause.advice = cause.onlyOurs ? QStringLiteral("Start it with ATW's mods only. If that works, one of the other mods is the reason.")
                                  : QStringLiteral("Try again. If it happens again, copy the report and send it to the person you got ATW from.");
    return cause;
}

// A mod's own jar in an exception about a damaged file.
int damagedMod(const QString& words, const ModJars& jars) {
    static const QRegularExpression jar(re(R"(([^\\/\s"'<>|:*?]+\.jar))"));
    for (auto it = jar.globalMatch(words); it.hasNext();)
        if (const int mod = jars.byFile(it.next().captured(1)); mod >= 0 && !jars.all()[mod].ours)
            return mod;
    for (int i = 0; i < jars.all().size(); ++i)
        if (jars.all()[i].damaged)
            return i;
    return -1;
}

Cause ofDamaged(int mod, const QString& found, const ModJars& jars) {
    Cause cause = simple(Kind::Damaged, found, 0);
    if (mod < 0)
        return cause;
    const ModJars::Mod& each = jars.all()[mod];
    cause.mod = mod;
    if (each.ours) {
        cause.sentence = QStringLiteral("A file of ATW Client is probably damaged: %1.").arg(each.file);
        cause.advice = QStringLiteral("Unpack ATW again to get it back.");
        return cause;
    }
    cause.sentence = QStringLiteral("The file of %1 is probably damaged.").arg(each.name);
    cause.advice = QStringLiteral("Get it again from where you got it, or start without it.");
    offer(cause, jars, {mod});
    return cause;
}

Cause ofThrown(const QString& trace, const ModJars& jars, const QString& version, int memoryMb) {
    static const QRegularExpression graphics(re(R"(GLFW error|Pixel format not accelerated|WGL: |(?:Failed|Unable|Couldn't) to (?:create|find|initialize)[^\n]{0,40}(?:window|surface|OpenGL|Vulkan|GPU|graphics device)|VK_ERROR_|DEVICE_LOST|device (?:was )?lost|GL_OUT_OF_MEMORY|No (?:OpenGL|Vulkan) context|does not support OpenGL|SDL_CreateWindow)", QRegularExpression::CaseInsensitiveOption));
    static const QRegularExpression shader(re(R"(ShaderCompileException|irisshaders\.iris\.(?:gl\.shader|shaderpack|pipeline)|coderbot\.iris\.(?:gl\.shader|shaderpack|pipeline))"));
    const QVector<Thrown> thrown = chain(trace);
    for (const Thrown& each : thrown) {
        if (pcMemory().match(each.head).hasMatch())
            return simple(Kind::PcMemory, each.head, memoryMb);
        if (gameMemory().match(each.head).hasMatch())
            return simple(Kind::Memory, each.head, memoryMb);
    }
    for (const Thrown& each : thrown)
        if (badFile().match(each.head).hasMatch())
            return ofDamaged(damagedMod(trace, jars), each.head, jars);
    Blame found = blame(thrown, jars);
    static const QRegularExpression newer(re(R"(Unsupported class file (?:major )?version (\d+))"));
    for (const Thrown& each : thrown)
        if (const auto m = newer.match(each.head); !found && m.hasMatch())
            found = {jars.byClassVersion(m.captured(1).toInt()), firstLine(each.head)};
    const QString id = found ? jars.all()[found.mod].id : QString();
    if (says(thrown, shader) || (id == QLatin1String("iris") && shader.match(found.line).hasMatch())) {
        Cause cause;
        cause.kind = Kind::Shader;
        cause.mod = found.mod;
        cause.found = found.line;
        cause.sentence = QStringLiteral("It was probably the shader look that is switched on.");
        cause.advice = QStringLiteral("Choose another look, or start without shaders.");
        offer(cause, jars, found && id == QLatin1String("iris") ? QVector<int>{found.mod} : QVector<int>());
        return cause;
    }
    // A driver that gives up says so in the first cause; mods only stand in its way.
    if (!thrown.isEmpty() && graphics.match(thrown.last().head).hasMatch())
        return simple(Kind::Graphics, thrown.last().head, memoryMb);
    if (found)
        return ofMod(found, thrown, jars, version);
    Cause cause = unknown(jars);
    if (!thrown.isEmpty())
        cause.found = firstLine(thrown.last().head);
    return cause;
}

Cause ofFatal(const QString& fatal, const ModJars& jars, const QString& version, int memoryMb) {
    static const QRegularExpression native(re(R"(^#?\s*C\s+\[([^\]+]+)(?:\+0x[0-9a-f]+)?\])", QRegularExpression::MultilineOption));
    static const QRegularExpression driver(re(R"(^(?:nvoglv|nvwgf2|nvgpucomp|nvvk|atio6axx|atig|amdvlk|amdxx|amdxc|aticfx|atidxx|ig\w*icd|igvk|igxel|igd\w*umd|igc64|libgallium|opengl32|vulkan-1|d3d\w*|dxgi|dxcore))", QRegularExpression::CaseInsensitiveOption));
    static const QRegularExpression capture(re(R"(^(?:graphics-hook|obs-|ow-|owclient|owexplorer|overwolf|rtss|fraps|bdcap|medal|nvspcap|discordhook|discord_hook|gameoverlay|gameoverlayrenderer|reshade|vk_layer|xsplit|action_x))", QRegularExpression::CaseInsensitiveOption));
    if (pcMemory().match(fatal).hasMatch())
        return simple(Kind::PcMemory, pcMemory().match(fatal).captured(), memoryMb);
    QStringList modules;
    for (auto it = native.globalMatch(fatal); it.hasNext();)
        modules << it.next().captured(1);
    for (const QString& module : modules)
        if (capture.match(module).hasMatch())
            return simple(Kind::Capture, module, memoryMb);
    // The first is where it stopped.
    if (!modules.isEmpty() && driver.match(modules.first()).hasMatch())
        return simple(Kind::Graphics, modules.first(), memoryMb);
    Search result(jars);
    const QVector<Frame> frames = fatalFrames(fatal);
    if (!search(result, frames, jars, false))
        search(result, frames, jars, true);
    if (const Blame found = result.result())
        return ofMod(found, {}, jars, version);
    Cause cause = unknown(jars);
    cause.found = modules.isEmpty() ? QString() : modules.first();
    return cause;
}

// Only what helps: Java's file also has its command line, the environment and pieces of memory in it.
QString usefulFatal(const QString& fatal) {
    static const QRegularExpression wanted(re(R"(^(?:#|Host:|Time:|Current thread|siginfo:|Stack:|Native frames|Java frames|[CVJjv]\s))"));
    QStringList kept;
    for (const QString& line : fatal.split(QLatin1Char('\n')))
        if (wanted.match(line).hasMatch() && line.trimmed() != QLatin1String("#"))
            kept << line.left(400);
    return kept.join(QLatin1Char('\n'));
}
}

Evidence CrashReport::collect(const Ended& ended, const Places& places) {
    Evidence evidence;
    const QDateTime from = ended.started.addSecs(-2);
    // Once it runs, Lunar passes on what is printed with the time and the thread before every line. Its list of
    // the files it starts with says nothing.
    static const QRegularExpression passedOn(re(R"(^\[[\d:.]+\] \[[^\]\n]*\]:? \[STD(?:ERR|OUT)\]: )", QRegularExpression::MultilineOption)),
        files(re(R"(^[^\n]*INFO\] Found (?:external file|classpath URL): [^\n]*\n)", QRegularExpression::MultilineOption));
    evidence.errors = end(places.errors, kLogEnd);
    evidence.output = end(places.output, kLogEnd).remove(passedOn).remove(files);
    evidence.fabric = fabricMessage(evidence.log());
    // A game can survive a crash report, for example of its own server, so only the last minutes count.
    const QDateTime last = std::max(from, ended.ended.addSecs(-120));
    for (const QString& folder : {places.game, places.working}) {
        const QFileInfoList reports = QDir(folder + QStringLiteral("/crash-reports")).entryInfoList({QStringLiteral("crash-*.txt")}, QDir::Files, QDir::Time);
        if (evidence.report.isEmpty() && !reports.isEmpty() && reports.first().lastModified() >= last)
            evidence.report = start(reports.first().filePath(), kReportMost);
    }
    const QFileInfo fatal(QStringLiteral("%1/hs_err_pid%2.log").arg(places.working).arg(ended.pid));
    if (ended.pid && fatal.exists() && fatal.lastModified() >= from)
        evidence.fatal = start(fatal.filePath(), kReportMost).section(QStringLiteral("---------------  P R O C E S S"), 0, 0);
    const QFileInfo marker(places.game + QLatin1Char('/') + QLatin1String(kShaderMarker));
    if (marker.exists() && marker.lastModified() >= from) {
        evidence.shaderMarked = true;
        const QStringList lines = start(marker.filePath(), 1000).split(QLatin1Char('\n'), Qt::SkipEmptyParts);
        evidence.shader = lines.value(1, lines.value(0)).trimmed().left(60);
    }
    return evidence;
}

bool CrashReport::crashed(const Ended& ended, const Evidence& evidence) {
    // The Task Manager and taskkill end a program with 1, PowerShell with -1. The game uses both after a crash, but
    // says so in its log. Windows has codes of its own when the player signs out or closes a window that no
    // longer answers.
    constexpr quint32 kKilled = 1, kStopped = 0xFFFFFFFF, kSignedOut = 0x40010004, kControl = 0xC000013A, kNoAnswer = 0xCFFFFFFF;
    if (ended.quit || ended.shutdown || ended.code == kSignedOut || ended.code == kControl || ended.code == kNoAnswer)
        return false;
#ifndef Q_OS_WIN
    if (ended.code == 9 || ended.code == 15 || ended.code == 137 || ended.code == 143)     // Force Quit
        return false;
#endif
    // Closing took so long that the game's own watchdog ended it: the player had asked for it.
    static const QRegularExpression closing(re(R"(^Description: (?:Client shutdown|Watching Client)\s*$)", QRegularExpression::MultilineOption));
    if (!evidence.fatal.isEmpty())
        return true;
    // Whatever went wrong before, the game closed in good order.
    if (ended.code == 0)
        return false;
    if (!evidence.report.isEmpty())
        return !closing.match(evidence.report).hasMatch();
    return (ended.code != kKilled && ended.code != kStopped) || !evidence.fabric.isEmpty() || failed().match(evidence.log()).hasMatch();
}

Cause CrashReport::find(const Evidence& evidence, const ModJars& jars, const QString& version, int memoryMb) {
    if (!evidence.fabric.isEmpty())
        return ofFabric(evidence.fabric, jars, version);
    Cause cause;
    if (!evidence.report.isEmpty()) {
        // From the exception to the details, which list every mod.
        QString trace = evidence.report.section(QStringLiteral("\nDescription: "), 1).section(QLatin1Char('\n'), 1);
        trace = trace.section(QStringLiteral("\nA detailed walkthrough"), 0, 0).section(QStringLiteral("\n-- "), 0, 0);
        cause = ofThrown(trace, jars, version, memoryMb);
    }
    if (cause.kind == Kind::Unknown && !evidence.fatal.isEmpty())
        cause = ofFatal(evidence.fatal, jars, version, memoryMb);
    // A look was loading, and nothing speaks for another mod.
    const QString id = cause.mod >= 0 ? jars.all()[cause.mod].id : QString();
    if (evidence.shaderMarked && (cause.mod < 0 || id == QLatin1String("iris") || id == QLatin1String("sodium"))) {
        cause = Cause();
        cause.kind = Kind::Shader;
        cause.mod = jars.byId(QStringLiteral("iris"));
        cause.sentence = evidence.shader.isEmpty() ? QStringLiteral("A shader look probably stopped the game. Shaders are off now.")
                                                   : QStringLiteral("The shader look %1 probably stopped the game. Shaders are off now.").arg(evidence.shader);
        cause.advice = QStringLiteral("Try again, and choose another look on the Shaders page.");
        cause.found = QLatin1String(kShaderMarker);
        return cause;
    }
    if (cause.kind == Kind::Unknown && evidence.report.isEmpty() && evidence.fatal.isEmpty()) {
        static const QRegularExpression arguments(re(R"(Unrecognized (?:VM )?option|Unrecognized VM|Invalid (?:maximum|initial) heap size|Conflicting collector combinations|Error: Could not create the Java Virtual Machine|Error occurred during initialization of VM)"));
        const QString late = evidence.log().section(QLatin1Char('\n'), -600);
        if (const auto m = pcMemory().match(late); m.hasMatch())
            cause = simple(Kind::PcMemory, m.captured(), memoryMb);
        else if (const auto a = arguments.match(late); a.hasMatch())
            cause = simple(Kind::Arguments, a.captured(), memoryMb);
        else if (failed().match(evidence.log()).hasMatch() || gameMemory().match(late).hasMatch() || badFile().match(late).hasMatch())
            cause = ofThrown(lastTrace(evidence.log()), jars, version, memoryMb);
        if (cause.kind == Kind::Unknown)
            if (const auto m = badFile().match(late); m.hasMatch() && damagedMod(QString(), jars) >= 0)
                cause = ofDamaged(damagedMod(QString(), jars), m.captured(), jars);
    }
    if (cause.sentence.isEmpty())
        cause = unknown(jars);
    return cause;
}

QString CrashReport::write(const Ended& ended, const Evidence& evidence, const Cause& cause, const ModJars& jars, const QString& version) {
    const qint64 seconds = ended.started.secsTo(ended.ended);
    QStringList lines{QStringLiteral("ATW Client crash report"), QString(),
                      QStringLiteral("Minecraft: ") + version, QStringLiteral("System: ") + QSysInfo::productType() + QLatin1Char(' ') + QSysInfo::kernelVersion(),
                      QStringLiteral("Ended after %1 min %2 s with code %3 (0x%4)").arg(seconds / 60).arg(seconds % 60).arg(qint32(ended.code)).arg(ended.code, 8, 16, QLatin1Char('0')),
                      QStringLiteral("Said: ") + cause.sentence};
    if (!cause.found.isEmpty())
        lines << QStringLiteral("Because of: ") + cause.found;
    if (!jars.all().isEmpty()) {
        lines << QString() << QStringLiteral("Mods that were on:");
        for (const ModJars::Mod& mod : jars.all())
            lines << QStringLiteral("  %1%2").arg(mod.file, mod.ours ? QStringLiteral("  (ATW)") : mod.speed ? QStringLiteral("  (speed mod)") : QString());
    }
    const auto part = [&lines](const QString& title, const QString& text, int most) {
        if (text.trimmed().isEmpty())
            return;
        lines << QString() << QStringLiteral("==== %1 ====").arg(title) << (text.size() > most ? text.left(most) + QStringLiteral("\n[cut]") : text);
    };
    part(QStringLiteral("Fabric"), evidence.fabric, 20000);
    part(QStringLiteral("Crash report"), evidence.report, 60000);
    part(QStringLiteral("Java"), usefulFatal(evidence.fatal), 20000);
    part(QStringLiteral("Errors"), evidence.errors.trimmed().section(QLatin1Char('\n'), -120), 20000);
    part(QStringLiteral("End of the log"), evidence.output.trimmed().section(QLatin1Char('\n'), -120), 25000);
    return lines.join(QLatin1Char('\n')) + QLatin1Char('\n');
}
