//
// One still picture of a resource pack: a small house, a tree, ores, wool and TNT, with the hotbar and a few items.
// The scene comes as a recipe (res/packpicture.bin): which face of which block is seen at each point, and its light. Here
// the pack's textures are put in, so a picture takes no graphics card, no models and only a few hundredths of a second.
// The recipe holds nothing of Minecraft; textures a pack does not have come from the game files on this computer.
// It is made by research/cinematic-launch/renderer/recipe.h.
//

#ifndef ATW_PACKPICTURE_H
#define ATW_PACKPICTURE_H

#include <QImage>
#include <QStringList>

namespace PackPicture {
// packs: zips or folders, the strongest first. games: client.jar files for what they leave out, the best first.
// Can run in any thread. Null when the recipe is missing.
QImage make(const QStringList& packs, const QStringList& games);
// The client.jar files in this package. Packs from before 1.13 look for the rest in 1.8.9 first.
QStringList games(const QString& version, bool old);
// Width and height of every picture.
QSize size();
}

#endif // ATW_PACKPICTURE_H
