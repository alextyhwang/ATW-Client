#!/bin/bash
# build.sh OUT: the prototype with the launcher's own compiler and Qt (6.2.1, Core and Gui only). On Linux with the system's Qt.
here=$(cd "$(dirname "$0")" && pwd); out=$1; mkdir -p "$out"
if [ "$(uname -o)" = Msys ]; then
  D=${ATW_TOOLCHAINS:?folder with mingw810_64 and qt-6.2.1-mingw81_64}; Q=$D/qt-6.2.1-mingw81_64; export PATH="$(cygpath -u "$D")/mingw810_64/bin:$PATH"
  g++ -std=c++17 -O2 -DNDEBUG -DNOMINMAX -DQT_NO_DEBUG -DUNICODE -Wall -Wextra "$(cygpath -m "$here")/main.cpp" -o "$(cygpath -m "$out")/cinema.exe" -I"$Q/include" -I"$Q/include/QtCore" -I"$Q/include/QtGui" -I"$Q/include/QtOpenGL" -L"$Q/lib" -lQt6Gui -lQt6Core -lQt6OpenGL -lz -lpsapi -lopengl32
else
  g++ -std=c++17 -O2 -DNDEBUG -DNOMINMAX -DQT_NO_DEBUG -fPIC -Wall "$here/main.cpp" -o "$out/cinema" $(pkg-config --cflags --libs Qt6Gui Qt6OpenGL zlib) -lGL -lpthread
fi
