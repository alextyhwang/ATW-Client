//
// The key that seals what ATW keeps on this Linux computer (config/unlock.dat). It lies in the desktop's keyring, if
// there is one (Secret Service: GNOME Keyring, KWallet, KeePassXC), otherwise in a file only this user can read,
// outside the package. A copy of the package alone therefore opens nothing, as on Windows.
// On the Mac it lies in the login Keychain, one for each program and package. Only the program that put it there reads it without a question from
// macOS, so that is atw-launch alone, and it never lets macOS ask: after an update of ATW the master password is typed once more.
//

#ifndef ATW_AUTH_KEYRING_H
#define ATW_AUTH_KEYRING_H

#include <QByteArray>
#include <QString>

#ifndef Q_OS_WIN
namespace Keyring {

// The key this computer already has, or a new one. Empty when it cannot be read now, such as a keyring that stays locked.
// Asks the keyring once; the answer is kept until the program ends.
QByteArray key(bool make, QString* error = nullptr);
#ifdef Q_OS_MACOS
void forget();
// While one of these is there, a request that needs the player's consent fails instead of showing a window of macOS.
class Quiet {
public:
    Quiet();
    ~Quiet();
    Quiet(const Quiet&) = delete;
    Quiet& operator=(const Quiet&) = delete;

private:
    unsigned char before = true;
};
// The login Keychain is open. False also when it cannot be asked.
bool unlocked();
#else
enum class Place { Nowhere, Desktop, File };
// Where the key is, or would be put.
Place place();
QString filePath();
#endif

} // namespace Keyring
#endif

#endif // ATW_AUTH_KEYRING_H
