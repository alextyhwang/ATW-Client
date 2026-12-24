//
// Frameless title row from the Figma reference: boxed ATW tile and name on
// the left, logs and close tiles on the right. Dragging the row moves the window.
//

#ifndef CUSTOMTITLEBAR_H
#define CUSTOMTITLEBAR_H

#include <QAbstractButton>
#include <QPoint>
#include <QWidget>

class TitleBadge : public QWidget {
    Q_OBJECT
public:
    explicit TitleBadge(QWidget* parent = nullptr);
    QSize sizeHint() const override { return QSize(140, 34); }

protected:
    void paintEvent(QPaintEvent* event) override;
};

class Hover;

class TitleButton : public QAbstractButton {
    Q_OBJECT
public:
    enum class Kind { Logs, Close };

    explicit TitleButton(Kind kind, QWidget* parent = nullptr);
    QSize sizeHint() const override { return QSize(38, 38); }

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    Kind kind;
    Hover* const hover;
};

class CustomTitleBar : public QWidget {
    Q_OBJECT
public:
    explicit CustomTitleBar(QWidget* parent = nullptr);
    // Hidden until the launcher's own window shows it; checked while the logs are open.
    // Who is signed in, in place of the ATW tile and name.
    void setAccount(QWidget* plate);
    void showAccount(bool on);
    // Neither the account nor the tile: setup pages have a tile of their own (setupheader.h).
    void showNothing();
    TitleButton* logs() const { return logsButton; }

protected:
    void mousePressEvent(QMouseEvent* event) override;
    void mouseMoveEvent(QMouseEvent* event) override;
    void mouseReleaseEvent(QMouseEvent* event) override;

private:
    TitleBadge* badge;
    QWidget* account = nullptr;
    TitleButton* logsButton;
    TitleButton* closeButton;
    QPoint dragOffset;
    bool manualDrag = false;
};

// Starts a native window move (Aero Snap on Windows, native drag on macOS).
// Returns false when the platform cannot, so callers can move manually.
bool startWindowMove(QWidget* widget);

#endif // CUSTOMTITLEBAR_H
