# The launcher's own tests, each with only the sources it is about. -DATW_TESTS=ON, then ninja atw-tests and ctest -j8 in the build folder.
enable_testing()
add_custom_target(atw-tests)
function(atw_test NAME)
    cmake_parse_arguments(T "" "" "SOURCES;ARGUMENTS;PARTS" ${ARGN})
    add_executable(${NAME}_test EXCLUDE_FROM_ALL scripts/tests/${NAME}_test.cpp ${T_SOURCES})
    target_include_directories(${NAME}_test PRIVATE src ${CMAKE_BINARY_DIR})
    target_link_libraries(${NAME}_test ${QT_LIBS} ZLIB::ZLIB)
    if(UNIX AND NOT APPLE)
        target_link_libraries(${NAME}_test ${CMAKE_DL_LIBS})
    endif()
    if(WIN32)
        target_link_libraries(${NAME}_test crypt32 winmm userenv psapi)
    elseif(APPLE)
        target_link_libraries(${NAME}_test "-framework Security" "-framework AppKit" "-framework AudioToolbox")
    endif()
    add_dependencies(atw-tests ${NAME}_test)
    if(NOT T_PARTS)
        set(T_PARTS "-")
    endif()
    foreach(PART ${T_PARTS})
        if(PART STREQUAL "-")
            set(PART)
        endif()
        add_test(NAME ${NAME}${PART} COMMAND ${NAME}_test ${T_ARGUMENTS} ${PART} WORKING_DIRECTORY ${CMAKE_SOURCE_DIR})
        # Windows finds Qt's plug-in for no screen only where Qt is, and would ask about it in a window nobody sees.
        set_tests_properties(${NAME}${PART} PROPERTIES TIMEOUT 120
            ENVIRONMENT "QT_QPA_PLATFORM=offscreen;QT_QPA_PLATFORM_PLUGIN_PATH=${Qt6_DIR}/../../../plugins/platforms")
    endforeach()
endfunction()

set(VERSIONS src/core/versions/gameversions.cpp src/core/mods/gamemods.cpp src/util/jarentry.cpp)
set(SCRATCH ${CMAKE_BINARY_DIR}/scratch)
file(MAKE_DIRECTORY ${SCRATCH})
atw_test(scroll SOURCES src/gui/widgets/smoothscroll.cpp src/gui/widgets/smoothscroll.h)
atw_test(tarball SOURCES src/core/versions/tarball.cpp)
atw_test(reportcleaner SOURCES src/launch/reportcleaner.cpp)
atw_test(crashreport SOURCES src/launch/crashreport.cpp src/launch/modjars.cpp src/core/mods/gamemods.cpp src/core/mods/modtexts.cpp src/util/fs.cpp ${VERSION_FILE} src/util/jarentry.cpp)
# The same questions as SearchTest.java in weave-mods/atw-rebrand.
atw_test(search SOURCES src/core/search/search.cpp res.qrc ARGUMENTS scripts/tests/search/questions.json)
atw_test(gamemods SOURCES src/launch/speedmods.cpp src/launch/speedmods.h src/core/mods/gamemods.cpp src/util/jarentry.cpp)
atw_test(versionstore SOURCES src/core/versions/versionstore.cpp src/core/versions/versionstore.h src/core/versions/versioninstaller.cpp src/core/versions/versioninstaller.h
         src/core/versions/versionfiles.cpp src/core/versions/downloads.cpp src/core/versions/downloads.h src/core/versions/tarball.cpp src/util/processes.cpp src/util/javahost.cpp ${VERSIONS}
         ARGUMENTS res/minecraft.ico PARTS install line resume norange hash offline crash open list small)
atw_test(packs SOURCES src/core/search/search.cpp src/core/packs/packbook.cpp src/core/packs/packbook.h src/core/packs/packkind.cpp src/core/packs/packreader.cpp src/core/packs/packscanner.cpp src/core/packs/packscanner.h src/core/packs/packselection.cpp
         src/core/packs/packversion.cpp src/util/processes.cpp src/util/fs.cpp ${VERSION_FILE} ${VERSIONS} ARGUMENTS ${SCRATCH})
# What the first start finds, converts and copies. ATW_PACKAGE_MODE keeps every path of the client below the test's own folder.
atw_test(onboard SOURCES src/core/search/search.cpp src/core/onboard/sharedprofiles.cpp src/core/onboard/foundgames.cpp src/core/onboard/gameoptions.cpp src/core/onboard/nbt.cpp src/core/onboard/importer.cpp src/core/onboard/importer.h
         src/core/onboard/packshop.cpp src/core/onboard/packshop.h src/config/config.cpp src/core/packs/packbook.cpp src/core/packs/packbook.h src/core/packs/packkind.cpp src/core/packs/packreader.cpp
         src/core/packs/packscanner.cpp src/core/packs/packscanner.h src/core/packs/packselection.cpp src/core/packs/packversion.cpp src/util/processes.cpp src/util/fs.cpp ${VERSION_FILE} ${VERSIONS}
         ARGUMENTS ${SCRATCH} PARTS options find import worlds shop profiles)
target_compile_definitions(onboard_test PRIVATE ATW_PACKAGE_MODE)
get_target_property(CORE atw_core INTERFACE_SOURCES)
atw_test(shaders SOURCES ${CORE} ${ATW_AUTH_UI_SOURCES} res.qrc ${ATW_MENU_PICTURES} res/sounds.qrc ARGUMENTS ${SCRATCH})
atw_test(startwords SOURCES ${CORE} ${ATW_AUTH_UI_SOURCES} res.qrc ${ATW_MENU_PICTURES} res/sounds.qrc)
target_compile_definitions(startwords_test PRIVATE ATW_PACKAGE_MODE)
# The saved sign-in, its master password and atw-launch's own check, with the real dialogs. It makes a package folder of its own.
atw_test(accounts SOURCES ${CORE} ${ATW_AUTH_UI_SOURCES} src/auth/accountsession.cpp src/auth/accountsession.h src/auth/accountgate.cpp src/auth/accountgate.h
         res.qrc ${ATW_MENU_PICTURES} res/sounds.qrc PARTS old store session gate dialog pipe)
target_compile_definitions(accounts_test PRIVATE ATW_PACKAGE_MODE)

# The launcher's own window without a screen: its objects, with a made-up store. Each program has a folder of its own as its package.
# setup_motion measures, so it is no part of ctest: run it by hand, and alone (docs/MOTION.md).
function(atw_window_test NAME)
    add_executable(${NAME} EXCLUDE_FROM_ALL ${ARGN} scripts/tests/setup/store.cpp "$<FILTER:$<TARGET_OBJECTS:atw-config>,EXCLUDE,(config_main|versionstore).cpp>")
    target_include_directories(${NAME} PRIVATE src ${CMAKE_BINARY_DIR})
    target_compile_definitions(${NAME} PRIVATE ATW_CONFIG_ONLY ATW_PACKAGE_MODE)
    target_link_libraries(${NAME} ${QT_LIBS} ZLIB::ZLIB)
    if(WIN32)
        target_link_libraries(${NAME} crypt32 winmm userenv psapi)
    elseif(APPLE)
        target_link_libraries(${NAME} "-framework Security" "-framework AppKit" "-framework AudioToolbox")
    else()
        target_link_libraries(${NAME} ${CMAKE_DL_LIBS})
    endif()
    set_target_properties(${NAME} PROPERTIES RUNTIME_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/${NAME}-package")
    if(EXISTS "${CMAKE_SOURCE_DIR}/res/menu/scenes")
        file(COPY "${CMAKE_SOURCE_DIR}/res/menu/scenes" DESTINATION "${CMAKE_BINARY_DIR}/${NAME}-package/branding")
    endif()
    add_dependencies(atw-tests ${NAME})
endfunction()
atw_window_test(setup_motion scripts/tests/setup/motion.cpp)
atw_window_test(setup_test scripts/tests/setup/setup_test.cpp)
atw_window_test(update_scene scripts/tests/setup/update_scene.cpp)
atw_window_test(update_run scripts/tests/setup/update_run.cpp)
add_executable(setup_game EXCLUDE_FROM_ALL scripts/tests/setup/game.cpp)
target_link_libraries(setup_game ${QT_VER}::Core)
set_target_properties(setup_game PROPERTIES RUNTIME_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/setup_test-package" WIN32_EXECUTABLE OFF)
add_dependencies(setup_test setup_game)
foreach(PART packs played line fast hide crash open settings mods tiles crown looks)
    add_test(NAME setup${PART} COMMAND setup_test ${PART})
    set_tests_properties(setup${PART} PROPERTIES TIMEOUT 120
        ENVIRONMENT "QT_QPA_PLATFORM=offscreen;QT_QPA_PLATFORM_PLUGIN_PATH=${Qt6_DIR}/../../../plugins/platforms")
endforeach()
