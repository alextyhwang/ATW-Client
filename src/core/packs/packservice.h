//
// The launcher's pack finder for the game: "atw-launch --packs" answers the game's Packs
// page over standard input and output, one JSON object per line. The game draws the rows
// and loads the packs; finding, sorting, wording and adding them happens here, by the same
// code as in the launcher. Ends when the game closes the input.
//
// In   open {game, packs, incompatible, version}   the game folder and the list it uses now; also looks again
//      find {text}                        search
//      use {key} / remove {name} / move {name, up}
//      add                                the system's file window (atw-launch --choose-packs), and what is chosen there is used
//      look {path}                        a closer look at one pack
// Out  icon {icon, png}                   once for each icon, before the first row that shows it
//      rows {rows, packs, incompatible, hint, status, busy, looking}
//      look {path, png, items, blocks, wide}   the larger icon, and pictures of what the pack changes (PackLook)
//      size {path, text}
//

#ifndef ATW_PACKSERVICE_H
#define ATW_PACKSERVICE_H

namespace PackService {
int run(int argc, char* argv[]);
}

#endif // ATW_PACKSERVICE_H
