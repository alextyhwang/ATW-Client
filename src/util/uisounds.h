//
// Interface sounds and launch music. The installed game supplies the button
// click. scripts/generate_sounds.py makes the fallback and the other sounds.
//

#ifndef ATW_UTIL_UISOUNDS_H
#define ATW_UTIL_UISOUNDS_H

namespace UiSounds {
    enum class Cue { Hello, Click, Launch, Tab, On, Off, Tick, Techno, Grow, Letters, Ready };

    // Decodes the sounds in the background.
    void prepare();
    // The game leaving, played by a program that plays nothing else. It lasts kClosingMs.
    void playClosing();
    constexpr int kClosingMs = 2000;
    // Follows "sounds" in config/theme.json.
    void play(Cue cue);
    // The launch animation: breath, falling and landing letters, then the loading
    // music until endLoading(). A start from an icon also gets the button press.
    void playOpening(bool fromIcon);
    // One note for background squares that just arrived; side runs from -1 to 1.
    void playSquare(float side);
    // Fades the music out over kFadeMs. Keep the process alive that long.
    void endLoading();
    constexpr int kFadeMs = 1200;
    // Plays the right cue for every button, tab and switch in this application.
    void attachToApplication();
}

#endif // ATW_UTIL_UISOUNDS_H
