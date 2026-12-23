//
// What a version keeps on disk about shaders. Iris reads config/iris.properties and OptiFine optionsshaders.txt;
// both look for packs in shaderpacks and for a pack's settings in "<pack>.txt" beside it, so everything else is
// the same for both.
//
// atw-shader-loading, in the version's game folder (data/games/<version>, for 1.8.9 its own game folder), is there
// while the game builds a shader pack: the game writes it when the pack is about to be used and removes it once the world
// has been drawn with it for a moment, when the pack turns out not to work, and when the game is closed as usual. If the
// game has ended and it is still there, the game died with that pack. Its first line is the pack's file, its second
// the name to show. The next start removes it and starts without shaders (beforeStart).
//

#ifndef ATW_SHADERFILES_H
#define ATW_SHADERFILES_H

#include <QByteArray>
#include <QMap>
#include <QString>
#include <QStringList>

class ShaderFiles {
public:
    // classic is 1.8.9, where OptiFine draws the shaders.
    ShaderFiles(const QString& version, const QString& gameDir);

    QString version() const { return id; }
    QString gameDir() const { return dir; }
    bool classic() const;
    QString folder() const;                 // shaderpacks

    // The pack in use, or nothing. Not to be changed while the game runs.
    QString active() const;
    bool use(const QString& pack, QString* error = nullptr) const;      // empty turns shaders off

    // Packs in the folder by file name.
    QStringList packs() const;
    // Low, Medium and High as the pack calls them, which our own looks say in the list; empty when it has not all three.
    QStringList profiles(const QString& pack) const;
    // Writes one of the pack's profiles into its settings. Settings outside the profile stay.
    bool setProfile(const QString& pack, const QString& profile) const;
    // Exposed for tests: what a profile sets, from the text of shaders.properties.
    static QMap<QString, QString> profile(const QByteArray& properties, const QString& name);

    // What the page remembers for this version, in atw-shaders.json.
    int level(const QString& pack) const;                               // 0 to 2 as last picked here, else -1
    void setLevel(const QString& pack, int level) const;
    QString said() const;                                               // why shaders went off by themselves
    void say(const QString& text) const;

    // Minecraft 26.2 and later can draw with OpenGL or Vulkan: options.txt, preferredGraphicsBackend.
    static bool canChoose(const QString& version);
    // What the next start draws with: opengl or vulkan, apple or metal on a Mac, and zink for 1.8.9 on Windows.
    QString renderer() const;
    // OpenGL and Vulkan as the list of looks names them on this system: a Mac draws both its own way, so looks are seen there by themselves.
    static QString named(bool vulkan);
    bool setRenderer(const QString& renderer) const;

    static QString markFile(const QString& gameDir);
    // Called before every start. Returns a line for the log when shaders were turned off, or Vulkan where Iris cannot start with it.
    QString beforeStart() const;

private:
    QString id, dir;
};

#endif // ATW_SHADERFILES_H
