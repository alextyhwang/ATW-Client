//
// The Weave jars in the package's mods folder. A name ending in ".jar" loads,
// ".jar.disabled" stays off. Mods are told apart by the modId in the jar's
// weave.mod.json, never by file name.
//

#ifndef ATW_CLIENT_CORE_WEAVEMODS_H
#define ATW_CLIENT_CORE_WEAVEMODS_H

#include <QList>
#include <QString>
#include <QStringList>

struct Mod {
    QString path;
    QString id;     // empty when the jar has no readable weave.mod.json
    QString name;
    bool enabled;

    bool operator==(const Mod& other) const { return path == other.path && id == other.id && name == other.name; }
};

namespace Atw::Core::WeaveMods {
    // Overlay's jar holds several mods, which are told apart by ids of their own here: minimap, atw-outlines, atw-aim, atw-paths and atw-alerts.
    enum class State { Off, On, Missing };

    QList<Mod> list();
    // The mods the player added: everything ATW does not ship.
    QList<Mod> added(const QList<Mod>& mods);
    State state(const QList<Mod>& mods, const QString& id);
    // Whether the player may switch one of ours. The others always load.
    bool optional(const QString& id);
    // Always loaded, and switched in the game only.
    bool inGame(const QString& id);
    // Names of the mods the game needs whose jar is gone or damaged.
    QStringList missing(const QList<Mod>& mods);

    // Exactly one copy of a mod may load: Weave refuses to start with two.
    bool setEnabled(const QString& id, bool enabled);
    bool setEnabled(const Mod& mod, bool enabled);
    // Copies a jar into the folder. Returns what went wrong, or nothing.
    QString add(const QString& file);
    // Moves the jar to the recycle bin.
    bool remove(const Mod& mod);

    // Turns on the mods that always load, and turns off what would stop Weave:
    // unreadable jars and second copies. Returns what changed, for the log.
    QStringList prepareForLaunch();
}

#endif
