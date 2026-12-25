//
// Game settings - memory, JRE, Minecraft dir, JVM args.
//

#ifndef LUNAR_CLIENT_QT_GAMEPAGE_H
#define LUNAR_CLIENT_QT_GAMEPAGE_H

#include <QSlider>
#include <QPlainTextEdit>
#include <QCheckBox>
#include <QComboBox>

#include "configurationpage.h"
#include "gui/widgets/filechooser.h"

class QComboBox;
class QLabel;

class GamePage : public ConfigurationPage{
Q_OBJECT
public:
    explicit GamePage(Config& config, QWidget* parent = nullptr);

    QString title() override;
    QString description() override;
    QIcon icon() override;
    void apply() override;
    void load() override;

    QString memoryText() const;
    // Another version was picked.
    void showVersion();

    // Whether there is a sign-in, and whether it has a master password.
    void showProtection(bool signedIn, bool password);

signals:
    void accentSaveFailed();
    void importRequested();
    void passwordRequested();       // a new one, the first or another
    void passwordDropped();

private:
    QSlider* memorySlider;
    int memoryNotch = 0;
    FileChooser* jrePath;
    FileChooser* minecraftPathChooser;
    QPushButton* openDataFolder;
#ifdef ATW_TEST_PORTABLE
    QComboBox* javaProfile;
    QCheckBox* useLargePages;
    QCheckBox* showGpuReminder;
#endif
    QCheckBox* closeOnLaunch;
    class QHBoxLayout* metalLayout;     // null where the package has no Metal for 1.8.9
    QCheckBox* masterPassword;
    QLabel* protection;             // how the sign-in is protected, in a few words
    QPushButton* changePassword;
    QPlainTextEdit* jvmArgs;
};

#endif // LUNAR_CLIENT_QT_GAMEPAGE_H
