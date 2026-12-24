//
// Who is signed in, at the top left as in the game, and the list that opens below it: the
// saved accounts, a way to add one and, after a question, to remove one.
//

#ifndef ATW_GUI_ACCOUNTPLATE_H
#define ATW_GUI_ACCOUNTPLATE_H

#include <QList>
#include <QWidget>

#include "auth/accountstore.h"

class AccountMenu;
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
    // While the game runs, accounts are switched there.
    void setPlaying(bool playing);

    // First run and later: opens Microsoft sign-in when no account is saved.
    void promptSignInIfSignedOut();
    // Microsoft sign-in for one more account, or again for one in the list.
    void signIn();
    // Somebody signed in on a page of the first start.
    void signedInElsewhere();
    // Gives the saved sign-ins a master password, or takes it away again.
    void changePassword();

    QSize sizeHint() const override;

signals:
    void refreshed();
    void accountChanged();      // another account is current now, or the same one signed in again
    void message(const QString& text, bool error);

protected:
    void paintEvent(QPaintEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;

private:
    friend class AccountMenu;
    void activate();
    void closeMenu();
    void choose(const QString& localId);
    void remove(const QString& localId);

    const Config& config;
    FaceStore* faces;
    QList<AccountStore::AccountInfo> accounts;
    AccountMenu* menu = nullptr;
    bool playing = false;
    Hover* const hover = nullptr;
#ifdef Q_OS_MACOS
    void startAccountProgram(const QString& option);
    QProcess* accountProcess = nullptr;
#endif
};

#endif // ATW_GUI_ACCOUNTPLATE_H
