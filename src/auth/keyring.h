//
// The key that seals what ATW keeps on this Linux computer (config/unlock.dat). It lies in the desktop's keyring, if
// there is one (Secret Service: GNOME Keyring, KWallet, KeePassXC), otherwise in a file only this user can read,
// outside the package. A copy of the package alone therefore opens nothing, as on Windows.
//

#ifndef ATW_AUTH_KEYRING_H
#define ATW_AUTH_KEYRING_H

#include <QByteArray>
#include <QString>

#ifdef Q_OS_LINUX
namespace Keyring {

enum class Place { Nowhere, Desktop, File };

// The key this computer already has, or a new one. Empty when it cannot be read now, such as a keyring that stays locked.
// Asks the keyring once; the answer is kept until the program ends.
QByteArray key(bool make, QString* error = nullptr);
// Where the key is, or would be put.
Place place();
QString filePath();

} // namespace Keyring
#endif

#endif // ATW_AUTH_KEYRING_H
