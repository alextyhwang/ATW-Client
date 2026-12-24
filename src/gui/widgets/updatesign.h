//
// The small button at the top of the launcher that says a new version is here. It lights up a few times and is then as still as its neighbors.
//

#ifndef ATW_GUI_UPDATESIGN_H
#define ATW_GUI_UPDATESIGN_H

#include <QAbstractButton>
#include <QPixmap>

#include "gui/style/motion.h"

class Hover;

class UpdateSign : public QAbstractButton {
    Q_OBJECT
public:
    explicit UpdateSign(QWidget* parent = nullptr);
    // Comes in, or goes without a word.
    void offer(const QString& version);
    void take();
    QSize sizeHint() const override;
    // The button without the light around it.
    QRect face() const;

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    Hover* const hover;
    Motion light;       // seconds since it came
    QPixmap halo;
    QString version;
};

#endif // ATW_GUI_UPDATESIGN_H
