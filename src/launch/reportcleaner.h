//
// Takes out of a crash report what belongs to the player before it can leave the PC: tokens and
// session ids, names, home folders, e-mail addresses, addresses of servers and computers, and Java's
// command line. Rather too much than too little; class names, versions and line numbers stay.
//

#ifndef ATW_LAUNCH_REPORTCLEANER_H
#define ATW_LAUNCH_REPORTCLEANER_H

#include <QString>
#include <QStringList>

namespace ReportCleaner {

// What this computer knows to be private. The patterns find the rest.
struct Known {
    QStringList names;      // of accounts, of the Windows user and the computer
    QStringList ids;        // account ids
    QStringList hosts;      // servers from the settings
    QStringList homes;      // folders with the user's name in them
    QString package;        // where ATW lies
};

// The Windows user, their folders and the package. Accounts and servers are added by the caller.
Known thisComputer();

QString clean(QString text, const Known& known);

} // namespace ReportCleaner

#endif // ATW_LAUNCH_REPORTCLEANER_H
