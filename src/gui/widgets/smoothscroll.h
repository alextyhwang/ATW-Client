#ifndef ATW_SMOOTHSCROLL_H
#define ATW_SMOOTHSCROLL_H

#include <QHash>
#include <QObject>

class QAbstractScrollArea;
class QApplication;
class QScrollBar;
class QVariantAnimation;
class QWheelEvent;

// How every list of the launcher follows the wheel. Fingers on a trackpad move it at once and exactly as far as the system says, with the
// momentum the system adds. A notch of a mouse eases, as far as Qt would jump. Log and text boxes, which count in lines, stay with Qt.
class SmoothScroll : public QObject {
    Q_OBJECT
public:
    // calm: the player wants no motion, so a notch jumps.
    static void install(QApplication& app, bool calm);
    explicit SmoothScroll(bool calm, QObject* parent = nullptr) : QObject(parent), calm(calm) {}

    // An area that answers a notch by itself. Up is positive.
    struct Rows {
        virtual void notch(double notches) = 0;
    protected:
        ~Rows() = default;
    };

    // What a turn means: pixels for fingers (small is true), or the 120 of a notch.
    struct Turn {
        bool small;
        double amount;
    };
    static Turn turn(const QWheelEvent* event);
    // For lists that only move by whole rows: how many, up is positive. rest keeps what was not enough for one.
    static int rows(const QWheelEvent* event, int row, double& rest);

protected:
    bool eventFilter(QObject* watched, QEvent* event) override;

private:
    struct Way {
        QVariantAnimation* motion = nullptr;
        int target = 0, set = 0;
        double rest = 0;
    };
    bool scroll(QAbstractScrollArea* area, const QWheelEvent* event);

    QHash<QScrollBar*, Way> ways;
    bool calm;
};

#endif // ATW_SMOOTHSCROLL_H
