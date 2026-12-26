//
// Saved Microsoft sign-ins. The current one is in config/account.dat, every other one in
// config/accounts/<localId>/account.dat; choosing an account swaps the files. That name is
// what the release scripts and .gitignore look for, so all of them stay out of packages.
// Each file stands alone. The system seals it for this computer and this user (version 1: Windows DPAPI, with
// a key from keyring.h on the Mac and Linux), so nobody has to invent a password. Players who want one get version 2, encrypted with a key
// derived from their master password, which also opens on another computer.
// Lunar's accounts.json receives only the short-lived Minecraft token. A package with more
// versions has two Lunars and so two of these files; both always get the same.
//

#ifndef ATW_AUTH_ACCOUNTSTORE_H
#define ATW_AUTH_ACCOUNTSTORE_H

#include <QByteArray>
#include <QJsonObject>
#include <QList>
#include <QString>

#include "auth/msaauth.h"

namespace AccountStore {
    struct SavedAccount {
        QString localId;   // key of this account in Lunar's accounts.json
        QString clientId;  // the refresh token only works with this client ID
        MinecraftAccount account;
    };

    // What can be shown without the password.
    struct AccountInfo {
        QString localId, name;
        QString uuid;       // empty if not known yet
        bool current = false;
    };

    enum class LoadStatus {
        Missing,
        Ok,
        Locked,        // password-protected; call again with the master password
        WrongPassword, // the master password does not open this file
        Unavailable,   // OS secret store or account file cannot currently be read
        Unreadable     // sealed on another PC, for another user or by another build on the Mac, or damaged
    };

    QString accountFilePath();
    // Version 2 files need the master password; version 1 files ignore it.
    // localId, clientId and the profile name are filled in even when Locked.
    LoadStatus load(SavedAccount& saved, const QString& password = QString(), QString* error = nullptr);
    // The same with every password at hand: the one given, then the remembered one. password is the one that opened it
    // afterwards, or empty.
    LoadStatus open(SavedAccount& saved, QString& password, QString* error = nullptr);
    // True when account.dat is a version 2 (master password) file.
    bool isPasswordProtected();
    // And the player wanted it. Until December 23, 2026 every sign-in had to have one, and files of that time, or made with
    // --headless-sign-in, don't say so. A new sign-in asks for the password only then.
    bool choseMasterPassword();
    // Why a sign-in is Unreadable, for the player.
    QString sealedElsewhere();
    // Non-secret display metadata only. Never decrypts or touches Keychain,
    // and does not establish that the saved sign-in can be used.
    bool savedAccountMetadata(QString* name = nullptr);
    // Seals the session into account.dat, with the master password or, when that is empty, by the system. Then writes the
    // Minecraft token into accounts.json. An account with a master password is not saved without it.
    bool save(const SavedAccount& saved, const QString& password, QString* error = nullptr);
    // Puts a renewed session where the account is now: another may have become the current one meanwhile, its protection may
    // have changed, or it was removed. False if it is gone or the password does not open it.
    bool renew(const SavedAccount& saved, const QString& password, QString* error = nullptr);
    // Gives every account that opens with "before" the password "after". Empty stands for none, so the system seals them.
    bool changePassword(const QString& before, const QString& after, QString* error = nullptr);
    // active also makes it the account the game starts with.
    bool writeLunarAccount(const SavedAccount& saved, QString* error = nullptr, bool active = true);

    // Every saved account, the current one first, then by name.
    QList<AccountInfo> accounts();
    // Saves a new sign-in as the current account. The one before stays in the list; a sign-in
    // for a player who is in it already replaces that entry. Fills in saved.localId.
    bool add(SavedAccount& saved, const QString& password, QString* error = nullptr);
    bool makeCurrent(const QString& localId, QString* error = nullptr);
    // Forgets one account here and in the game. The next in the list takes the current one's place.
    bool remove(const QString& localId);
    // The player may have switched accounts in the game: true if the current one changed.
    bool followGame();
    // One that is not current, for refreshing its token.
    LoadStatus loadOther(const QString& localId, SavedAccount& saved, const QString& password);
    // The accounts.json entry for a saved account. It has no refreshToken key:
    // Lunar refreshes any account whose refreshToken is non-null, even "", and
    // invalidates the account when that refresh fails. That is 1.8.9's build; writeLunarAccount()
    // adds an empty key for the newer ones, which need it.
    QJsonObject lunarAccountEntry(const SavedAccount& saved);
    // Deletes every saved account and every account in accounts.json.
    void signOut();

    // True when accounts.json already holds a token that has not expired, for
    // packages built from a copied Lunar profile rather than ATW sign-in.
    bool hasUsableLunarAccount(QString* name = nullptr);
    // That account's id, name and Minecraft token. False when there is none to use.
    bool lunarSession(MinecraftAccount& account);
    bool tokenIsFresh(const MinecraftAccount& account, int marginSeconds = 600);

    // The master password, kept in config/unlock.dat so it is typed only once per
    // install. Windows encrypts it for the current Windows user (DPAPI); a copy of
    // the folder on another PC or for another user cannot open it and asks again.
    // On Linux its key is in the desktop's keyring or in a file (keyring.h).
    // One for all saved sign-ins, the one typed last. On the Mac its key is in the login Keychain, for atw-launch alone: the
    // launcher's window has it read and kept there (accountwork.h).
    bool canRememberPassword();
    // Whether the next start will probably find it, asked without opening anything.
    bool remembersPassword();
    // Where it is kept, for the player.
    QString rememberedWhere();
    QString rememberedPasswordPath();
    bool rememberPassword(const QString& localId, const QString& password);
    QString rememberedPassword();
    void forgetPassword();

    // OS-bound encryption (DPAPI / Keychain / keyring.h) for sign-ins without a master password and for unlock.dat.
    QByteArray protect(const QByteArray& plain, QString* error = nullptr);
    QByteArray unprotect(const QByteArray& encrypted, QString* error = nullptr, bool* unavailable = nullptr);

    // Appends to logs/launcher/main.log. Never pass token values.
    void log(const QString& message);
}

#endif // ATW_AUTH_ACCOUNTSTORE_H
