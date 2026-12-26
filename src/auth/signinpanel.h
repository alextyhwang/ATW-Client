//
// Sign-in with Microsoft from the first press to the player's name, in one place: the setup page (setupview.h) and the
// dialog the launcher and atw-launch open (signindialog.h) both show it. Every end has a way on.
//

#ifndef ATW_AUTH_SIGNINPANEL_H
#define ATW_AUTH_SIGNINPANEL_H

#include <QImage>
#include <QUrl>
#include <QWidget>

#include "auth/msaauth.h"

class FaceStore;
class MsaAuth;
class QLabel;
class QPushButton;
class QTimer;
struct MinecraftAccount;

class SignInPanel : public QWidget {
    Q_OBJECT
public:
    enum class State {
        Idle,       // "Sign in with Microsoft"
        Preparing,  // asking Microsoft for a code
        Waiting,    // the person is in the browser
        Finishing,  // Xbox and Minecraft
        Done,       // the player's name and face
        Failed      // what went wrong, and what to do
    };

    explicit SignInPanel(const QString& clientId, QWidget* parent = nullptr);

    State state() const { return now; }
    void start();
    // Back to the beginning. Nothing arrives afterwards.
    void cancel();

    // Seals the new sign-in with this password instead of leaving it to the system.
    void useMasterPassword(const QString& password, bool remember);
    QString masterPassword() const { return password; }
    QString accountName() const { return name; }

    // A page in the browser, for a code. Public for the tests.
    static QUrl pageFor(const QUrl& verification, const QString& code);

signals:
    void stateChanged();
    // An account was saved.
    void saved();
    // The player has seen it, or did not press anything for a moment.
    void finished();

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    void turn(State state, const QString& words);
    void take(const MinecraftAccount& account);
    void openPage();

    MsaAuth* auth;
    FaceStore* faces;
    QString clientId, password, name, uuid, code;
    MinecraftAccount unsaved;       // signed in, but it could not be written down
    bool remember = false, noMinecraft = false;
    QUrl page;
    State now = State::Idle;
    QLabel *big, *text;
    QPushButton *primary, *second, *third;
    QTimer *goOn, *beat;
    int tick = 0;
};

#endif // ATW_AUTH_SIGNINPANEL_H
