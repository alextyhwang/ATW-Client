//
// The graphics card a game most likely draws with: the one with the most memory of its own. And what the main screen asks of it.
//

#ifndef ATW_GRAPHICSCARD_H
#define ATW_GRAPHICSCARD_H

struct GraphicsCard {
    bool amd = false;
    int megabytes = 0;          // 0 when unknown
    int pixels = 0;             // millions a second that fill the main screen at its own rate; 0 when unknown

    static const GraphicsCard& best();
};

#endif // ATW_GRAPHICSCARD_H
