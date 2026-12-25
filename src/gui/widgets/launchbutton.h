//
// LAUNCH hero button from the Figma reference, 322 px wide with a 6 px edge: blue (Launch),
// red (Close, game running in-process) or busy. Not in Figma: the strip along the bottom of the
// face names the Minecraft version. It is a button of its own that opens the version panel, and
// shows a download. The arrow in it (fetchbutton.h) downloads the version without starting it.
//

#ifndef ATW_GUI_LAUNCHBUTTON_H
#define ATW_GUI_LAUNCHBUTTON_H

#include <QAbstractButton>
#include <QPixmap>

class FetchButton;
class Hover;
class QVariantAnimation;

class LaunchButton;

// The strip. LaunchButton paints it, because it moves with the face.
class VersionStrip : public QAbstractButton {
Q_OBJECT
public:
    explicit VersionStrip(LaunchButton* parent);

    bool keyboardFocus = false;     // reached with Tab, so the focus is drawn

protected:
    bool event(QEvent* event) override;
    void paintEvent(QPaintEvent*) override {}
};

class LaunchButton : public QAbstractButton {
Q_OBJECT
public:
    enum class Mode {
        Launch,   // ready to start the game
        Close,    // in-process game running; clicking ends it (legacy launcher)
        Busy      // handed off to atw-launch; not clickable until it exits
    };

    explicit LaunchButton(QWidget* parent = nullptr);

    void setMode(Mode mode);
    Mode mode() const { return currentMode; }

    // The version the button starts, with a short remark such as its name.
    void setVersion(const QString& version, const QString& remark);
    // Between 0 and 1 while the version is being downloaded, with a few words; below 0 otherwise.
    void setProgress(qreal done, const QString& words = {});
    // Whether the version panel is open, which turns the arrow around.
    void setPanelOpen(bool open);

    // The arrow, which the window tells what to get.
    FetchButton* fetchButton() const { return fetch; }

    // The button and its strip as large as they are now, in this widget's coordinates.
    QRect buttonRect() const;
    QRect stripRect() const;

    QSize sizeHint() const override;
    QSize minimumSizeHint() const override;

signals:
    void versionClicked();

protected:
    void paintEvent(QPaintEvent* event) override;
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;
    void resizeEvent(QResizeEvent* event) override;

private:
    QImage softShadow(qreal dpr);
    void paintStrip(QPainter& painter, const QRectF& strip);
    QRectF restRect() const;        // the button without the pointer over it

    Mode currentMode = Mode::Launch;
    Hover* const hover;
    bool keyboardFocus = false;
    qreal pulse = 0;
    QVariantAnimation* busyAnimation = nullptr;
    QImage cachedShadow;
    int cachedShadowMode = -1;
    qreal cachedShadowDpr = 0;

    VersionStrip* strip = nullptr;
    FetchButton* fetch = nullptr;
    QString version, remark, progressWords;
    QPixmap picture;
    qreal progress = -1;
    bool panelOpen = false;
};

#endif // ATW_GUI_LAUNCHBUTTON_H
