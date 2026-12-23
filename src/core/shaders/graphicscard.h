//
// The graphics card a game most likely draws with: the one with the most memory of its own.
//

#ifndef ATW_GRAPHICSCARD_H
#define ATW_GRAPHICSCARD_H

struct GraphicsCard {
    bool amd = false;
    int megabytes = 0;          // 0 when unknown

    static const GraphicsCard& best();
};

#endif // ATW_GRAPHICSCARD_H
