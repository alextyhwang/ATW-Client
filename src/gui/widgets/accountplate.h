//
// Who is signed in, at the top left as in the game, and the list that opens below it: the
// saved accounts, a way to add one and, after a question, to remove one.
//

#ifndef ATW_GUI_ACCOUNTPLATE_H
#define ATW_GUI_ACCOUNTPLATE_H

#include <QList>
#include <QWidget>

#include "auth/accountstore.h"
#include "gui/widgets/skeleton.h"

class AccountMenu;
class AccountSession;
class Config;
class FaceStore;
class Hover;
class QProcess;

class AccountPlate : public QWidget {
    Q_OBJECT
public:
    explicit AccountPlate(const Config& config, QWidget* parent = nullptr);

    // Reads the saved accounts again, and takes over a switch made in the game.
    void refresh();
    bool isSignedIn() const { return !accounts.isEmpty(); }
    QString accountName() const { return isSignedIn() ? accounts.first().name : QString(); }
    FaceStore* faceStore() const { return faces; }
    // The saved sign-in, for everybody in this window who needs it.
    AccountSession* session() const { return shared; }
    // While the game runs, accounts are switched there.
    void setPlaying(bool playing);

    // First run and later: opens Microsoft sign-in when no account is saved.
    void promptSignInIfSignedOut();
    // Microsoft sign-in for one more account, or again for one in the list.
    void signIn();
#ifdef Q_OS_MACOS
    // Without a word about the master password of the one that is here.
    void signInAnew() { startAccountProgram(true); }
#endif
    // Somebody signed in on a page of the first start.
    void signedInElsewhere();
    enum class Unlocked { No, Yes, Offline };
    // Asks for the master password in the one window there is for it. Yes when the sign-in is open, also after signing in anew.
    Unlocked unlock(bool allowOffline = false);
    // Asks for a new master password for the saved sign-ins, or takes it away again.
    void setPassword();
    void dropPassword();

    QSize sizeHint() const override;

signals:
    void refreshed();
    void accountChanged();      // another account is current now, or the same one signed in again
    void message(const QString& text, bool error);

protected:
    bool event(QEvent* event) override;
    void paintEvent(QPaintEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;

private:
    friend class AccountMenu;
    void activate();
    void head(QPainter& painter, QWidget* on, const QString& uuid, qreal left, qreal top);
    void faceNews();
    void closeMenu();
    void choose(const QString& localId);
    void remove(const QString& localId);
    void protect(const QString& password, bool remember);

    const Config& config;
    FaceStore* faces;
    AccountSession* shared;
    // The shape of a head Minecraft is still asked for.
    Skeleton soon{[this]() { faceNews(); }};
    bool asking = false;        // the window for the password is open
    bool protecting = false;    // the protection is being changed
    QList<AccountStore::AccountInfo> accounts;
    AccountMenu* menu = nullptr;
    bool playing = false;
    Hover* const hover = nullptr;
#ifdef Q_OS_MACOS
    void startAccountProgram(bool anew = false);
    QProcess* accountProcess = nullptr;
#endif
};

#endif // ATW_GUI_ACCOUNTPLATE_H
