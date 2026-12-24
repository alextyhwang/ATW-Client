//
// Minecraft's options.txt from one version in another. Newer games bring older files up to date themselves, going by the
// "version:" in them, so those lines go over as they are. Nothing does that the other way round, and nothing reads newer key
// names in 1.8.9: that is done here. Settings that decide how fast the game runs on this computer stay ATW's.
//

#ifndef ATW_CORE_ONBOARD_GAMEOPTIONS_H
#define ATW_CORE_ONBOARD_GAMEOPTIONS_H

#include <QByteArray>
#include <QString>
#include <QStringList>
#include <QVector>

namespace GameOptions {

struct Line {
    QByteArray name, value;
};

QVector<Line> read(const QByteArray& text);
QByteArray value(const QVector<Line>& lines, const QByteArray& name);

// What version "to" should start with. lunar is Lunar's copy (optionsLC.txt) of the same settings, which is the newer one;
// there is what "to" has now, may be empty. Lines nobody knows stay as they are in there.
QByteArray convert(const QByteArray& from, const QByteArray& lunar, const QString& to, const QByteArray& there);

// Lunar's copy with the values the options have now, where it has them too.
QByteArray intoLunar(const QByteArray& lunar, const QByteArray& options);

// "key.keyboard.w" for 17 and back. Empty and 0 for what does not exist there.
QByteArray keyName(int code);
bool keyCode(const QByteArray& name, int& code);

// The packs in use, the last one on top, as names of files.
QStringList packs(const QByteArray& options);
QByteArray withPacks(const QByteArray& options, const QString& version, const QStringList& packs);

} // namespace GameOptions

#endif // ATW_CORE_ONBOARD_GAMEOPTIONS_H
