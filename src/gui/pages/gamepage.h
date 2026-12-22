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

signals:
    void accentSaveFailed();
    void versionPicked();

protected:
    bool eventFilter(QObject* watched, QEvent* event) override;

private:
    void showVersion();

    QComboBox* version;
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
    QPlainTextEdit* jvmArgs;
};

#endif // LUNAR_CLIENT_QT_GAMEPAGE_H
