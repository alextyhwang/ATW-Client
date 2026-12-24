#include "reportcleaner.h"

#include <QDir>
#include <QFile>
#include <QHostAddress>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QSet>
#include <QSysInfo>
#include <QUrl>

#include <algorithm>

#include "util/fs.h"

namespace {
using Option = QRegularExpression::PatternOption;

QRegularExpression any(const char* pattern) {
    return QRegularExpression(QString::fromLatin1(pattern), Option::CaseInsensitiveOption | Option::UseUnicodePropertiesOption);
}

QRegularExpression exact(const char* pattern) {
    return QRegularExpression(QString::fromLatin1(pattern), Option::UseUnicodePropertiesOption);
}

// Longest first, so that a name inside a longer one leaves nothing behind.
QStringList sorted(QStringList all) {
    all.removeDuplicates();
    all.removeAll(QString());
    std::sort(all.begin(), all.end(), [](const QString& a, const QString& b) { return a.size() > b.size(); });
    return all;
}

// The same text as a log in another encoding shows it.
QStringList spellings(const QString& text) {
    return {text, QString::fromLatin1(text.toUtf8()), QString::fromLocal8Bit(text.toUtf8()), QString::fromUtf8(text.toLocal8Bit()), QString::fromUtf8(text.toLatin1())};
}

// With either slash, doubled ones and as part of an address.
QString folderPattern(const QString& folder) {
    QStringList parts;
    for (const QString& part : QDir::fromNativeSeparators(folder).split(QLatin1Char('/'), Qt::SkipEmptyParts)) {
        const QString url = QString::fromLatin1(part.toUtf8().toPercentEncoding());
        const QString plain = QRegularExpression::escape(part);
        parts << (url == part ? plain : QStringLiteral("(?:%1|%2)").arg(plain, QRegularExpression::escape(url)));
    }
    return parts.join(QStringLiteral("[\\\\/]+"));
}

// Java's command line and what is set around it, in the forms of a crash report, of Java's own file and of a log.
QString withoutCommandLine(const QString& text) {
    static const QRegularExpression line(any(R"(^(\W*(?:JVM Flags|jvm_args|java_command|java_class_path(?: \(initial\))?|Command Line|VM Arguments|Launcher Type|JAVA_TOOL_OPTIONS|_JAVA_OPTIONS|JDK_JAVA_OPTIONS|PATH|USERNAME|USERPROFILE|COMPUTERNAME|Program arguments|Arguments)\s*[:=])(.*)$)"));
    static const QRegularExpression block(any(R"(^\W*(?:VM Arguments|Environment Variables)\s*:\s*$)"));
    static const QRegularExpression argument(any(R"((--?(?:access[-_]?token|username|uuid|xuid|client[-_]?id|user[-_]?properties|user[-_]?type|session|server|port|quickPlay\w*|launchId|installationId|gameDir|assetsDir)\b["',\s=]+)("[^"]*"|[^\s,\]]+))"));
    QStringList kept;
    bool inside = false;
    for (const QString& each : text.split(QLatin1Char('\n'))) {
        if (inside && !each.trimmed().isEmpty())
            continue;
        inside = false;
        if (block.match(each).hasMatch()) {
            inside = true;
            kept << each.trimmed() + QStringLiteral(" <removed>");
        } else if (const QRegularExpressionMatch found = line.match(each); found.hasMatch()) {
            kept << found.captured(1) + QStringLiteral(" <removed>");
        } else {
            QString rest = each;
            kept << rest.replace(argument, QStringLiteral("\\1<removed>"));
        }
    }
    return kept.join(QLatin1Char('\n'));
}

QString withoutAddresses(const QString& text) {
    // Package names look like hosts, but start with one of these.
    static const QSet<QString> packages{"com", "net", "org", "io", "me", "dev", "de", "eu", "fr", "uk", "nl", "ca", "ru", "cn", "jp", "it", "gg", "xyz", "java", "javax", "jdk", "sun"};
    static const QSet<QString> tops{"com", "net", "org", "io", "me", "dev", "gg", "xyz", "eu", "de", "uk", "us", "fr", "nl", "ca", "au", "info", "club", "fun", "pro", "online", "host",
                                    "tv", "co", "app", "games", "gay", "lol", "life", "live", "network", "cc", "su", "ru", "pl", "se", "ch", "at", "be", "br", "jp", "kr", "cn", "tk", "ml", "ga",
                                    "site", "space", "store", "tech", "world", "zone", "mc", "local", "lan", "internal", "localhost", "minehut", "aternos"};
    static const QRegularExpression frame(exact(R"(^\s*(?:at\s|[JjvVC]\s{1,2}\S))"));
    static const QRegularExpression four(exact(R"((?<![\w.@+-])(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?![\w.+-]*[A-Za-z+])(?!\.\d)(:\d{1,5})?)"));
    static const QRegularExpression six(any(R"((?<![\w:.$])\[?((?:[0-9a-f]{0,4}:){2,7}[0-9a-f]{0,4})(?:%\w+)?\]?(?![\w:$]))"));
    static const QRegularExpression host(any(R"((?<![\w./\\@$-])((?:[a-z0-9_](?:[a-z0-9_-]*[a-z0-9_])?\.)+([a-z]{2,12}))\.?(:\d{1,5})?(?![\w$(\\-]|/(?!<address>)|\.\w))"));
    static const QRegularExpression ported(any(R"((?<![\w./\\@$-])([a-z0-9_-]+(?:\.[a-z0-9_-]+)+)\.?(?::|, ?|/)(\d{4,5})(?!\w))"));
    static const QRegularExpression joining(any(R"(\b(Connecting to|Joining server|Server address|Server IP|Pinging|Disconnected from|Connected to|Lost connection to|Can't ping|Couldn't resolve|Unknown host|UnknownHostException)\b(\W{1,3})([^\s,;]+)(,? ?:?\d{2,5}\b)?)"));
    static const QRegularExpression source(any(R"(\.(?:java|kt|scala|groovy|json|jar|dll|exe|txt|log|png|properties|toml|class|cpp|c|h|so|dylib|zip|yml|cfg|dat)$)"));
    const QString gone = QStringLiteral("<address>");
    QStringList lines = text.split(QLatin1Char('\n'));
    for (QString& line : lines) {
        if (frame.match(line).hasMatch())
            continue;
        line.replace(joining, QStringLiteral("\\1\\2") + gone);
        const auto replace = [&line](const QRegularExpression& pattern, const auto& wanted) {
            QString made;
            qsizetype from = 0;
            for (auto it = pattern.globalMatch(line); it.hasNext();) {
                const QRegularExpressionMatch match = it.next();
                if (!wanted(match))
                    continue;
                made += line.mid(from, match.capturedStart() - from) + QStringLiteral("<address>");
                from = match.capturedEnd();
            }
            if (from)
                line = made + line.mid(from);
        };
        replace(four, [&line](const QRegularExpressionMatch& m) {
            // "OpenGL 4.6.0.0" and "version 10.0.1.2" are no computers; one with a port is.
            static const QRegularExpression number(any(R"((?:version|build|driver|java|jre|jdk|vm|windows \d*|v)[ :("']*$)"));
            // The crash report's list of programs in the game: "zip.dll:About it:21.0.13.1:Maker"
            static const QRegularExpression module(any(R"(^\s+[^:/\\]+\.(?:dll|exe|drv|acm|cpl):)"));
            for (int i = 1; i <= 4; ++i)
                if (m.captured(i).toInt() > 255)
                    return false;
            return !m.captured(5).isEmpty() || !(module.match(line).hasMatch() || number.match(line.left(m.capturedStart())).hasMatch());
        });
        // A time of day and C++'s "::" look alike, so Qt decides.
        replace(six, [](const QRegularExpressionMatch& m) {
            const QString words = m.captured(1);
            return words.count(QLatin1Char(':')) >= 2 && words.size() > 4 && QHostAddress(words).protocol() == QAbstractSocket::IPv6Protocol;
        });
        replace(host, [](const QRegularExpressionMatch& m) {
            const QString top = m.captured(2).toLower(), first = m.captured(1).section(QLatin1Char('.'), 0, 0).toLower();
            return tops.contains(top) && (!packages.contains(first) || !m.captured(3).isEmpty());
        });
        replace(ported, [](const QRegularExpressionMatch& m) { return m.captured(1).contains(any("[a-z]")) && !source.match(m.captured(1)).hasMatch(); });
    }
    return lines.join(QLatin1Char('\n'));
}
}

ReportCleaner::Known ReportCleaner::thisComputer() {
    Known known;
    known.package = FS::getPackageRoot();
    // The address this copy gets its updates from is only for the people it was given to.
    if (QFile note(known.package + QStringLiteral("/versions/update.json")); note.open(QIODevice::ReadOnly)) {
        const QUrl address(QJsonDocument::fromJson(note.readAll()).object()[QStringLiteral("address")].toString());
        known.hosts << address.host();
        known.ids << address.path().split(QLatin1Char('/'), Qt::SkipEmptyParts).value(1);
    }
    known.homes << QDir::homePath() << qEnvironmentVariable("USERPROFILE") << qEnvironmentVariable("HOME");
    known.names << qEnvironmentVariable("USERNAME") << qEnvironmentVariable("USER") << QDir(QDir::homePath()).dirName() << QSysInfo::machineHostName();
    return known;
}

QString ReportCleaner::clean(QString text, const Known& known) {
    text.replace(QStringLiteral("\r\n"), QStringLiteral("\n"));
    static const QRegularExpression unseen(exact(R"([\x00-\x08\x0b-\x1f\x7f])"));
    text.remove(unseen);
    text = withoutCommandLine(text);

    // Tokens. A saved sign-in is three parts of letters and digits, the first starting with "eyJ".
    static const QRegularExpression jwt(exact(R"(eyJ[\w-]{5,}(?:\.[\w-]*){0,2})"));
    static const QRegularExpression sessionLine(any(R"((Session ID is )[^)\r\n]+)"));
    static const QRegularExpression tokenPair(any(R"(\btoken:[^\s"',)]+)"));
    static const QRegularExpression named(any(R"((["']?\b(?:\w*[-_]?(?:access|refresh|session|auth|identity|bearer|xbl|xsts|client|api|minecraft)[-_ ]?(?:token|secret|key|id|ticket)|password|passwd|secret|token|authorization|cookie|xuid|sid)["']?\s*[:=]\s*)(?:Bearer\s+|Basic\s+)?("[^"\n]*"|'[^'\n]*'|[^\s,;}\])]+))"));
    static const QRegularExpression bearer(any(R"(\b(Bearer|Basic)\s+[\w.~+/=-]{8,})"));
    static const QRegularExpression uuid(any(R"(\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b)"));
    static const QRegularExpression hex(any(R"((?<![\w/\\.])[0-9a-f]{32}(?![\w.]))"));
    static const QRegularExpression longOne(exact(R"((?<![\w/\\.$])(?=[\w+=-]*\d)(?=[\w+=-]*[a-z])(?=[\w+=-]*[A-Z])[\w+=-]{48,}(?![\w./\\$(]))"));
    text.replace(sessionLine, QStringLiteral("\\1<removed>"));
    text.replace(jwt, QStringLiteral("<token>"));
    text.replace(tokenPair, QStringLiteral("token:<removed>"));
    text.replace(bearer, QStringLiteral("\\1 <token>"));
    text.replace(named, QStringLiteral("\\1<removed>"));
    for (const QString& id : sorted(known.ids)) {
        text.replace(id, QStringLiteral("<id>"), Qt::CaseInsensitive);
        text.replace(QString(id).remove(QLatin1Char('-')), QStringLiteral("<id>"), Qt::CaseInsensitive);
    }
    text.replace(uuid, QStringLiteral("<id>"));
    text.replace(hex, QStringLiteral("<id>"));
    text.replace(longOne, QStringLiteral("<token>"));

    static const QRegularExpression mail(any(R"([\w.%+-]+@(?:[\w-]+\.)+[a-z]{2,}\b)"));
    // "java.base@21.0.13" is no e-mail address: its last part has digits.
    text.replace(mail, QStringLiteral("<e-mail>"));

    // Folders, first the known ones, whose names may contain spaces.
    const auto folder = [&text](const QString& path, const QString& word) {
        if (QDir::fromNativeSeparators(path).split(QLatin1Char('/'), Qt::SkipEmptyParts).size() < 2)
            return;
        for (const QString& each : sorted(spellings(path)))
            text.replace(QRegularExpression(folderPattern(each) + QStringLiteral("(?![\\w-])"), Option::CaseInsensitiveOption | Option::UseUnicodePropertiesOption), word);
    };
    folder(known.package, QStringLiteral("<ATW>"));
    for (const QString& home : sorted(known.homes))
        folder(home, QStringLiteral("<home>"));
    static const QRegularExpression users(any(R"(((?:[a-z]:|[a-z]%3A|\\\\[^\\/\s]+|/mnt/[a-z]|/[a-z])?[\\/]+(?:Users|home|Documents and Settings)[\\/]+)(?!<)([^\\/\r\n"'<>|:;,*?]+)(?=[\\/]|["'\r\n;,]|$))"));
    text.replace(users, QStringLiteral("\\1<user>"));

    // Players. The game writes entities as Class['Name'/12, ...].
    static const QRegularExpression chat(any(R"((\[CHAT\]|\[Chat\]|<chat>)[^\n]*)"));
    static const QRegularExpression entity(exact(R"(((?:Player|class_7[24]\d|class_3222|class_1657|bew|blk|bex|lf)\w*\[')[^'\n]*('/))"));
    static const QRegularExpression setting(any(R"(\b(Setting user|User ?name|Player name|Logged in as|Logging in as|Signed in as|Player|Account|Profile name)(\s*[:=]\s*)(?:"[^"\n]*"|[^\s,;\]})]+))"));
    static const QRegularExpression joined(any(R"(\b\w{2,16}(\[/?[^\]\n]*\]:?\d*\]? logged in| joined the game| left the game| lost connection))"));
    text.replace(chat, QStringLiteral("\\1 <removed>"));
    text.replace(entity, QStringLiteral("\\1<player>\\2"));
    text.replace(setting, QStringLiteral("\\1\\2<player>"));
    text.replace(joined, QStringLiteral("<player>\\1"));
    static const QSet<QString> words{"user", "java", "minecraft", "admin", "main", "client", "player", "home", "public", "default", "system", "server", "windows", "game", "atw", "lunar"};
    QStringList names;
    for (const QString& name : known.names)
        if (name.size() >= 3 && !words.contains(name.toLower()))
            names << spellings(name);
    for (const QString& name : sorted(names))
        text.replace(QRegularExpression(QStringLiteral("(?<![^\\W_])%1(?![^\\W_])").arg(QRegularExpression::escape(name)), Option::CaseInsensitiveOption | Option::UseUnicodePropertiesOption),
                     QStringLiteral("<user>"));

    for (const QString& host : sorted(known.hosts))
        if (host.size() >= 3)
            text.replace(QRegularExpression(QRegularExpression::escape(host) + QStringLiteral("(:\\d+)?"), Option::CaseInsensitiveOption), QStringLiteral("<address>"));
    return withoutAddresses(text);
}
