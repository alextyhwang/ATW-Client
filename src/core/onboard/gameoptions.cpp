#include "gameoptions.h"

#include <QHash>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSet>

#include <algorithm>

#include "core/onboard/foundgames.h"

namespace {
using GameOptions::Line;

constexpr int kNamedKeys = 1444;        // 1.13's snapshots: keys have names since then
constexpr int kQuoted = 3105;           // 1.19: words are in quotes
constexpr int kSmoothSwitch = 3218;     // 1.19.3: smooth lighting is on or off
constexpr int kPresets = 4671;          // 1.21.11: graphicsPreset in place of graphicsMode

// The numbers of LWJGL 2, which 1.8.9 uses, and the names since 1.13.
const struct { int code; const char* name; } kKeys[] = {
    {0, "unknown"}, {1, "escape"}, {2, "1"}, {3, "2"}, {4, "3"}, {5, "4"}, {6, "5"}, {7, "6"}, {8, "7"}, {9, "8"}, {10, "9"}, {11, "0"},
    {12, "minus"}, {13, "equal"}, {14, "backspace"}, {15, "tab"}, {16, "q"}, {17, "w"}, {18, "e"}, {19, "r"}, {20, "t"}, {21, "y"}, {22, "u"},
    {23, "i"}, {24, "o"}, {25, "p"}, {26, "left.bracket"}, {27, "right.bracket"}, {28, "enter"}, {29, "left.control"}, {30, "a"}, {31, "s"},
    {32, "d"}, {33, "f"}, {34, "g"}, {35, "h"}, {36, "j"}, {37, "k"}, {38, "l"}, {39, "semicolon"}, {40, "apostrophe"}, {41, "grave.accent"},
    {42, "left.shift"}, {43, "backslash"}, {44, "z"}, {45, "x"}, {46, "c"}, {47, "v"}, {48, "b"}, {49, "n"}, {50, "m"}, {51, "comma"},
    {52, "period"}, {53, "slash"}, {54, "right.shift"}, {55, "keypad.multiply"}, {56, "left.alt"}, {57, "space"}, {58, "caps.lock"},
    {59, "f1"}, {60, "f2"}, {61, "f3"}, {62, "f4"}, {63, "f5"}, {64, "f6"}, {65, "f7"}, {66, "f8"}, {67, "f9"}, {68, "f10"}, {69, "num.lock"},
    {70, "scroll.lock"}, {71, "keypad.7"}, {72, "keypad.8"}, {73, "keypad.9"}, {74, "keypad.subtract"}, {75, "keypad.4"}, {76, "keypad.5"},
    {77, "keypad.6"}, {78, "keypad.add"}, {79, "keypad.1"}, {80, "keypad.2"}, {81, "keypad.3"}, {82, "keypad.0"}, {83, "keypad.decimal"},
    {87, "f11"}, {88, "f12"}, {100, "f13"}, {101, "f14"}, {102, "f15"}, {103, "f16"}, {104, "f17"}, {105, "f18"}, {113, "f19"},
    {141, "keypad.equal"}, {156, "keypad.enter"}, {157, "right.control"}, {181, "keypad.divide"}, {183, "print.screen"}, {184, "right.alt"},
    {197, "pause"}, {199, "home"}, {200, "up"}, {201, "page.up"}, {203, "left"}, {205, "right"}, {207, "end"}, {208, "down"}, {209, "page.down"},
    {210, "insert"}, {211, "delete"}, {219, "left.win"}, {220, "right.win"}, {221, "menu"},
};

// Speed and screen belong to this computer and to ATW, the packs are taken over by themselves, and nobody needs to know the last server.
const QSet<QByteArray>& ours() {
    static const QSet<QByteArray> names{"version", "maxFps", "enableVsync", "useVbo", "fboEnable", "fullscreen", "exclusiveFullscreen", "overrideWidth", "overrideHeight",
                                        "fullscreenResolution", "resourcePacks", "incompatibleResourcePacks", "lastServer", "graphicsBackend", "preferredGraphicsBackend",
                                        "startedCleanly", "useNativeTransport", "snooperEnabled", "soundDevice", "onboardAccessibility"};
    return names;
}

bool isBool(const QByteArray& value) { return value == "true" || value == "false"; }

bool isNumber(const QByteArray& value) {
    bool ok = false;
    value.toDouble(&ok);
    return ok;
}

QByteArray unquoted(const QByteArray& value) {
    return value.size() > 1 && value.startsWith('"') && value.endsWith('"') ? value.mid(1, value.size() - 2) : value;
}

QByteArray write(const QVector<Line>& lines) {
    QByteArray text;
    for (const Line& line : lines)
        text += line.name + ':' + line.value + '\n';
    return text;
}

void set(QVector<Line>& lines, const QByteArray& name, const QByteArray& value) {
    for (Line& line : lines)
        if (line.name == name) {
            line.value = value;
            return;
        }
    lines.append({name, value});
}

// The game writes these files in the system's code page, or in UTF-8 since Java 18.
QString decode(const QByteArray& bytes) {
    const QString utf8 = QString::fromUtf8(bytes);
    return utf8.contains(QChar::ReplacementCharacter) ? QString::fromLocal8Bit(bytes) : utf8;
}

// Lunar's copy has the settings of all versions in one list, and some in words of its own ("fov":"70"). What looks like the
// value it stands for is taken.
void applyLunar(QVector<Line>& lines, const QByteArray& lunar) {
    const QJsonObject values = QJsonDocument::fromJson(decode(lunar).toUtf8()).object();
    for (Line& line : lines) {
        const QJsonValue found = values.value(QString::fromUtf8(line.name));
        if (!found.isString() || ours().contains(line.name))
            continue;
        QByteArray value = found.toString().toUtf8();
        if (line.name == "fov" && isNumber(value) && qAbs(value.toDouble()) > 1.001)
            value = QByteArray::number((qBound(30.0, value.toDouble(), 110.0) - 70) / 40);
        const bool same = line.name.startsWith("key_") ? isNumber(line.value) == isNumber(value) && (isNumber(value) || value.startsWith("key."))
            : (isBool(line.value) && isBool(value)) || (isNumber(line.value) && isNumber(value));
        if (same)
            line.value = value;
    }
}

// en_US for en_us. Only plain ones: a language 1.8.9 does not have would leave it without words.
QByteArray classicLanguage(const QByteArray& value) {
    return value.size() == 5 && value[2] == '_' ? value.left(3) + value.mid(3).toUpper() : QByteArray();
}

// A newer value for 1.8.9. Empty: there is none, and 1.8.9 keeps its own.
QByteArray forClassic(const Line& line, const QVector<Line>& all) {
    const QByteArray value = unquoted(line.value);
    if (line.name.startsWith("key_")) {
        int code = 0;
        if (isNumber(value))
            return value;
        return GameOptions::keyCode(value, code) ? QByteArray::number(code) : QByteArray();
    }
    if (line.name == "lang")
        return classicLanguage(value);
    if (line.name == "ao")
        return value == "true" ? QByteArray("2") : value == "false" ? QByteArray("0") : value;
    if (line.name == "guiScale")
        return QByteArray::number(value.toInt() > 3 ? 3 : qMax(0, value.toInt()));
    if (line.name == "gamma")
        return QByteArray::number(qBound(0.0, value.toDouble(), 1.0));
    if (line.name == "renderDistance")
        return QByteArray::number(qBound(2, value.toInt(), 32));
    if (line.name == "mipmapLevels")
        return QByteArray::number(qBound(0, value.toInt(), 4));
    if (line.name == "fancyGraphics" && !isBool(value)) {
        const QByteArray mode = GameOptions::value(all, "graphicsMode"), preset = unquoted(GameOptions::value(all, "graphicsPreset"));
        return mode.isEmpty() && preset.isEmpty() ? QByteArray() : mode == "0" || preset == "fast" ? QByteArray("false") : QByteArray("true");
    }
    return value;
}
}

QVector<GameOptions::Line> GameOptions::read(const QByteArray& text) {
    QVector<Line> lines;
    for (QByteArray line : text.split('\n')) {
        if (line.endsWith('\r'))
            line.chop(1);
        const int colon = int(line.indexOf(':'));
        if (colon > 0)
            lines.append({line.left(colon), line.mid(colon + 1)});
    }
    return lines;
}

QByteArray GameOptions::value(const QVector<Line>& lines, const QByteArray& name) {
    for (const Line& line : lines)
        if (line.name == name)
            return line.value;
    return {};
}

QByteArray GameOptions::keyName(int code) {
    if (code <= -85 && code >= -100) {
        const int button = code + 100;
        return button < 3 ? QByteArray("key.mouse.") + (button == 0 ? "left" : button == 1 ? "right" : "middle") : "key.mouse." + QByteArray::number(button + 1);
    }
    for (const auto& key : kKeys)
        if (key.code == code)
            return QByteArray("key.keyboard.") + key.name;
    return {};
}

bool GameOptions::keyCode(const QByteArray& name, int& code) {
    if (name.startsWith("key.mouse.")) {
        const QByteArray button = name.mid(10);
        const int number = button == "left" ? 1 : button == "right" ? 2 : button == "middle" ? 3 : button.toInt();
        code = number - 101;
        return number >= 1 && number <= 16;
    }
    for (const auto& key : kKeys)
        if (name == QByteArray("key.keyboard.") + key.name) {
            code = key.code;
            return true;
        }
    return false;
}

QByteArray GameOptions::convert(const QByteArray& text, const QByteArray& lunar, const QString& to, const QByteArray& there) {
    QVector<Line> from = read(text), result = read(there);
    applyLunar(from, lunar);
    const int source = value(from, "version").toInt(), target = FoundGames::dataVersionOf(to);
    const bool known = FoundGames::knownVersion(to);

    if (known && target < kNamedKeys) {
        // 1.8.9 has all its options in there from the start, and only those are asked for.
        QVector<Line> wanted;
        for (const Line& line : result)
            if (!ours().contains(line.name)) {
                const QByteArray now = forClassic({line.name, value(from, line.name)}, from);
                if (!now.isEmpty())
                    wanted.append({line.name, now});
            }
        // Keys of mods, and everything where nothing was there before.
        for (const Line& line : from)
            if (!ours().contains(line.name) && value(result, line.name).isEmpty() && (there.isEmpty() || line.name.startsWith("key_")) && source < kNamedKeys)
                wanted.append(line);
        for (const Line& line : wanted)
            set(result, line.name, line.value);
        return write(result);
    }

    // The rest of there is kept: speed settings, and what is not in the other file.
    const bool older = source < kNamedKeys, down = known && source > target;
    QVector<Line> carried;
    for (Line line : from) {
        if (ours().contains(line.name) || (older && line.name == "renderDistance"))     // 1.8.9 sees far with little; newer games do not
            continue;
        if (down) {
            if (target < kQuoted)
                line.value = unquoted(line.value);
            if (line.name == "ao" && target < kSmoothSwitch && isBool(line.value))
                line.value = line.value == "true" ? "2" : "0";
            if (line.name == "graphicsPreset" && target < kPresets) {
                const QByteArray preset = unquoted(line.value);
                line = {"graphicsMode", preset == "fast" ? "0" : preset == "fabulous" ? "2" : "1"};
            }
        }
        carried << line;
    }
    if (older && value(from, "autoJump").isEmpty())
        carried << Line{"autoJump", "false"};          // on by default in some versions, and nobody from 1.8.9 expects it
    if (value(from, "tutorialStep").isEmpty())
        carried << Line{"tutorialStep", "none"};

    // One file has one version. Where there has one already, its lines are of the target's kind, and older ones are not mixed in.
    const bool mixed = !value(result, "version").isEmpty() && value(result, "version").toInt() != (down ? target : source);
    if (mixed)
        result.erase(std::remove_if(result.begin(), result.end(), [](const Line& line) { return !ours().contains(line.name); }), result.end());
    for (const Line& line : carried)
        set(result, line.name, line.value);
    result.erase(std::remove_if(result.begin(), result.end(), [](const Line& line) { return line.name == "version"; }), result.end());
    // Without the line the game takes the file for one from before 1.9, which is right then.
    if (down || source > 0)
        result.prepend({"version", QByteArray::number(down ? target : source)});
    return write(result);
}

QByteArray GameOptions::intoLunar(const QByteArray& lunar, const QByteArray& options) {
    QJsonObject values = QJsonDocument::fromJson(decode(lunar).toUtf8()).object();
    if (values.isEmpty())
        return lunar;
    for (const Line& line : read(options)) {
        const QString name = QString::fromUtf8(line.name);
        if (values.value(name).isString())
            values[name] = decode(line.value);
    }
    // In plain letters, so that the code page Java reads it with does not matter.
    QByteArray json;
    for (const QChar c : QString::fromUtf8(QJsonDocument(values).toJson(QJsonDocument::Compact)))
        json += c.unicode() < 0x80 ? QByteArray(1, char(c.unicode())) : "\\u" + QByteArray::number(c.unicode(), 16).rightJustified(4, '0');
    return json;
}

QStringList GameOptions::packs(const QByteArray& options) {
    QStringList names;
    const QByteArray list = value(read(options), "resourcePacks");
    for (const QJsonValue& each : QJsonDocument::fromJson(decode(list).toUtf8()).array()) {
        const QString name = each.toString();
        // Newer games list their own parts too, which are no files.
        const bool file = name.startsWith(QLatin1String("file/"));
        if (file || (!name.isEmpty() && !name.contains(QLatin1Char('/')) && value(read(options), "version").toInt() < kNamedKeys))
            names << (file ? name.mid(5) : name);
    }
    return names;
}

QByteArray GameOptions::withPacks(const QByteArray& options, const QString& version, const QStringList& packs) {
    QVector<Line> lines = read(options);
    const bool classic = FoundGames::knownVersion(version) && FoundGames::dataVersionOf(version) < kNamedKeys;
    QByteArray list;
    auto add = [&list](const QString& name) {
        list += list.isEmpty() ? "[\"" : ",\"";
        for (const QChar c : name) {
            if (c == QLatin1Char('"') || c == QLatin1Char('\\'))
                list += '\\';
            list += c.unicode() >= 0x20 && c.unicode() < 0x7F ? QByteArray(1, char(c.unicode())) : "\\u" + QByteArray::number(c.unicode(), 16).rightJustified(4, '0');
        }
        list += '"';
    };
    if (!classic)
        add(QStringLiteral("vanilla"));
    for (const QString& name : packs)
        add(classic ? name : QStringLiteral("file/") + name);
    set(lines, "resourcePacks", list.isEmpty() ? QByteArray("[]") : list + ']');
    set(lines, "incompatibleResourcePacks", "[]");
    return write(lines);
}
