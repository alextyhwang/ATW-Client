//
// The key that seals what ATW keeps on this Linux computer (config/account.dat and unlock.dat). It lies in the desktop's keyring, if
// there is one (Secret Service: GNOME Keyring, KWallet, KeePassXC), otherwise in a file only this user can read,
// outside the package. A copy of the package alone therefore opens nothing, as on Windows.
// On the Mac it lies in the login Keychain, one for all packages of this user. Only the program that put it there reads it without a question from
// macOS, so that is a tiny one that stays the same file in every build of ATW (src/mac/keychain). It never lets macOS ask.
//

#ifndef ATW_AUTH_KEYRING_H
#define ATW_AUTH_KEYRING_H

#include <QByteArray>
#include <QString>

#ifndef Q_OS_WIN
namespace Keyring {

// The key this computer already has, or a new one. Empty when it cannot be read now, such as a keyring that stays locked.
// Asks the keyring once; the answer is kept until the program ends. gone: there is none, or it will never be given (told on the Mac only).
QByteArray key(bool make, QString* error = nullptr, bool* gone = nullptr);
#ifndef Q_OS_MACOS
enum class Place { Nowhere, Desktop, File };
// Where the key is, or would be put.
Place place();
QString filePath();
#endif

} // namespace Keyring
#endif

#endif // ATW_AUTH_KEYRING_H
