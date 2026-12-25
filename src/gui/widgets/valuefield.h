//
// The value beside a slider, which a click turns into a field: Enter or a click elsewhere takes the number, Escape or
// nonsense leaves the old one. The game has the same (NumberBox.java).
//

#ifndef ATW_GUI_VALUEFIELD_H
#define ATW_GUI_VALUEFIELD_H

#include <QLineEdit>

class ValueField : public QLineEdit {
    Q_OBJECT
public:
    explicit ValueField(QWidget* parent = nullptr);

    // The words for the value now.
    void setValue(const QString& words);

signals:
    // unit is what stood behind the number, in small letters, or empty.
    void entered(double number, const QString& unit);

protected:
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;

private:
    void take();

    QString value;
};

#endif // ATW_GUI_VALUEFIELD_H
