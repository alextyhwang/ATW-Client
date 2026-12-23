//
// The Shaders page for the game: "atw-launch --shaders" answers over standard input and output, one JSON object
// per line. The game draws what comes back and loads the packs; everything else is ShaderDesk, as in the launcher.
//
// In   open {version, game, renderer, pack}   what draws now and the pack in use; also looks again
//      use {key} / level {level} / take {action, level}
//      failed {pack} / fps {fps}
// Out  state {rows, status, offer, levels, level, folder}
//      load {pack, later}                     empty for off; later only remembers it for the next start
//      renderer {name}                        opengl or vulkan from the next start on
//

#ifndef ATW_SHADERSERVICE_H
#define ATW_SHADERSERVICE_H

namespace ShaderService {
int run(int argc, char* argv[]);
}

#endif // ATW_SHADERSERVICE_H
