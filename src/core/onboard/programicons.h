//
// The logos of the launchers that are installed here, read from the programs themselves. This client brings none of them:
// they belong to others.
//

#ifndef ATW_CORE_ONBOARD_PROGRAMICONS_H
#define ATW_CORE_ONBOARD_PROGRAMICONS_H

#include <QImage>

#include "core/onboard/foundgames.h"

namespace ProgramIcons {

// Null when the program is not found or has no picture of a good size. Takes a moment; may run on any thread.
QImage of(FoundGames::Kind kind);

} // namespace ProgramIcons

#endif // ATW_CORE_ONBOARD_PROGRAMICONS_H
