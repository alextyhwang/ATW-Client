//
// Profiles that come with the package: which mods are on, where they are on the screen, and the keys that go with them. Each is
// put into Lunar's list once, and is the player's from then on: they can change it, and it does not come back when they delete it.
// A profile is a folder in branding/profiles, whose name the player sees: "classic" and "newer" hold what Lunar writes for one,
// and keys.txt has lines of 1.8.9's options.txt. The game uses the keys when the profile is chosen, see ProfileKeys.java.
//

#ifndef ATW_CORE_ONBOARD_SHAREDPROFILES_H
#define ATW_CORE_ONBOARD_SHAREDPROFILES_H

#include <QByteArray>
#include <QString>

namespace SharedProfiles {
// settings is Lunar's settings/game. Not while a game runs: Lunar writes its list when it ends. Returns how many are new.
int offer(const QString& profiles, const QString& settings, bool classic);
// The same keys as the newer versions write them.
QByteArray newerKeys(const QByteArray& classic);
}

#endif // ATW_CORE_ONBOARD_SHAREDPROFILES_H
