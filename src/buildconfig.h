//
// Created by nils on 2/5/22.
//

#ifndef LUNAR_CLIENT_QT_BUILDCONFIG_H
#define LUNAR_CLIENT_QT_BUILDCONFIG_H

#include <QString>

namespace BuildConfig {

    extern const QString VERSION;
    extern const QString VERSION_TAG;
    // What windows, the menus and the game call this copy: players see VERSION, a nightly copy "v8 nightly" and a build of our own "v8 dev".
    const QString& shown();
    extern const QString AGENTS_DIR;
    extern const QString LIBS_DIR;

}
#endif //LUNAR_CLIENT_QT_BUILDCONFIG_H
