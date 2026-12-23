//
// The looks ATW offers, from res/shader-looks.json: a shader pack by hash, a plain line, how heavy it is, and
// on which version and renderer it was seen working. A look that was not seen somewhere is not offered there.
//

#ifndef ATW_SHADERLOOKS_H
#define ATW_SHADERLOOKS_H

#include <QByteArray>
#include <QHash>
#include <QString>
#include <QStringList>
#include <QVector>

struct ShaderLook {
    // Light: 60 frames per second and more on its lowest setting on a laptop without a graphics card of its own (Intel Iris Xe,
    // 1920 x 1080). Heavy: less than that.
    enum class Weight { Light, Heavy };
    struct File {
        QString name, url;          // the pack's own file name, on Modrinth
        QByteArray sha512;          // in hex
        qint64 size = 0;
    };

    QString id, name, line;
    Weight weight = Weight::Heavy;
    QStringList profiles;           // what the pack calls Low, Medium and High
    QHash<QString, QHash<QString, File>> seen;      // version, then renderer as ShaderFiles::renderer names it

    // Null where it was not seen.
    const File* file(const QString& version, const QString& renderer) const;
};

namespace ShaderLooks {
const QVector<ShaderLook>& all();
// The look a pack file belongs to, whatever the version. Null for the player's own.
const ShaderLook* ofFile(const QString& name);
bool any(const QString& version, const QString& renderer);
// Exposed for tests: a list with anything odd in it is refused as a whole.
QVector<ShaderLook> read(const QByteArray& json);
}

#endif // ATW_SHADERLOOKS_H
