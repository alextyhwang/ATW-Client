#include "crashhelp.h"

#include <QFile>
#include <QtEndian>

#include "auth/accountstore.h"
#include "config/config.h"
#include "core/mods/gamemods.h"
#include "core/versions/gameversions.h"
#include "reportcleaner.h"
#include "util/fs.h"
#include "util/jarentry.h"

#ifdef Q_OS_WIN
#include <windows.h>
#endif

using GameVersions::Version;

namespace {
// The addresses in Minecraft's list of servers: "ip", its length in two bytes, the text.
QStringList savedServers(const QString& path) {
    QStringList found;
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly))
        return found;
    const QByteArray all = file.read(1024 * 1024), mark("\x08\x00\x02ip", 5);
    for (qsizetype at = all.indexOf(mark); at >= 0; at = all.indexOf(mark, at + 1))
        if (at + 7 <= all.size()) {
            const QString address = QString::fromUtf8(all.mid(at + 7, qFromBigEndian<quint16>(all.constData() + at + 5)));
            found << address << address.section(QLatin1Char(':'), 0, 0);
        }
    return found;
}
}

CrashHelp::CrashHelp(const Config& config, const CrashReport::Ended& ended) : config(config), ended(ended) {
    if (ended.quit || ended.shutdown)
        return;
    const Version& version = GameVersions::find(config.gameVersion);
    const QString lunar = version.classic() ? FS::getLunarDirectory() : GameVersions::lunarDirectory(), logs = FS::getLunarLogsPath();
    evidence = CrashReport::collect(ended, {GameVersions::gameDirectory(config, version), FS::combinePaths(lunar, QStringLiteral("offline/multiver")),
                                            FS::combinePaths(logs, QStringLiteral("main.log")), FS::combinePaths(logs, QStringLiteral("renderer.log"))});
    wrong = CrashReport::crashed(ended, evidence);
    if (!wrong)
        return;
    mods = GameVersions::modsDirectory(version);
    jars = ModJars(version, mods);
    cause = CrashReport::find(evidence, jars, version.id, config.maximumMemory);
}

CrashDialog::Words CrashHelp::words() const {
    CrashDialog::Words words;
    words.sentence = cause.sentence;
    words.advice = cause.advice;
    words.without = int(cause.off.size());
    words.onlyOurs = cause.onlyOurs;
    if (cause.mod < 0)
        return words;
    const ModJars::Mod& mod = jars.all()[cause.mod];
    words.mod = mod.name;
    words.about = mod.file;
    if (mod.ours)
        words.icon.load(QStringLiteral(":/res/mod-icons/atw-rebrand.png"));
    if (words.icon.isNull())
        words.icon.load(QStringLiteral(":/res/mod-icons/%1.png").arg(mod.id));
    if (!words.icon.isNull() || mod.icon.isEmpty())
        return words;
    // Its own picture; a very large one is not worth the wait.
    const QPixmap own = [&] {
        QPixmap picture;
        picture.loadFromData(JarEntry::Jar(FS::combinePaths(mods, mod.file)).read(mod.icon.toUtf8()));
        return picture;
    }();
    if (!own.isNull())
        words.icon = own.scaled(96, 96, Qt::KeepAspectRatio, own.width() < 96 ? Qt::FastTransformation : Qt::SmoothTransformation);
    return words;
}

bool CrashHelp::switchOff() const {
    const Version& version = GameVersions::find(config.gameVersion);
    for (const QString& file : cause.off)
        if (!Atw::Core::GameMods::setEnabled(version, mods, file, false))
            return false;
    return true;
}

QString CrashHelp::report() const {
    ReportCleaner::Known known = ReportCleaner::thisComputer();
    for (const AccountStore::AccountInfo& account : AccountStore::accounts()) {
        known.names << account.name;
        known.ids << account.uuid << account.localId;
    }
    known.hosts << config.serverIp << savedServers(FS::combinePaths(GameVersions::gameDirectory(config), QStringLiteral("servers.dat")));
    return ReportCleaner::clean(CrashReport::write(ended, evidence, cause, jars, config.gameVersion), known);
}

CrashDialog::Answer CrashHelp::ask() {
    CrashDialog::Words shown = words();
    if (!shown.mod.isEmpty() && shown.icon.isNull())
        shown.icon.load(QStringLiteral(":/res/mod-icons/missing.png"));
    CrashDialog dialog(shown, [this]() { return report(); }, [this]() { return switchOff(); });
    dialog.exec();
    return dialog.answer();
}

bool CrashHelp::shuttingDown() {
#ifdef Q_OS_WIN
    return GetSystemMetrics(SM_SHUTTINGDOWN) != 0;
#else
    return false;
#endif
}
