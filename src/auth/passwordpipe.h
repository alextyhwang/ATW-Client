//
// Hands the master password typed in the launcher's window to the atw-launch it has just started, so that LAUNCH does not
// ask for it again. The command line only names a pipe. It is open for this user alone, answers once, and only the program
// with the right process number; anybody else gets nothing, and atw-launch then asks the player itself.
//

#ifndef ATW_AUTH_PASSWORDPIPE_H
#define ATW_AUTH_PASSWORDPIPE_H

#include <QLocalServer>
#include <QString>

class PasswordPipe : public QObject {
    Q_OBJECT
public:
    explicit PasswordPipe(const QString& password, QObject* parent = nullptr);
    // For the command line, after --password-from. Empty when there is no pipe.
    QString name() const { return door.serverName(); }
    // Whom it is for. Until this is known nobody is answered. The pipe goes away by itself.
    void answer(qint64 pid);

    // In atw-launch: what the window says, or nothing.
    static QString read(const QString& name);

private:
    void tell();

    QLocalServer door;
    QString password;
    qint64 reader = 0;
};

#endif // ATW_AUTH_PASSWORDPIPE_H
