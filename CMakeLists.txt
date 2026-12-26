cmake_minimum_required(VERSION 3.21)
if(WIN32)
    project(atw-client LANGUAGES CXX RC)
else()
    project(atw-client LANGUAGES CXX)
endif()

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED TRUE)

set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTORCC ON)
set(CMAKE_AUTOUIC ON)

# Linux and the Mac: scripts/create_linux_package.py and create_mac_package.py put the package together, so the build only makes the two programs.
if(UNIX)
    set(ATW_ONLY_PROGRAMS_DEFAULT ON)
else()
    set(ATW_ONLY_PROGRAMS_DEFAULT OFF)
endif()
option(ATW_ONLY_PROGRAMS "Compile the programs without the package around them" ${ATW_ONLY_PROGRAMS_DEFAULT})
option(ATW_BUILD_LEGACY_TARGETS "Build legacy atw-client and atw-test-exe targets" OFF)

# Never consume copied Windows payloads as Mac artifacts. Use a fresh build
# directory and explicitly supply the intended Mac Java/Lunar distributions.
if(APPLE)
    enable_language(OBJCXX)
endif()
if(APPLE AND NOT ATW_ONLY_PROGRAMS)
    set(ATW_JAVA_RUNTIME_SOURCE "" CACHE PATH "Mac Java 17 home (contains bin/java and release)")
    set(ATW_LUNAR_DATA_SOURCE "" CACHE PATH "Mac Lunar data root (contains offline/multiver)")
    if(NOT EXISTS "${ATW_JAVA_RUNTIME_SOURCE}/bin/java" OR
       NOT EXISTS "${ATW_JAVA_RUNTIME_SOURCE}/release")
        message(FATAL_ERROR "Set ATW_JAVA_RUNTIME_SOURCE to a Mac Java 17 home; copied Windows Java is not supported")
    endif()
    file(READ "${ATW_JAVA_RUNTIME_SOURCE}/release" ATW_JAVA_RELEASE)
    if(NOT ATW_JAVA_RELEASE MATCHES "JAVA_VERSION=\"17[.\"]" OR
       NOT ATW_JAVA_RELEASE MATCHES "OS_NAME=\"(Darwin|Mac OS X|macOS)\"")
        message(FATAL_ERROR "ATW_JAVA_RUNTIME_SOURCE must describe macOS Java 17")
    endif()
    if(NOT EXISTS "${ATW_LUNAR_DATA_SOURCE}/offline/multiver")
        message(FATAL_ERROR "Set ATW_LUNAR_DATA_SOURCE to the actual Mac Lunar distribution; runtime admission remains required")
    endif()
elseif(NOT APPLE)
    set(ATW_JAVA_RUNTIME_SOURCE "${CMAKE_CURRENT_LIST_DIR}/runtime/java" CACHE PATH "Bundled Java runtime source")
    set(ATW_LUNAR_DATA_SOURCE "${CMAKE_CURRENT_LIST_DIR}/data/lunarclient" CACHE PATH "Bundled Lunar data source")
endif()

set(QT_COMPONENTS Core Gui Widgets Svg Network)
if(UNIX AND NOT APPLE)
    list(APPEND QT_COMPONENTS DBus)     # keyring, file window and settings of the desktop
endif()

find_package(Qt6 COMPONENTS
        ${QT_COMPONENTS}
        )
if (NOT Qt6_FOUND)
    find_package(Qt5 COMPONENTS
            ${QT_COMPONENTS}
            REQUIRED
            )
    set(QT_VER Qt5)
else()
set(QT_VER Qt6)
endif()

find_program(JAR_EXECUTABLE jar)
find_package(ZLIB REQUIRED)
find_package(Python3 REQUIRED COMPONENTS Interpreter)

# ---------------------------- Get current version and tag --------------------------------
# The version of ATW Client: the launcher shows it and hands it to the game (-Datw.version). Java falls back to the number in
# skin/Version.java and modern/start/com/atw/start/Patch.java; test_version_package.py checks that all are the same.
set(LCQT_VERSION 1.0.0)
# Our own count of the builds that went out, never shown to players (docs/RELEASE.md). One more for every release.
set(LCQT_VERSION_TAG v18)

message(STATUS "ATW Client version: ${LCQT_VERSION} (${LCQT_VERSION_TAG})")

# ----------------------- Parse json config file -----------------------------

file(READ ${CMAKE_CURRENT_LIST_DIR}/config.json CONFIG)

macro(CONFIG_VAR KEY OUTPUT_VAR)
    string(JSON ${OUTPUT_VAR} GET ${CONFIG} ${KEY})
endmacro()

config_var("agentsDestDir" AGENTS_DEST_DIR)
config_var("libsDestDir" LIBS_DEST_DIR)

# ----------------------- Replace values in cpp file -----------------------------

configure_file(${CMAKE_SOURCE_DIR}/buildconfig.cpp.in ${CMAKE_BINARY_DIR}/buildconfig.cpp @ONLY)
set(VERSION_FILE ${CMAKE_BINARY_DIR}/buildconfig.cpp)

set_source_files_properties(${VERSION_FILE} PROPERTIES COMPILE_DEFINITIONS "QSL=QStringLiteral")

# ----------------------- Sources ------------------------

set(ATW_CORE_SOURCES
        src/launch/offlinelauncher.cpp
        src/launch/modernlaunch.cpp
        src/core/versions/gameversions.cpp
        src/core/versions/gameversions.h
        src/core/versions/versionstore.cpp
        src/core/versions/versionstore.h
        src/core/versions/versionfiles.cpp
        src/core/versions/versionfiles.h
        src/core/versions/versioninstaller.cpp
        src/core/versions/versioninstaller.h
        src/core/versions/downloads.cpp
        src/core/versions/downloads.h
        src/core/versions/tarball.cpp
        src/core/versions/tarball.h
        src/updater/swap.cpp
        src/updater/swap.h
        src/updater/updatefiles.cpp
        src/updater/updatefiles.h
        src/util/processes.cpp
        src/util/processes.h
        src/util/gamewindow.cpp
        src/util/gamewindow.h
        src/util/linuxdesktop.cpp
        src/util/linuxdesktop.h
        src/auth/keyring.cpp
        src/auth/keyring.h
        src/util/javahost.cpp
        src/util/javahost.h
        src/core/versions/versiongroups.cpp
        src/core/versions/versiongroups.h
        src/core/shaders/graphicscard.cpp
        src/core/shaders/graphicscard.h
        src/core/shaders/lookstore.cpp
        src/core/shaders/lookstore.h
        src/core/shaders/shaderdesk.cpp
        src/core/shaders/shaderdesk.h
        src/core/shaders/shaderfiles.cpp
        src/core/shaders/shaderfiles.h
        src/core/shaders/shaderlooks.cpp
        src/core/shaders/shaderlooks.h
        src/core/shaders/shaderservice.cpp
        src/core/shaders/shaderservice.h
        src/util/lineservice.cpp
        src/util/lineservice.h
        src/core/look/scenes.cpp
        src/core/look/scenes.h
        src/launch/offlinelauncher.h
        src/launch/launcher.h
        src/launch/launcher.cpp
        src/launch/classarchive.cpp
        src/launch/preparation.cpp
        src/launch/preparation.h
        src/launch/classarchive.h
        src/launch/speedmods.cpp
        src/launch/speedmods.h
        src/launch/modjars.cpp
        src/launch/modjars.h
        src/launch/crashreport.cpp
        src/launch/crashreport.h
        src/launch/reportcleaner.cpp
        src/launch/reportcleaner.h
        src/launch/closefade.cpp
        src/launch/closefade.h
        src/launch/launchshow.cpp
        src/launch/launchshow.h
        src/launch/film.cpp
        src/launch/film.h
        src/launch/startguess.cpp
        src/launch/startguess.h
        src/launch/filmplayer.cpp
        src/launch/filmplayer.h
        src/launch/startwords.cpp
        src/launch/startwords.h
        src/launch/startlines.cpp
        src/launch/startlines.h
        src/util/uisounds.cpp
        src/util/uisounds.h
        src/config/config.cpp
        src/config/config.h
        src/config/accentsetting.cpp
        src/config/accentsetting.h
        src/buildconfig.h
        src/util/fs.cpp
        src/util/fs.h
        src/util/utils.cpp
        src/util/utils.h
        src/util/nativeinspection.cpp
        src/util/nativeinspection.h
        src/core/agents/javaagents.cpp
        src/core/agents/javaagents.h
        src/core/mods/weavemods.cpp
        src/core/mods/weavemods.h
        src/core/mods/gamemods.cpp
        src/core/mods/modtexts.cpp
        src/core/mods/modtexts.h
        src/core/search/search.cpp
        src/core/search/search.h
        src/core/mods/gamemods.h
        src/util/jarentry.cpp
        src/util/jarentry.h
        src/core/packs/packversion.cpp
        src/core/packs/packversion.h
        src/core/packs/packkind.cpp
        src/core/packs/packkind.h
        src/core/packs/packreader.cpp
        src/core/packs/packreader.h
        src/core/packs/packscanner.cpp
        src/core/packs/packscanner.h
        src/core/packs/packselection.cpp
        src/core/packs/packselection.h
        src/core/packs/packbook.cpp
        src/core/packs/packbook.h
        src/core/packs/packservice.cpp
        src/core/packs/packservice.h
        src/core/onboard/foundgames.cpp
        src/core/onboard/foundgames.h
        src/core/onboard/gameoptions.cpp
        src/core/onboard/gameoptions.h
        src/core/onboard/sharedprofiles.cpp
        src/core/onboard/sharedprofiles.h
        src/core/onboard/nbt.cpp
        src/core/onboard/nbt.h
        src/core/look/lookclient.cpp
        src/core/look/lookclient.h
        src/core/look/facestore.cpp
        src/core/look/facestore.h
        src/auth/msaauth.cpp
        src/auth/msaauth.h
        src/auth/accountwork.cpp
        src/auth/accountwork.h
        src/auth/passwordpipe.cpp
        src/auth/passwordpipe.h
        src/auth/accountstore.cpp
        src/auth/accountstore.h
)

if(APPLE)
    list(APPEND ATW_CORE_SOURCES src/util/gamewindow_mac.mm src/util/macdesktop.h src/launch/film_mac.mm)
    set_source_files_properties(src/util/gamewindow_mac.mm src/launch/film_mac.mm PROPERTIES COMPILE_OPTIONS "-fobjc-arc")
endif()

set(ATW_AUTH_UI_SOURCES
        src/auth/passworddialog.cpp
        src/auth/passworddialog.h
        src/auth/signindialog.cpp
        src/auth/signindialog.h
        src/gui/widgets/customtitlebar.cpp
        src/gui/widgets/customtitlebar.h
        src/gui/widgets/pixeltoggle.cpp
        src/gui/widgets/pixeltoggle.h
        src/gui/widgets/windowframe.cpp
        src/gui/widgets/windowframe.h
        src/gui/widgets/hover.cpp
        src/gui/widgets/hover.h
        src/gui/widgets/smoothscroll.cpp
        src/gui/widgets/smoothscroll.h
        src/gui/widgets/passage.cpp
        src/gui/widgets/passage.h
        src/gui/style/motion.cpp
        src/gui/style/motion.h
        src/auth/signinpanel.cpp
        src/auth/signinpanel.h
        src/gui/widgets/setupheader.cpp
        src/gui/widgets/setupheader.h
        src/gui/widgets/setupdialog.cpp
        src/gui/widgets/setupdialog.h
        src/gui/style/atwtheme.cpp
        src/gui/style/atwtheme.h
        src/gui/style/accent.cpp
        src/gui/style/accent.h
)

set(ATW_WIDGET_UI_SOURCES
        src/gui/mainwindow.cpp
        src/gui/mainwindow.h
        src/gui/pages/logspage.cpp
        src/gui/pages/logspage.h
        src/gui/pages/gamepage.cpp
        src/gui/pages/gamepage.h
        src/gui/pages/configurationpage.h
        src/gui/pages/modspage.cpp
        src/gui/pages/modspage.h
        src/gui/pages/packspage.cpp
        src/gui/pages/packspage.h
        src/gui/pages/packlist.cpp
        src/gui/pages/packlist.h
        src/gui/pages/skinpage.cpp
        src/gui/pages/skinpage.h
        src/gui/widgets/playerview.cpp
        src/gui/widgets/playerview.h
        src/gui/widgets/skeleton.cpp
        src/gui/widgets/skeleton.h
        src/gui/widgets/looktiles.cpp
        src/gui/widgets/looktiles.h
        src/gui/widgets/segmentswitch.cpp
        src/gui/widgets/segmentswitch.h
        src/auth/accountsession.cpp
        src/auth/accountsession.h
        src/gui/widgets/filechooser.cpp
        src/gui/widgets/filechooser.h
        src/gui/widgets/customtabbar.cpp
        src/gui/widgets/customtabbar.h
        src/gui/widgets/launchbutton.cpp
        src/gui/widgets/launchbutton.h
        src/gui/widgets/fetchbutton.cpp
        src/gui/widgets/fetchbutton.h
        src/gui/widgets/versionpanel.cpp
        src/gui/widgets/versionpanel.h
        src/gui/widgets/pixelslider.cpp
        src/gui/widgets/pixelslider.h
        src/gui/widgets/valuefield.cpp
        src/gui/widgets/valuefield.h
        src/gui/widgets/widgetutils.cpp
        src/gui/widgets/widgetutils.h
        src/buildconfig.h
        src/gui/mods/modlist.cpp
        src/gui/mods/modabout.cpp
        src/gui/mods/modabout.h
        src/gui/mods/modlist.h
        src/gui/widgets/accountplate.cpp
        src/gui/widgets/accountplate.h
        src/gui/widgets/accentpicker.cpp
        src/gui/widgets/accentpicker.h
        src/core/onboard/importer.cpp
        src/core/onboard/importer.h
        src/core/onboard/programicons.cpp
        src/core/onboard/programicons.h
        src/core/onboard/packshop.cpp
        src/core/onboard/packshop.h
        src/updater/updater.cpp
        src/updater/updater.h
        src/gui/widgets/updatescene.cpp
        src/gui/widgets/updatescene.h
        src/gui/widgets/updatesign.cpp
        src/gui/widgets/updatesign.h
        src/gui/widgets/crown.cpp
        src/gui/widgets/crown.h
        src/gui/widgets/setupcards.cpp
        src/gui/widgets/setupcards.h
        src/gui/widgets/setupview.cpp
        src/gui/widgets/setupview.h
        ${ATW_AUTH_UI_SOURCES}
)

# ------------------------- Dependencies --------------------------

find_package(${QT_VER} COMPONENTS ${QT_COMPONENTS} REQUIRED)


# ----------------------------- Core Boundary --------------------------------------

# This is intentionally an INTERFACE target for now. Core files still use
# per-executable compile definitions such as ATW_TEST_PORTABLE, so compiling
# them once into a static library would change behavior. This target gives the
# project a real ownership boundary while preserving current launch semantics.
add_library(atw_core INTERFACE)
target_sources(atw_core INTERFACE ${ATW_CORE_SOURCES} ${VERSION_FILE})
target_include_directories(atw_core INTERFACE src ${CMAKE_BINARY_DIR})
if(WIN32)
    # DPAPI (CryptProtectData) encrypts the saved Microsoft sign-in.
    target_link_libraries(atw_core INTERFACE crypt32 winmm userenv ole32)
    target_sources(atw_core INTERFACE src/launch/film_win.cpp)
elseif(APPLE)
    # The sign-in's key, the game's window from outside, sounds, the film.
    set(ATW_MAC_FRAMEWORKS "-framework Security" "-framework AppKit" "-framework AudioToolbox"
        "-framework VideoToolbox" "-framework CoreMedia" "-framework CoreVideo" "-framework Metal" "-framework QuartzCore")
    target_link_libraries(atw_core INTERFACE ${ATW_MAC_FRAMEWORKS})
endif()

# ----------------------------- Executable --------------------------------------

# The menu pictures are not in the public repository (res/menu/CREDITS.txt).
# Without them the launcher and the game use a plain dark background.
if (EXISTS "${CMAKE_SOURCE_DIR}/res/menu/home.jpg" AND EXISTS "${CMAKE_SOURCE_DIR}/res/menu/loading.jpg")
    set(ATW_MENU_PICTURES res/menu.qrc)
endif ()

add_executable(atw-config WIN32 MACOSX_BUNDLE src/apps/config_main.cpp ${ATW_WIDGET_UI_SOURCES} res.qrc ${ATW_MENU_PICTURES} res/sounds.qrc)
add_executable(atw-launch WIN32 MACOSX_BUNDLE src/apps/launch_main.cpp
        src/launch/crashhelp.cpp src/launch/crashhelp.h src/gui/widgets/crashdialog.cpp src/gui/widgets/crashdialog.h
        src/auth/accountgate.cpp src/auth/accountgate.h
        src/auth/othersessions.cpp src/auth/othersessions.h
        src/auth/onlinereadiness.cpp src/auth/onlinereadiness.h ${ATW_AUTH_UI_SOURCES} res.qrc ${ATW_MENU_PICTURES} res/sounds.qrc)
target_compile_definitions(atw-config PRIVATE ATW_CONFIG_ONLY ATW_PACKAGE_MODE)
target_compile_definitions(atw-launch PRIVATE ATW_PACKAGE_MODE)

set(ATW_TARGETS atw-config atw-launch)

if(APPLE)
    if(NOT ATW_ONLY_PROGRAMS)
    find_program(ATW_XCRUN_EXECUTABLE xcrun REQUIRED)
    add_custom_command(OUTPUT "${CMAKE_BINARY_DIR}/atw-update"
        COMMAND "${ATW_XCRUN_EXECUTABLE}" swiftc -O -parse-as-library
            -target arm64-apple-macos14.4
            "${CMAKE_CURRENT_SOURCE_DIR}/scripts/mac/ATWUpdate.swift"
            -o "${CMAKE_BINARY_DIR}/atw-update"
        DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/scripts/mac/ATWUpdate.swift"
        COMMENT "Building standalone macOS private-release updater"
        VERBATIM)
    add_custom_target(BuildMacUpdater ALL DEPENDS "${CMAKE_BINARY_DIR}/atw-update")
    endif()
    # FS::getPackageRoot resolves the parent of each .app to this shared root.
    # Generator expression prevents multi-config generators adding Debug/Release.
    set_target_properties(atw-config atw-launch PROPERTIES
        RUNTIME_OUTPUT_DIRECTORY "$<1:${CMAKE_BINARY_DIR}>"
        MACOSX_BUNDLE_BUNDLE_VERSION "${LCQT_VERSION}"
        MACOSX_BUNDLE_SHORT_VERSION_STRING "${LCQT_VERSION}")
    set_target_properties(atw-config PROPERTIES MACOSX_BUNDLE_GUI_IDENTIFIER "local.atw.config")
    set_target_properties(atw-launch PROPERTIES MACOSX_BUNDLE_GUI_IDENTIFIER "local.atw.launch")
    # The launcher has an icon of its own; the game's belongs to atw-launch, which has no place in the Dock, and to Java (javahost.cpp).
    foreach(ATW_ICON "atw-config:atw-launcher" "atw-launch:atw")
        string(REPLACE ":" ";" ATW_ICON "${ATW_ICON}")
        list(GET ATW_ICON 0 ATW_TARGET)
        list(GET ATW_ICON 1 ATW_ICON_NAME)
        set(ATW_MAC_ICON "${CMAKE_SOURCE_DIR}/res/branding/${ATW_ICON_NAME}.icns")
        set_source_files_properties("${ATW_MAC_ICON}" PROPERTIES MACOSX_PACKAGE_LOCATION Resources)
        target_sources(${ATW_TARGET} PRIVATE "${ATW_MAC_ICON}")
        set_target_properties(${ATW_TARGET} PROPERTIES MACOSX_BUNDLE_ICON_FILE "${ATW_ICON_NAME}.icns")
    endforeach()
    set_target_properties(atw-config PROPERTIES MACOSX_BUNDLE_BUNDLE_NAME "ATW Client")
    set_target_properties(atw-launch PROPERTIES MACOSX_BUNDLE_BUNDLE_NAME "ATW Client")
    # What macOS says about scrolling, for 1.8.9. create_mac_package.py puts it into runtime.
    # With front.mm, the game's good manners, for every version.
    add_library(atw-scroll SHARED src/mac/scroll.mm src/mac/front.mm)
    set_target_properties(atw-scroll PROPERTIES OBJCXX_VISIBILITY_PRESET hidden INSTALL_NAME_DIR "@rpath" BUILD_WITH_INSTALL_NAME_DIR ON
            LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}")
    target_compile_options(atw-scroll PRIVATE -fobjc-arc)
    target_link_libraries(atw-scroll PRIVATE "-framework AppKit")
    add_dependencies(atw-launch atw-scroll)
    # Owns the key in the Keychain. The finished file as it is, never built here (src/mac/keychain/build.sh). Git archives from Windows forget that it is a program.
    set(ATW_KEYCHAIN "${CMAKE_SOURCE_DIR}/src/mac/keychain/atw-keychain")
    set_property(TARGET atw-launch APPEND PROPERTY LINK_DEPENDS "${ATW_KEYCHAIN}")
    add_custom_command(TARGET atw-launch POST_BUILD
        COMMAND ${CMAKE_COMMAND} -E make_directory "$<TARGET_BUNDLE_CONTENT_DIR:atw-launch>/Helpers"
        COMMAND ${CMAKE_COMMAND} -E copy "${ATW_KEYCHAIN}" "$<TARGET_BUNDLE_CONTENT_DIR:atw-launch>/Helpers/atw-keychain"
        COMMAND chmod 755 "$<TARGET_BUNDLE_CONTENT_DIR:atw-launch>/Helpers/atw-keychain" VERBATIM)
    # Only the launcher's window and the game are in the Dock, not the program between them.
    set_target_properties(atw-launch PROPERTIES MACOSX_BUNDLE_INFO_PLIST "${CMAKE_SOURCE_DIR}/cmake/MacAgent.plist.in")
endif()

if(ATW_BUILD_LEGACY_TARGETS)
    add_executable(atw-client WIN32 MACOSX_BUNDLE src/main.cpp ${ATW_WIDGET_UI_SOURCES} res.qrc ${ATW_MENU_PICTURES} res/sounds.qrc)
    add_executable(atw-test-exe WIN32 MACOSX_BUNDLE src/main.cpp ${ATW_WIDGET_UI_SOURCES} res.qrc ${ATW_MENU_PICTURES} res/sounds.qrc)
    target_compile_definitions(atw-test-exe PRIVATE ATW_TEST_PORTABLE)
    list(APPEND ATW_TARGETS atw-client atw-test-exe)
endif()

# ----------------------------- Compile Definitions --------------------------------


if(NOT ATW_ONLY_PROGRAMS)
# ------------------------- Copy java agents and libraries -----------------------

set(JAR_DEST_DIR ${CMAKE_BINARY_DIR})
set(ATW_JAVA_AGENTS_SOURCE "${CMAKE_CURRENT_LIST_DIR}/java/agents" CACHE PATH "Selected Java agent source directory")
set(ATW_JAVA_LIBS_SOURCE "${CMAKE_CURRENT_LIST_DIR}/java/libs" CACHE PATH "Selected Java library source directory")

macro(COPY_JARS S_DIR T_DIR NEW_DIR)
    add_custom_command(
            OUTPUT "${JAR_DEST_DIR}/${T_DIR}"
            COMMAND ${CMAKE_COMMAND}
            -Dsrc_dir=${S_DIR}
            -Ddst_dir=${JAR_DEST_DIR}/${T_DIR}
            -P ${CMAKE_CURRENT_LIST_DIR}/cmake/copy_jars.cmake
            COMMENT "Copying '${S_DIR}' to '${T_DIR}'"
            VERBATIM
    )
    set(${NEW_DIR} "${JAR_DEST_DIR}/${T_DIR}")
endmacro()

copy_jars("${ATW_JAVA_AGENTS_SOURCE}" ${AGENTS_DEST_DIR} COPIED_AGENTS)
copy_jars("${ATW_JAVA_LIBS_SOURCE}" ${LIBS_DEST_DIR} COPIED_LIBRARIES)

add_custom_target(CopyJars ALL DEPENDS ${COPIED_AGENTS} ${COPIED_LIBRARIES})
foreach(ATW_TARGET IN LISTS ATW_TARGETS)
    add_dependencies(${ATW_TARGET} CopyJars)
endforeach()

# ------------------------- Copy bundled Weave mods -----------------------

set(ATW_WEAVE_MODS_SOURCE "${CMAKE_CURRENT_LIST_DIR}/weave-mods/runtime" CACHE PATH "Explicitly selected Weave mod payloads")
set(BUNDLED_WEAVE_MODS_SOURCE "${ATW_WEAVE_MODS_SOURCE}")
set(BUNDLED_WEAVE_MODS_DEST ${CMAKE_BINARY_DIR}/data/home/.weave/mods)
# Port builds are explicit: install verified outputs before configuring CMake.
# This avoids silently rebuilding an obsolete 0.2.6 artifact during launcher builds.
add_custom_target(CopyBundledWeaveMods ALL
    COMMAND ${CMAKE_COMMAND} -E make_directory "${BUNDLED_WEAVE_MODS_DEST}"
    COMMAND ${CMAKE_COMMAND} -E copy_directory "${BUNDLED_WEAVE_MODS_SOURCE}" "${BUNDLED_WEAVE_MODS_DEST}"
    COMMENT "Copying verified Minecraft 1.8.9 Weave 1.4.1 mods"
    VERBATIM
)
set(ATW_WEAVE_RUNTIME_SOURCE "${CMAKE_CURRENT_LIST_DIR}/runtime/weave" CACHE PATH "Pinned Weave runtime and private API source")
set(ATW_WEAVE_RUNTIME_DEST "${CMAKE_BINARY_DIR}/runtime/weave")
foreach(WEAVE_FILE IN ITEMS
        "Weave-Loader-Agent-1.4.1.jar" "vanilla-1.8.9.jar"
        "maven-repository/net/weavemc/api/api-v1_8/1.4.1/api-v1_8-1.4.1.jar")
    if(NOT EXISTS "${ATW_WEAVE_RUNTIME_SOURCE}/${WEAVE_FILE}")
        message(FATAL_ERROR "Install the pinned Weave runtime before building: ${WEAVE_FILE}")
    endif()
endforeach()
add_custom_target(CopyBundledWeaveRuntime ALL
    COMMAND ${CMAKE_COMMAND} -E make_directory "${ATW_WEAVE_RUNTIME_DEST}"
    COMMAND ${CMAKE_COMMAND} -E copy_directory "${ATW_WEAVE_RUNTIME_SOURCE}" "${ATW_WEAVE_RUNTIME_DEST}"
    COMMAND ${CMAKE_COMMAND} -E make_directory "${CMAKE_BINARY_DIR}/data/home/.weave/.maven-repository"
    COMMAND ${CMAKE_COMMAND} -E copy_directory "${ATW_WEAVE_RUNTIME_SOURCE}/maven-repository"
        "${CMAKE_BINARY_DIR}/data/home/.weave/.maven-repository"
    COMMENT "Copying pinned Weave agent, vanilla jar, and private offline API repository"
    VERBATIM
)
foreach(ATW_TARGET IN LISTS ATW_TARGETS)
    add_dependencies(${ATW_TARGET} CopyBundledWeaveMods CopyBundledWeaveRuntime)
endforeach()

# ------------------------- Copy bundled Java runtime -----------------------

set(BUNDLED_JAVA_RUNTIME_SOURCE "${ATW_JAVA_RUNTIME_SOURCE}")
set(BUNDLED_JAVA_RUNTIME_DEST ${CMAKE_BINARY_DIR}/runtime/java)

add_custom_target(CopyBundledJavaRuntime ALL
    COMMAND ${CMAKE_COMMAND} -E make_directory "${BUNDLED_JAVA_RUNTIME_DEST}"
    COMMAND ${CMAKE_COMMAND} -E copy_directory "${BUNDLED_JAVA_RUNTIME_SOURCE}" "${BUNDLED_JAVA_RUNTIME_DEST}"
    COMMENT "Copying bundled Java runtime"
    VERBATIM
)
if(WIN32)
    set(ATW_MESA_DIR "" CACHE PATH "Offline directory containing the pinned Mesa x64 DLLs")
    set(ATW_MESA_ARGS)
    if(ATW_MESA_DIR)
        list(APPEND ATW_MESA_ARGS --mesa "${ATW_MESA_DIR}")
    endif()
    add_custom_command(TARGET CopyBundledJavaRuntime POST_BUILD
        COMMAND "${Python3_EXECUTABLE}" "${CMAKE_SOURCE_DIR}/scripts/brand_windows_java.py"
            "${BUNDLED_JAVA_RUNTIME_DEST}/bin"
        COMMAND "${Python3_EXECUTABLE}" "${CMAKE_SOURCE_DIR}/scripts/vulkan/lunar/prepare.py"
            "${CMAKE_BINARY_DIR}" ${ATW_MESA_ARGS}
        VERBATIM)
endif()

foreach(ATW_TARGET IN LISTS ATW_TARGETS)
    add_dependencies(${ATW_TARGET} CopyBundledJavaRuntime)
endforeach()

# ------------------------- Copy bundled Lunar Client data -----------------

set(BUNDLED_LUNAR_DATA_SOURCE "${ATW_LUNAR_DATA_SOURCE}")
set(BUNDLED_LUNAR_DATA_DEST ${CMAKE_BINARY_DIR}/data/home/.lunarclient)
set(ATW_LUNAR_BRANDING_OVERLAY ${CMAKE_CURRENT_LIST_DIR}/res/lunar-overrides)
set(ATW_LUNAR_BRANDING_TARGET_JAR ${BUNDLED_LUNAR_DATA_DEST}/offline/multiver/lunar.jar)

if(EXISTS "${BUNDLED_LUNAR_DATA_SOURCE}")
    add_custom_target(CopyBundledLunarData ALL
        COMMAND ${CMAKE_COMMAND} -E make_directory "${BUNDLED_LUNAR_DATA_DEST}"
        COMMAND ${CMAKE_COMMAND}
            -DSOURCE=${BUNDLED_LUNAR_DATA_SOURCE}
            -DDESTINATION=${BUNDLED_LUNAR_DATA_DEST}
            -P "${CMAKE_CURRENT_LIST_DIR}/cmake/copy_lunar_runtime.cmake"
        COMMENT "Copying bundled Lunar Client data"
        VERBATIM
    )

    if(Python3_Interpreter_FOUND)
        add_custom_target(PatchBundledLunarBranding ALL
            COMMAND "${Python3_EXECUTABLE}" "${CMAKE_CURRENT_LIST_DIR}/scripts/patch_lunar_branding.py"
                "${BUNDLED_LUNAR_DATA_DEST}/offline/multiver"
            DEPENDS CopyBundledLunarData
            COMMENT "Patching bundled Lunar branding resources"
            VERBATIM
        )

        add_dependencies(atw-config PatchBundledLunarBranding)
        add_dependencies(atw-launch PatchBundledLunarBranding)
    else()
        message(FATAL_ERROR "Python3 is required to prepare ATW branding")
    endif()

    add_dependencies(atw-config CopyBundledLunarData)
    add_dependencies(atw-launch CopyBundledLunarData)
endif()
endif()

# Deploy both app bundles; they share data/runtime, but each needs Qt frameworks
# and the Cocoa platform plugin inside its own bundle. Signing/notarization is a
# separate distribution step and is not asserted by deployment.
if(APPLE)
    get_target_property(ATW_QMAKE_EXECUTABLE ${QT_VER}::qmake IMPORTED_LOCATION)
    get_filename_component(ATW_QT_BIN_DIR "${ATW_QMAKE_EXECUTABLE}" DIRECTORY)
    find_program(ATW_MACDEPLOYQT_EXECUTABLE macdeployqt HINTS "${ATW_QT_BIN_DIR}" NO_DEFAULT_PATH)
    if(NOT ATW_MACDEPLOYQT_EXECUTABLE)
        message(FATAL_ERROR "macdeployqt from the selected Qt installation is required")
    endif()
    if(QT_VER STREQUAL "Qt6")
        execute_process(COMMAND "${ATW_QMAKE_EXECUTABLE}" -query QT_INSTALL_PLUGINS
            OUTPUT_VARIABLE ATW_QT_PLUGIN_DIR OUTPUT_STRIP_TRAILING_WHITESPACE
            COMMAND_ERROR_IS_FATAL ANY)
        set(ATW_MAC_TLS_PLUGIN "${ATW_QT_PLUGIN_DIR}/tls/libqsecuretransportbackend.dylib")
        if(NOT EXISTS "${ATW_MAC_TLS_PLUGIN}")
            message(FATAL_ERROR "Qt Secure Transport TLS plugin is required for Microsoft sign-in")
        endif()
    endif()
    foreach(ATW_TARGET IN LISTS ATW_TARGETS)
        # macdeployqt can omit dynamically discovered TLS backends. Seed the
        # native Apple backend explicitly before dependency deployment/signing.
        if(QT_VER STREQUAL "Qt6")
            add_custom_command(TARGET ${ATW_TARGET} POST_BUILD
                COMMAND ${CMAKE_COMMAND} -E make_directory
                    "$<TARGET_BUNDLE_DIR:${ATW_TARGET}>/Contents/PlugIns/tls"
                COMMAND ${CMAKE_COMMAND} -E copy_if_different "${ATW_MAC_TLS_PLUGIN}"
                    "$<TARGET_BUNDLE_DIR:${ATW_TARGET}>/Contents/PlugIns/tls/"
                VERBATIM)
        endif()
        add_custom_command(TARGET ${ATW_TARGET} POST_BUILD
            COMMAND "${ATW_MACDEPLOYQT_EXECUTABLE}" "$<TARGET_BUNDLE_DIR:${ATW_TARGET}>" -always-overwrite
            COMMENT "Deploying Qt frameworks and Cocoa plugin for ${ATW_TARGET}"
            VERBATIM)
    endforeach()
endif()

# ----------------------- Copy application icon ------------------------------

configure_file(${CMAKE_SOURCE_DIR}/res/icon.ico ${CMAKE_BINARY_DIR}/icon.ico COPYONLY)
configure_file(${CMAKE_SOURCE_DIR}/res/icon-config.ico ${CMAKE_BINARY_DIR}/icon-config.ico COPYONLY)
configure_file(${CMAKE_SOURCE_DIR}/res/icon-launch.ico ${CMAKE_BINARY_DIR}/icon-launch.ico COPYONLY)
configure_file(${CMAKE_SOURCE_DIR}/res/minecraft.ico ${CMAKE_BINARY_DIR}/minecraft.ico COPYONLY)
file(MAKE_DIRECTORY "${CMAKE_BINARY_DIR}/branding")
# Default app icon, plus one per accent for the running game's window or Dock icon.
configure_file(${CMAKE_SOURCE_DIR}/res/branding/accents/blue.png ${CMAKE_BINARY_DIR}/branding/atw.png COPYONLY)
file(COPY ${CMAKE_SOURCE_DIR}/res/branding/accents DESTINATION ${CMAKE_BINARY_DIR}/branding)
# One picture for each Minecraft update; not in the public repository, like the menu pictures.
if (EXISTS "${CMAKE_SOURCE_DIR}/res/menu/scenes")
    file(COPY ${CMAKE_SOURCE_DIR}/res/menu/scenes DESTINATION ${CMAKE_BINARY_DIR}/branding)
endif ()
# The shader looks in the same places, for the game's Shaders page; likewise.
if (EXISTS "${CMAKE_SOURCE_DIR}/res/menu/shaders")
    file(COPY ${CMAKE_SOURCE_DIR}/res/menu/shaders DESTINATION ${CMAKE_BINARY_DIR}/branding PATTERN "mellow-*" EXCLUDE PATTERN "unbound-*" EXCLUDE)
endif ()
# What the mods look like in the game, for both Mods pages; likewise.
if (EXISTS "${CMAKE_SOURCE_DIR}/res/menu/mods")
    file(COPY ${CMAKE_SOURCE_DIR}/res/menu/mods DESTINATION ${CMAKE_BINARY_DIR}/branding)
endif ()
configure_file(${CMAKE_SOURCE_DIR}/res/branding/atw.icns ${CMAKE_BINARY_DIR}/branding/atw.icns COPYONLY)

# Embed icon in Windows executable (for taskbar pin, Explorer, etc.)
if(WIN32)
    target_sources(atw-config PRIVATE ${CMAKE_SOURCE_DIR}/res/atw-config.rc)
    target_sources(atw-launch PRIVATE ${CMAKE_SOURCE_DIR}/res/atw-launch.rc)
    if(ATW_BUILD_LEGACY_TARGETS)
        target_sources(atw-client PRIVATE ${CMAKE_SOURCE_DIR}/res/atw-launch.rc)
        target_sources(atw-test-exe PRIVATE ${CMAKE_SOURCE_DIR}/res/atw-client.rc)
    endif()
endif()

# ----------------------- Link against libraries ------------------------------

list(TRANSFORM QT_COMPONENTS PREPEND ${QT_VER}:: OUTPUT_VARIABLE QT_LIBS)

foreach(ATW_TARGET IN LISTS ATW_TARGETS)
    target_link_libraries(${ATW_TARGET} atw_core ${QT_LIBS} ZLIB::ZLIB)
endforeach()

# The package carries its own Qt in lib/, next to the programs.
if(UNIX AND NOT APPLE)
    foreach(ATW_TARGET IN LISTS ATW_TARGETS)
        set_target_properties(${ATW_TARGET} PROPERTIES BUILD_WITH_INSTALL_RPATH TRUE INSTALL_RPATH "$ORIGIN/lib")
        target_link_libraries(${ATW_TARGET} ${CMAKE_DL_LIBS})
        target_compile_options(${ATW_TARGET} PRIVATE -include "${CMAKE_SOURCE_DIR}/src/util/olderglibc.h")
    endforeach()
endif()

# ---------------------- Set include directory ---------------------------

foreach(ATW_TARGET IN LISTS ATW_TARGETS)
    target_include_directories(${ATW_TARGET} PRIVATE src)
endforeach()

# ---------------------- Deploy Qt DLLs (Windows) ---------------------------

if(WIN32 AND QT_VER STREQUAL "Qt6")
    get_filename_component(QT_BIN_DIR "${Qt6_DIR}/../../../bin" ABSOLUTE)
    foreach(ATW_TARGET IN LISTS ATW_TARGETS)
        add_custom_command(TARGET ${ATW_TARGET} POST_BUILD
            COMMAND "${QT_BIN_DIR}/windeployqt.exe" --no-translations "$<TARGET_FILE:${ATW_TARGET}>"
            COMMENT "Deploying Qt DLLs for ${ATW_TARGET} with windeployqt..."
        )
    endforeach()
elseif(WIN32 AND QT_VER STREQUAL "Qt5")
    get_filename_component(QT_BIN_DIR "${Qt5_DIR}/../../../bin" ABSOLUTE)
    foreach(ATW_TARGET IN LISTS ATW_TARGETS)
        add_custom_command(TARGET ${ATW_TARGET} POST_BUILD
            COMMAND "${QT_BIN_DIR}/windeployqt.exe" --no-translations "$<TARGET_FILE:${ATW_TARGET}>"
            COMMENT "Deploying Qt DLLs for ${ATW_TARGET} with windeployqt..."
        )
    endforeach()
endif()

if(WIN32)
    # windeployqt does not deploy independently linked zlib. Inspect the actual
    # executable imports after Qt deployment, so both static and shared zlib
    # builds work without relying on zlib being installed on the destination PC.
    set(ATW_RUNTIME_DEPENDENCY_DIRS "" CACHE STRING "Additional Windows DLL search directories (semicolon-separated)")
    if(MSVC)
        get_filename_component(ATW_LINKER_DIR "${CMAKE_LINKER}" DIRECTORY)
        find_program(ATW_DEPENDENCY_READER dumpbin HINTS "${ATW_LINKER_DIR}" REQUIRED)
        set(ATW_DEPENDENCY_TOOL dumpbin)
    else()
        set(ATW_DEPENDENCY_READER "${CMAKE_OBJDUMP}")
        set(ATW_DEPENDENCY_TOOL objdump)
        if(NOT EXISTS "${ATW_DEPENDENCY_READER}")
            message(FATAL_ERROR "A matching objdump is required for Windows runtime deployment")
        endif()
    endif()
    foreach(ATW_TARGET IN LISTS ATW_TARGETS)
        add_custom_command(TARGET ${ATW_TARGET} POST_BUILD
            COMMAND "${CMAKE_COMMAND}"
                "-DATW_EXECUTABLE=$<TARGET_FILE:${ATW_TARGET}>"
                "-DATW_ZLIB_DIR=$<TARGET_FILE_DIR:ZLIB::ZLIB>"
                "-DATW_QT_DIR=$<TARGET_FILE_DIR:${QT_VER}::Core>"
                "-DATW_EXTRA_DIRS=${ATW_RUNTIME_DEPENDENCY_DIRS}"
                "-DCMAKE_GET_RUNTIME_DEPENDENCIES_PLATFORM=windows+pe"
                "-DCMAKE_GET_RUNTIME_DEPENDENCIES_TOOL=${ATW_DEPENDENCY_TOOL}"
                "-DCMAKE_GET_RUNTIME_DEPENDENCIES_COMMAND=${ATW_DEPENDENCY_READER}"
                -P "${CMAKE_CURRENT_LIST_DIR}/cmake/deploy_windows_runtime.cmake"
            COMMENT "Deploying imported Windows runtime DLLs for ${ATW_TARGET}"
            VERBATIM)
    endforeach()
endif()

option(ATW_TESTS "Add the launcher's own tests (scripts/tests/tests.cmake)" OFF)
if(ATW_TESTS)
    # Lets tests put a made-up home folder, Microsoft and Modrinth in place of the real ones. Not for packages.
    add_compile_definitions(ATW_TESTING)
    include(scripts/tests/tests.cmake)
endif()
