//
// The top of every setup page and dialog: the ATW tile, always at the same place and size, with a heading and a line or two
// beside it, over the picture of the window.
//

#ifndef ATW_GUI_SETUPHEADER_H
#define ATW_GUI_SETUPHEADER_H

#include <QFrame>
#include <QPixmap>

#include "gui/style/motion.h"

class QLabel;
class QPainter;

class SetupHeader : public QFrame {
    Q_OBJECT
public:
    explicit SetupHeader(QWidget* parent = nullptr);
    void setText(const QString& title, const QString& body);
    // Where the tile is, for what goes into it.
    QRect tileRect() const { return {12, 10, 64, 64}; }
    static constexpr int kHeight = 84;

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    QRect words() const;
    QPixmap wordsNow();
    void paintWords(QPainter& painter);

    QLabel *title, *body;
    QPixmap tile, before, after;    // the words that leave and those that arrive
    Motion change;
};

#endif // ATW_GUI_SETUPHEADER_H
