//
// Shaders: looks for the chosen version as pictures, one click to use one. Everything it says and does is
// ShaderDesk, which the game's Shaders page uses too.
//

#ifndef SHADERSPAGE_H
#define SHADERSPAGE_H

#include "configurationpage.h"
#include "core/shaders/shaderdesk.h"

class QLabel;
class QPushButton;
class QTimer;
class SegmentSwitch;
class ShaderTiles;

class ShadersPage : public ConfigurationPage {
    Q_OBJECT
public:
    explicit ShadersPage(Config& config, QWidget* parent = nullptr);

    QString title() override { return QStringLiteral("Shaders"); }
    QString description() override { return QStringLiteral("Shader looks."); }
    QIcon icon() override { return QIcon(":/res/icons/cog.svg"); }
    // Choices are saved as they are made.
    void apply() override {}
    void load() override {}

protected:
    void showEvent(QShowEvent* event) override;
    void hideEvent(QHideEvent* event) override;
    bool event(QEvent* event) override;

private:
    void look();
    void checkGame();
    void refresh();

    ShaderDesk desk;
    ShaderTiles* tiles;
    SegmentSwitch* levels;
    QLabel* heading;
    QLabel* status;
    QWidget* asking;
    QLabel* question;
    QPushButton* answer;
    QPushButton* openFolder;
    QTimer* gameTimer;
    QString problem;
    bool running = false;
};

#endif // SHADERSPAGE_H
