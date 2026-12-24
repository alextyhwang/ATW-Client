//
// One errand with the saved sign-in: open it and have a Minecraft token that works, or change how it is protected. The
// launcher's window does it here. On the Mac the Keychain answers atw-launch alone, so there the window starts
// atw-launch --account-work for each errand and both talk in one line of JSON each way, through pipes: a password never
// stands on a command line or in a file, and the refresh token never leaves the program that opened the sign-in.
//

#ifndef ATW_AUTH_ACCOUNTWORK_H
#define ATW_AUTH_ACCOUNTWORK_H

#include <QObject>

#include "auth/accountstore.h"

class AccountWork : public QObject {
    Q_OBJECT
public:
    struct Order {
        QString password;       // what is known or was typed; the remembered one is tried after it
        bool typed = false;     // it was typed just now, so nothing else may open the sign-in in its place
        bool remember = false;  // keep it if it is right
        bool renew = false;     // a new token even if the saved one looks good
        // Protect instead: "after" becomes the password, or the system takes over when that is empty.
        bool protect = false;
        QString after;
    };
    enum class Status {
        Ready,          // id and token
        Locked,         // there is a master password, and nobody has typed it yet
        WrongPassword,  // the typed one
        SignedOut,      // no account here
        Foreign,        // sealed on another computer, or damaged: only a new sign-in helps
        Expired,        // Microsoft wants a new sign-in; the password is right
        Renewing,       // open, and a new token is on its way: another answer follows
        Offline,        // open, but Microsoft cannot be reached
        Failed          // why
    };
    enum class Kept { NotAsked, Yes, No };
    struct Answer {
        Status status = Status::Failed;
        QString id, token, why;
        QString password;       // what opened it. Never leaves this program
        Kept kept = Kept::NotAsked;
        bool protects = false;  // it answers an order to change the protection
        bool last() const { return status != Status::Renewing; }
        bool opened() const { return status == Status::Ready || status == Status::Renewing || status == Status::Expired || status == Status::Offline; }
    };

    explicit AccountWork(const QString& configuredClientId, QObject* parent = nullptr);
    // Answers later with done(), until one of them is the last().
    void start(const Order& order);

    // atw-launch --account-work: the errand from standard input, the answer to standard output.
    static int serve(const QString& configuredClientId);

signals:
    void done(const AccountWork::Answer& answer);

private:
    struct Loaded {
        AccountStore::LoadStatus status;
        AccountStore::SavedAccount saved;
        QString password, error;
    };
    void take(const Loaded& loaded);
    void refresh();
    void finish(Status status, const QString& why = {});
#ifdef ATW_CONFIG_ONLY
    void ask();
#endif

    QString configuredClientId;
    Order order;
    AccountStore::SavedAccount saved;
    Answer answer;
};

#endif // ATW_AUTH_ACCOUNTWORK_H
