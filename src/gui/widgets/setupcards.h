//
// What the first-start pages (setupview.h) are made of: the launchers that were found, the things to take over, versions and
// resource packs to choose, and the picture that fills while a version is being downloaded.
//

#ifndef ATW_GUI_SETUPCARDS_H
#define ATW_GUI_SETUPCARDS_H

#include <QAbstractButton>
#include <QImage>
#include <QPixmap>
#include <QVariantAnimation>
#include <QWidget>

#include "core/onboard/foundgames.h"
#include "gui/widgets/hover.h"

class PixelToggle;
class QLabel;

// How far along setup is.
class StepBlocks : public QWidget {
public:
    explicit StepBlocks(QWidget* parent = nullptr);
    void setStep(int step, int steps);

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    int step = 0, steps = 1;
};

// A launcher that was found: its logo as it is installed here (programicons.h), else a small drawing, and its name below.
class ProgramLogo : public QWidget {
public:
    ProgramLogo(FoundGames::Kind kind, const QString& name, const QImage& logo, QWidget* parent = nullptr);

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    FoundGames::Kind kind;
    QString name;
    QImage logo;
};

// One thing to take over: what, a few words and a switch. A click anywhere on it switches.
class ImportRow : public QWidget {
    Q_OBJECT
public:
    ImportRow(const QString& title, bool on, QWidget* parent = nullptr);
    void setDetail(const QString& text);
    bool isOn() const;

signals:
    void switched();

protected:
    void paintEvent(QPaintEvent* event) override;
    void mouseReleaseEvent(QMouseEvent* event) override;

private:
    QLabel* detail;
    PixelToggle* toggle;
};

// Raised, grows under the pointer, has a check when it is chosen.
class ChoiceCard : public QAbstractButton {
    Q_OBJECT
public:
    explicit ChoiceCard(int faceHeight, QWidget* parent = nullptr);
    static constexpr int kRoom = 5, kRoomAbove = 2, kEdge = 4;      // around the face, to grow into

protected:
    QRectF paintFace(QPainter& painter, bool lit);
    void paintFocus(QPainter& painter, const QRectF& face);
    // A box at the right with a check in it.
    void paintCheck(QPainter& painter, const QRectF& face, bool on);
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;

    const int faceHeight;

private:
    Hover hover{this};
    bool keyboardFocus = false;
};

// A Minecraft version with its picture.
class VersionCard : public ChoiceCard {
    Q_OBJECT
public:
    VersionCard(const QString& group, QWidget* parent = nullptr);
    void setVersion(const QString& version, const QString& words);
    QString version() const { return id; }

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    QString id, words;
    QPixmap icon;
    QImage scene;
};

// A resource pack, one of the player's own or one to download.
class PackCard : public ChoiceCard {
    Q_OBJECT
public:
    PackCard(const QString& title, const QString& words, QWidget* parent = nullptr);
    void setPicture(const QPixmap& picture);
    void setWords(const QString& words);

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    QString title, words;
    QPixmap picture;
};

// The picture of a version, filled from the left as far as its download is. It has the room to what is below in its own
// height, and folds up when there is nothing left to tell.
class DownloadBar : public QWidget {
    Q_OBJECT
public:
    explicit DownloadBar(QWidget* parent = nullptr);
    // after: what comes next, for example "then 26.4.1".
    void tell(const QString& version, qreal done, const QString& words, const QString& after = {});
    void rest();

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    void open(bool wanted);

    QString version, words, after;
    QImage scene;
    QVariantAnimation glide, fold;
    qreal shown = 0;
    bool wide = false;
};

#endif // ATW_GUI_SETUPCARDS_H
