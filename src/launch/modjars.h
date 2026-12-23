//
// What the jars in a version's mods folder contain, to find the mod a crash speaks of: its Fabric id, the
// classes and mixin configs in it, and the same for the jars inside it. Read only after a crash.
//

#ifndef ATW_LAUNCH_MODJARS_H
#define ATW_LAUNCH_MODJARS_H

#include <QByteArray>
#include <QHash>
#include <QString>
#include <QStringList>
#include <QVector>

#include "core/versions/gameversions.h"

class ModJars {
public:
    struct Mod {
        QString file;           // "sodium.jar"
        QString id, name;       // name is the plain one of res/fabric-mods.json where there is one
        bool ours = false;      // ATW's own and Fabric API: never switched off
        bool speed = false;     // picked by this package
        bool library = false;   // other mods need it, it does nothing by itself
        bool damaged = false;   // no jar, or one without a readable description
        QStringList needs;      // ids
        QString icon;           // its picture inside the jar
    };

    ModJars() = default;
    // The jars that were on. Empty for 1.8.9.
    ModJars(const GameVersions::Version& version, const QString& folder);

    const QVector<Mod>& all() const { return mods; }
    // Each returns the mod's place in all(), or -1. A jar inside a mod counts as that mod.
    int byFile(const QString& file) const;
    int byId(const QString& id) const;
    int byMixins(const QString& config) const;
    // "a.b.C", "a/b/C", also "a.b.C$1" and a lambda. inside also asks the jars inside the mods, whose
    // classes belong to a library more often than to the mod.
    int byClass(const QString& name, bool inside = false) const;
    // The mod whose classes are of this version of Java's class files, such as 69 for Java 25.
    int byClassVersion(int version) const;
    // Mods the player added that cannot start without this one.
    QVector<int> needing(int mod) const;
    // Anything the player could switch off.
    bool others() const;

private:
    void read(int mod, const QByteArray& jar, int depth);

    QString folder;
    QVector<Mod> mods;
    QHash<QString, int> ids, configs;
    QHash<QByteArray, int> classes, inner, packages;     // -2 when two mods have it
};

#endif // ATW_LAUNCH_MODJARS_H
