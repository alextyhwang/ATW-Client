//
// The game leaving: its last picture gets slightly smaller and fades, with the launcher or
// the desktop behind it. One motion, the same from every screen. Windows, and Linux under X11.
//

#ifndef ATW_LAUNCH_CLOSEFADE_H
#define ATW_LAUNCH_CLOSEFADE_H

#include <QElapsedTimer>
#include <QImage>
#include <QWidget>

class QTimer;

class CloseFade : public QWidget {
    Q_OBJECT
public:
    // The visible window of the game, or 0. Its handle as a number, so callers need no windows.h.
    static quintptr find(qint64 pid);

    // launcher is the window that gets the keyboard afterwards, or 0.
    CloseFade(quintptr game, quintptr launcher, QWidget* parent = nullptr);
    // False when the game's picture could not be read. Nothing was shown then.
    // Afterwards the picture covers the game, which may end.
    bool start();

signals:
    void finished();

protected:
    void paintEvent(QPaintEvent* event) override;
    void closeEvent(QCloseEvent* event) override;

private:
    void step();
    void setAlpha(double opacity);

    quintptr game, launcher;
    QImage picture;
    QRect place;        // the picture now, in real pixels
    double alpha = 1;   // Linux: how much of it is there
    double time = 0;    // so far, with no jump over a slow frame
    bool hidden = false;
    QElapsedTimer last;
    QTimer* timer;
};

#endif // ATW_LAUNCH_CLOSEFADE_H
