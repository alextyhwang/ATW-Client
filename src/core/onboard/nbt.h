//
// The little of Minecraft's own file format that importing needs: the server list, which is taken apart and put
// together again entry by entry, and which version a world was saved by.
//

#ifndef ATW_CORE_ONBOARD_NBT_H
#define ATW_CORE_ONBOARD_NBT_H

#include <QByteArray>
#include <QString>
#include <QVector>

namespace Nbt {

struct Server {
    QString address;        // lower case
    QByteArray bytes;       // the entry as it was in the file
};

// Empty for a file that is damaged or has none.
QVector<Server> servers(const QByteArray& file);
QByteArray serverList(const QVector<Server>& servers);

// DataVersion of a level.dat, 0 before 1.9 and -1 for a file that is none.
int worldVersion(const QByteArray& levelDat);

// Unpacks gzip, up to a size.
QByteArray gunzip(const QByteArray& packed, int most);

} // namespace Nbt

#endif // ATW_CORE_ONBOARD_NBT_H
