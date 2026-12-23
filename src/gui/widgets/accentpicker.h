//
// Eight raised accent swatches that behave as one radio group.
//

#ifndef ATW_GUI_ACCENTPICKER_H
#define ATW_GUI_ACCENTPICKER_H

#include <QAbstractButton>
#include <QWidget>

class AccentSwatch : public QAbstractButton {
    Q_OBJECT
public:
    AccentSwatch(int preset, bool large, QWidget* parent = nullptr);
    QSize sizeHint() const override;

protected:
    void paintEvent(QPaintEvent* event) override;
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;

private:
    int preset;
    bool large;
    bool keyboardFocus = false;
};

class AccentPicker : public QWidget {
    Q_OBJECT
public:
    enum class Layout { Row, Grid };
    explicit AccentPicker(Layout layout, QWidget* parent = nullptr);

signals:
    // The player picked a preset. The owner decides whether to preview or save.
    void picked(const QString& id);

private:
    void sync();
    QList<AccentSwatch*> swatches;
};

#endif // ATW_GUI_ACCENTPICKER_H
