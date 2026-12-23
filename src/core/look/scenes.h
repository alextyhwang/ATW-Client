//
// The picture of each Minecraft update, behind the launcher, the loading screen and the main menu.
// scripts/generate_menu_backgrounds.py makes them; the package keeps them in branding/scenes, also for
// versions that are not downloaded yet. The game gets its own from here with -Datw.scene.
//

#ifndef ATW_CORE_LOOK_SCENES_H
#define ATW_CORE_LOOK_SCENES_H

#include <QString>

namespace Scenes {

enum class Kind {
    Home,       // 16:9, sharp
    Tall,       // for the launcher; the middle of Home where there is none
    Loading     // soft and dark, behind the loading bar
};

// The files of a version without their endings, such as ".../branding/scenes/1.21.4": those of its own update, else of
// the nearest earlier one that has a picture. Empty when the package has none.
QString base(const QString& version);
// A picture to load; one inside this program when the package has none, which can be missing too.
QString file(const QString& version, Kind kind);

} // namespace Scenes

#endif // ATW_CORE_LOOK_SCENES_H
