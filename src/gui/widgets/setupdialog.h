//
// Dialog in the first-run look: the launcher's frame, the ATW tile with a heading and
// text beside it, and one card with content and buttons. Used for the master password
// and Microsoft sign-in, so they feel like part of setup.
//

#ifndef ATW_GUI_SETUPDIALOG_H
#define ATW_GUI_SETUPDIALOG_H

#include <QDialog>
#include <QLineEdit>

class QHBoxLayout;
class QLabel;
class QPushButton;
class QToolButton;
class QVariantAnimation;
class QVBoxLayout;
class SetupHeader;

class SetupDialog : public QDialog {
    Q_OBJECT
public:
    explicit SetupDialog(const QString& title, const QString& body, QWidget* parent = nullptr);

    static QPushButton* button(const QString& text, bool primary);

protected:
    void showEvent(QShowEvent* event) override;
    void hideEvent(QHideEvent* event) override;
    // Text under the content: hints, progress, and errors in a warmer color.
    void setStatus(const QString& text, bool error = false);
    void setHeading(const QString& title, const QString& body);

    QVBoxLayout* content;   // between the text and the footer
    QHBoxLayout* leading;   // quiet actions on the left
    QHBoxLayout* trailing;  // main actions on the right

private:
    SetupHeader* header;
    QLabel* status;
};

// A password field that shows each character as a small raised block.
class BlockPasswordEdit : public QLineEdit {
    Q_OBJECT
public:
    explicit BlockPasswordEdit(const QString& placeholder, QWidget* parent = nullptr);
    void setShown(bool plain);      // as letters, like the button at its end does
    void setWrong(bool wrong);      // a red edge until something else is typed

protected:
    void paintEvent(QPaintEvent* event) override;
    void resizeEvent(QResizeEvent* event) override;
    void mouseMoveEvent(QMouseEvent* event) override;

private:
    QToolButton* reveal;
    QVariantAnimation* pop;
    int shown = 0;      // characters before the last change
    qreal newest = 1;   // size of the block that just appeared
    bool refused = false;
};

#endif // ATW_GUI_SETUPDIALOG_H
