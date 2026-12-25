//
// The graphics card a game most likely draws with: the one with the most memory of its own. And what the main screen asks of it.
//

#ifndef ATW_GRAPHICSCARD_H
#define ATW_GRAPHICSCARD_H

struct GraphicsCard {
    bool amd = false;
    int megabytes = 0;          // 0 when unknown
    double screen = 0;          // millions of pixels of the main screen; 0 when unknown
    int rate = 0;               // and how often a second it shows a new picture

    static const GraphicsCard& best();
};

#endif // ATW_GRAPHICSCARD_H
