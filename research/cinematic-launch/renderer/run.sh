#!/bin/bash
# run.sh ARGS: the prototype with this lab's files (Windows)
D=${ATW_TOOLCHAINS:?}; L=${SCENES_LAB:?}; export PATH="$(cygpath -u "$D")/mingw810_64/bin:$(cygpath -u "$D")/qt-6.2.1-mingw81_64/bin:$PATH"
exec "$L/blocks/cinema.exe" --base "$L/../mc/26.4.1/client.jar" --scene "$L/built" --light "$L/blocks/ice.light" --way "$L/flight/hq" "$@"
