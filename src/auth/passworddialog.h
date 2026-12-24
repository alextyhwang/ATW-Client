//
// The master password, everywhere the same: the player's head and name, one field, and below it one line for everything there
// is to say. The panel is a page of the first start (setupview.h) and the middle of the dialog, which the launcher's window
// and atw-launch open. A wrong password is told at the field, and the window stays.
//

#ifndef ATW_AUTH_PASSWORDDIALOG_H
#define ATW_AUTH_PASSWORDDIALOG_H

#include <functional>

#include "gui/widgets/setupdialog.h"

class FaceStore;
class QCheckBox;

class PasswordPanel : public QWidget {
    Q_OBJECT
public:
    // Create: one field that shows what is typed, because it is typed only once.
    enum class Mode { Unlock, Create };
    explicit PasswordPanel(Mode mode, QWidget* parent = nullptr);

    // What the header beside it says.
    static QString title(Mode mode);
    static QString body(Mode mode);
    // The computer cannot keep the password. Calm: everything works, it is only typed again.
    static QString notKept();
    // Reads again whose sign-in it is.
    void showAccount();
    // Only the head and the name stay.
    void rest();

    QString password() const { return edit->text(); }
    bool remember() const;
    // Checks what can be checked here, then says submitted() and waits.
    void submit();
    bool waits() const { return waiting; }
    void wrong();
    void problem(const QString& text);
    void clear();

signals:
    void submitted(const QString& password, bool remember);
    void waitingChanged(bool waits);

protected:
    bool eventFilter(QObject* watched, QEvent* event) override;
    void paintEvent(QPaintEvent* event) override;

private:
    void wait(bool on);
    void tell();

    const Mode mode;
    BlockPasswordEdit* edit;
    QLabel *big, *hint;
    QCheckBox* rememberBox;
    QLabel* rememberLabel;
    FaceStore* faces;
    QString uuid, trouble;
    bool waiting = false, caps = false;
};

class PasswordDialog : public SetupDialog {
    Q_OBJECT
public:
    using Mode = PasswordPanel::Mode;
    // What the user picked when the dialog was accepted.
    enum class Choice { Password, SignInAgain, Offline };

    explicit PasswordDialog(Mode mode, bool allowOffline = false, QWidget* parent = nullptr);

    // Where the sign-in is opened by the program itself: opens tells whether a password is right, on another thread. After a
    // right one the dialog keeps it, if the player wants that.
    void checkWith(const std::function<bool(const QString&)>& opens);

    PasswordPanel* panel() const { return middle; }
    QString password() const { return middle->password(); }
    bool remember() const { return middle->remember(); }
    Choice choice() const { return picked; }
    // The password was right. When the computer could not keep it, the player reads that first.
    void right(bool kept = true);

private:
    void pick(Choice choice);

    PasswordPanel* middle;
    QPushButton *main, *forgot = nullptr, *offline = nullptr;
    bool over = false;
    Choice picked = Choice::Password;
};

#endif // ATW_AUTH_PASSWORDDIALOG_H
