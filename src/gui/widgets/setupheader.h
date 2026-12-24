//
// The top of every setup page and dialog: the ATW tile, always at the same place and size, with a heading and a line or two
// beside it, over the picture of the window.
//

#ifndef ATW_GUI_SETUPHEADER_H
#define ATW_GUI_SETUPHEADER_H

#include <QFrame>

class QLabel;

class SetupHeader : public QFrame {
    Q_OBJECT
public:
    explicit SetupHeader(QWidget* parent = nullptr);
    void setText(const QString& title, const QString& body);
    static constexpr int kHeight = 84;

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    QLabel *title, *body;
};

#endif // ATW_GUI_SETUPHEADER_H
