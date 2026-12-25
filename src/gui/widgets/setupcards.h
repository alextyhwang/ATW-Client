//
// What the first-start pages (setupview.h) are made of: the launchers that were found, the things to take over, versions and
// resource packs to choose, and the picture that fills while a version is being downloaded.
//

#ifndef ATW_GUI_SETUPCARDS_H
#define ATW_GUI_SETUPCARDS_H

#include <QAbstractButton>
#include <QImage>
#include <QPixmap>
#include <QWidget>

#include "core/onboard/foundgames.h"
#include "gui/style/motion.h"
#include "gui/widgets/skeleton.h"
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
    Motion filled;      // how many blocks, on its way to the step
};

// The surface of a card, in one color, with everything else on it. What is under it is not painted when something on it changes.
class CardSurface : public QWidget {
public:
    explicit CardSurface(QWidget* parent = nullptr);

protected:
    void paintEvent(QPaintEvent* event) override;
};

// A launcher that was found: its logo as it is installed here (programicons.h), else a small drawing, and its name below.
class ProgramLogo : public QWidget {
public:
    ProgramLogo(FoundGames::Kind kind, const QString& name, const QImage& logo, QWidget* parent = nullptr);

    // The logo alone, as it is here, and where.
    QPixmap picture() const;
    QRect pictureRect() const;

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    FoundGames::Kind kind;
    QString name;
    QImage logo;
};

// The logos going into the ATW tile while their things come over, on top of everything else in the window.
class Flight : public QWidget {
public:
    // The target is in the coordinates of over. It deletes itself.
    Flight(QWidget* over, const QVector<ProgramLogo*>& logos, const QRect& target);

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    struct One { QPixmap picture; QRectF from; };
    QRectF place(const One& one) const;
    QRect area() const;

    QVector<One> all;
    QRectF target;
    QRect painted;
    Motion change;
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

// Raised, grows under the pointer, has a check when it is chosen. It is painted once for each state it has, and then only
// those pictures move. It lies on the surface of a card.
class ChoiceCard : public QAbstractButton {
    Q_OBJECT
public:
    explicit ChoiceCard(int faceHeight, QWidget* parent = nullptr);
    static constexpr int kRoom = 5, kRoomAbove = 2, kEdge = 4;      // around the face, to grow into

protected:
    // What is on the face, chosen or not.
    virtual void paintContent(QPainter& painter, const QRectF& face, bool on) = 0;
    // It looks different now. Eased: the new picture comes over the old one.
    void renew(bool eased = false);
    void paintEvent(QPaintEvent* event) override;
    void checkStateSet() override;
    void nextCheckState() override;
    void changeEvent(QEvent* event) override;
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;

    const int faceHeight;

private:
    // The whole widget, large when it is under the pointer.
    const QPixmap& picture(bool on, bool large);
    void paintCheck(QPainter& painter, const QRectF& face, bool on);

    Hover hover{this};
    Motion chosen, coming;      // how much of it is chosen, and how far the new picture is over the last one
    QPixmap pictures[2][2], last;
    QSize size;                 // of the pictures, in the screen's pixels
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
    void paintContent(QPainter& painter, const QRectF& face, bool on) override;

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
    // It is on its way; then it is here, or empty when there is none.
    void expectPicture();
    void setPicture(const QPixmap& picture);
    void setWords(const QString& words);

protected:
    void paintContent(QPainter& painter, const QRectF& face, bool on) override;
    void paintEvent(QPaintEvent* event) override;

private:
    QString title, words;
    QPixmap picture;
    Skeleton soon{[this]() { update(); }};
};

// Where packs will be as soon as their list is here.
class PackPlaceholder : public QWidget {
public:
    explicit PackPlaceholder(QWidget* parent = nullptr);

protected:
    void paintEvent(QPaintEvent* event) override;
};

// The picture of a version, filled from the left as far as its download is. It has the room to what is below in its own
// height. It opens and closes only together with a change of the page (settle), so nothing on a page moves away under the pointer.
class DownloadBar : public QWidget {
    Q_OBJECT
public:
    explicit DownloadBar(QWidget* parent = nullptr);
    // after: what comes next, for example "then 26.4.1".
    void tell(const QString& version, qreal done, const QString& words, const QString& after = {});
    // Nothing is loading any more: the last one is here, or stopped on the way. The words stay until the page changes.
    void rest(bool here);
    QString shown() const { return version; }
    // Whether it has a place it does not need, or none, and then to change that.
    bool unsettled() const { return wanted == !height(); }
    void settle();

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    int edge() const;           // where the picture ends, in the screen's pixels

    QString version, words, after;
    QImage scene;
    QPixmap cut;                // of it, as it lies in the line
    Motion glide;
    int painted = -1;
    bool wanted = false;
};

#endif // ATW_GUI_SETUPCARDS_H
