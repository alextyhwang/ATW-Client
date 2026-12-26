//
// Saved Microsoft sign-in. See accountstore.h.
//

#include "accountstore.h"

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QLockFile>
#include <QMessageAuthenticationCode>
#include <QMutex>
#include <QPasswordDigestor>
#include <QRandomGenerator>
#include <QRegularExpression>
#include <QSaveFile>
#include <QStandardPaths>
#include <QUuid>

#include <algorithm>
#include <memory>

#include "auth/keyring.h"
#include "util/fs.h"

#ifdef Q_OS_WIN
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <wincrypt.h>
#endif

#ifdef Q_OS_MACOS
#include <CoreFoundation/CoreFoundation.h>
#include <Security/Security.h>
#endif

namespace {
const int systemFileVersion = 1;   // sealed by the system: DPAPI, a Mac Keychain reference or keyring.h
const int passwordFileVersion = 2; // sealed with a master password, for players who want one
const char entropy[] = "ATW Client Microsoft account v1";

// Version 2 encryption, built only from Qt so Windows and Mac match:
// PBKDF2-HMAC-SHA256 turns the master password into a 32-byte encryption key
// and a 32-byte MAC key; HMAC-SHA256 in counter mode is the keystream; an
// HMAC-SHA256 tag over the header and ciphertext rejects wrong passwords and
// damaged files before anything is decrypted.
const char kdfName[] = "pbkdf2-sha256";
const int kdfIterations = 200000;
const int saltBytes = 16;
const int nonceBytes = 16;

QByteArray randomBytes(int count) {
    QByteArray bytes(count, Qt::Uninitialized);
    for (int i = 0; i < count; ++i)
        bytes[i] = char(QRandomGenerator::system()->bounded(256));
    return bytes;
}

struct PasswordKeys {
    QByteArray encryption;
    QByteArray authentication;
};

// Half a second of work on purpose, for everybody who tries passwords. The same file is opened several times in a row here,
// so this program keeps the last few keys as long as it runs, like the password itself. They are never written down.
struct KnownKeys {
    QString password;
    QByteArray salt;
    int iterations;
    PasswordKeys keys;
};
QMutex knownLock;
QList<KnownKeys> known;

PasswordKeys deriveKeys(const QString& password, const QByteArray& salt, int iterations) {
    {
        const QMutexLocker locker(&knownLock);
        for (const KnownKeys& each : std::as_const(known))
            if (each.salt == salt && each.iterations == iterations && each.password == password)
                return each.keys;
    }
    const QByteArray key = QPasswordDigestor::deriveKeyPbkdf2(
        QCryptographicHash::Sha256, password.toUtf8(), salt, iterations, 64);
    const PasswordKeys keys{key.left(32), key.mid(32)};
    if (iterations == 1)
        return keys;        // not a password, and no work
    const QMutexLocker locker(&knownLock);
    known.prepend({password, salt, iterations, keys});
    while (known.size() > 8)
        known.removeLast();
    return keys;
}

QByteArray applyKeystream(const QByteArray& data, const QByteArray& key, const QByteArray& nonce) {
    QByteArray output(data.size(), Qt::Uninitialized);
    QMessageAuthenticationCode mac(QCryptographicHash::Sha256, key);
    quint32 counter = 0;
    for (int offset = 0; offset < data.size(); offset += 32, ++counter) {
        const char counterBytes[4] = {char(counter >> 24), char(counter >> 16), char(counter >> 8), char(counter)};
        mac.reset();
        mac.addData(nonce);
        mac.addData(counterBytes, 4);
        const QByteArray block = mac.result();
        for (int i = 0; i < 32 && offset + i < data.size(); ++i)
            output[offset + i] = char(data[offset + i] ^ block[i]);
    }
    return output;
}

QByteArray authenticationTag(const QByteArray& key, const QString& localId, const QByteArray& salt,
                             const QByteArray& nonce, const QByteArray& ciphertext) {
    QMessageAuthenticationCode mac(QCryptographicHash::Sha256, key);
    mac.addData(QByteArray("atw-account-v2"));
    mac.addData(localId.toUtf8());
    mac.addData(salt);
    mac.addData(nonce);
    mac.addData(ciphertext);
    return mac.result();
}

bool sameBytes(const QByteArray& a, const QByteArray& b) {
    if (a.size() != b.size())
        return false;
    char difference = 0;
    for (int i = 0; i < a.size(); ++i)
        difference |= char(a[i] ^ b[i]);
    return difference == 0;
}

QJsonObject readJsonFile(const QString& path) {
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly))
        return {};
    return QJsonDocument::fromJson(file.readAll()).object();
}

bool writeJsonFile(const QString& path, const QJsonObject& object, QString* error) {
    QDir().mkpath(QFileInfo(path).absolutePath());
    QSaveFile file(path);
    if (!file.open(QIODevice::WriteOnly)
#ifdef Q_OS_LINUX
            // Everything written here belongs to the player alone, above all the game's token.
            || !file.setPermissions(QFile::ReadOwner | QFile::WriteOwner)
#endif
            || file.write(QJsonDocument(object).toJson()) < 0
            || !file.commit()) {
        if (error)
            *error = QStringLiteral("Cannot write %1: %2").arg(QDir::toNativeSeparators(path), file.errorString());
        return false;
    }
    return true;
}

#ifdef Q_OS_MACOS
constexpr char legacyKeychainMarker[] = "keychain-v1";
constexpr char keychainMarkerPrefix[] = "keychain-v2:";

QByteArray uniqueKeychainAccount(const QByteArray& marker) {
    const QByteArray prefix(keychainMarkerPrefix);
    if (!marker.startsWith(prefix) || marker.size() != prefix.size() + 32)
        return {};
    const QByteArray id = marker.mid(prefix.size());
    for (const char character : id)
        if (!((character >= '0' && character <= '9') || (character >= 'a' && character <= 'f')))
            return {};
    return QByteArray("microsoft-refresh-token-") + id;
}

CFMutableDictionaryRef keychainQuery(const QByteArray& marker) {
    const bool legacy = marker == QByteArray(legacyKeychainMarker);
    const QByteArray account = legacy ? QByteArray("microsoft-refresh-token") : uniqueKeychainAccount(marker);
    if (account.isEmpty())
        return nullptr;
    const CFMutableDictionaryRef query = CFDictionaryCreateMutable(
        kCFAllocatorDefault, 0, &kCFTypeDictionaryKeyCallBacks,
        &kCFTypeDictionaryValueCallBacks);
    const CFStringRef accountName = CFStringCreateWithBytes(kCFAllocatorDefault,
        reinterpret_cast<const UInt8*>(account.constData()), account.size(), kCFStringEncodingUTF8, false);
    CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword);
    // ATW_KEYCHAIN_SERVICE is for tests, which must not lie beside a player's own.
    const QByteArray service = legacy ? QByteArray("com.alextyhwang.atw-client.account.v1") : qEnvironmentVariableIsSet("ATW_KEYCHAIN_SERVICE")
        ? qgetenv("ATW_KEYCHAIN_SERVICE") + ".account" : QByteArray("com.alextyhwang.atw-client.account.v2");
    const CFStringRef serviceName = CFStringCreateWithCString(kCFAllocatorDefault, service.constData(), kCFStringEncodingUTF8);
    CFDictionarySetValue(query, kSecAttrService, serviceName);
    CFRelease(serviceName);
    CFDictionarySetValue(query, kSecAttrAccount, accountName);
    CFRelease(accountName);
    return query;
}

void clearReferencedKeychainSecret(const QByteArray& marker) {
    // Legacy v1 was shared by every package. It remains read-only because
    // deleting it could invalidate another installation or a copied package.
    if (uniqueKeychainAccount(marker).isEmpty())
        return;
    // One that an older build made stays behind: macOS would ask for the Mac's password to remove it.
    const Keyring::Quiet quiet;
    const CFMutableDictionaryRef query = keychainQuery(marker);
    SecItemDelete(query);
    CFRelease(query);
}
#endif
}

QString AccountStore::accountFilePath() {
#if defined(ATW_PACKAGE_MODE) || defined(ATW_TEST_PORTABLE)
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("config"), QStringLiteral("account.dat"));
#else
    return QStandardPaths::writableLocation(QStandardPaths::GenericConfigLocation) + QStringLiteral("/atw-client/account.dat");
#endif
}

namespace {
// The launcher's window and atw-launch both write the saved accounts. Who reads a file to replace it holds this meanwhile.
// It is only there for that moment, and a store that cannot be locked is used all the same.
class Alone {
public:
    Alone() {
        if (depth++ == 0) {
            const QString config = QFileInfo(AccountStore::accountFilePath()).path();
            QDir().mkpath(config);
            lock = std::make_unique<QLockFile>(config + QStringLiteral("/account.lock"));
            lock->setStaleLockTime(15000);
            lock->tryLock(5000);
        }
    }
    ~Alone() { --depth; }

private:
    static thread_local int depth;
    std::unique_ptr<QLockFile> lock;
};
thread_local int Alone::depth = 0;

QString othersPath() {
    return QFileInfo(AccountStore::accountFilePath()).dir().filePath(QStringLiteral("accounts"));
}

// Empty for anything that could lead out of the folder.
QString otherPath(const QString& localId) {
    static const QRegularExpression plain(QStringLiteral("^[0-9A-Za-z-]{1,64}$"));
    return plain.match(localId).hasMatch() ? othersPath() + '/' + localId + QStringLiteral("/account.dat") : QString();
}

AccountStore::LoadStatus loadFile(const QString& path, AccountStore::SavedAccount& saved, const QString& password, QString* error) {
    using AccountStore::LoadStatus;
    saved = {};
    if (error)
        error->clear();
    if (!QFile::exists(path))
        return LoadStatus::Missing;

    QFile input(path);
    if (!input.open(QIODevice::ReadOnly)) {
        if (error)
            *error = input.errorString();
        return LoadStatus::Unavailable;
    }
    const QJsonObject file = QJsonDocument::fromJson(input.readAll()).object();
    saved.localId = file["localId"].toString();
    saved.clientId = file["clientId"].toString();
    MinecraftAccount& account = saved.account;
    account.name = file["name"].toString();

    QByteArray plain;
    const int version = file["version"].toInt();
    if (version == passwordFileVersion) {
        if (password.isEmpty())
            return LoadStatus::Locked;
        const QByteArray salt = QByteArray::fromBase64(file["salt"].toString().toLatin1());
        const QByteArray nonce = QByteArray::fromBase64(file["nonce"].toString().toLatin1());
        const QByteArray ciphertext = QByteArray::fromBase64(file["secret"].toString().toLatin1());
        const QByteArray tag = QByteArray::fromBase64(file["tag"].toString().toLatin1());
        const int iterations = file["iterations"].toInt();
        if (file["kdf"].toString() != QLatin1String(kdfName) || iterations < 10000 || iterations > 10000000
                || salt.size() != saltBytes || nonce.size() != nonceBytes || ciphertext.isEmpty()
                || tag.size() != 32 || saved.localId.isEmpty())
            return LoadStatus::Unreadable;
        const PasswordKeys keys = deriveKeys(password, salt, iterations);
        if (!sameBytes(tag, authenticationTag(keys.authentication, saved.localId, salt, nonce, ciphertext)))
            return LoadStatus::WrongPassword;
        plain = applyKeystream(ciphertext, keys.encryption, nonce);
    } else if (version == systemFileVersion) {
#if defined(Q_OS_MACOS) && defined(ATW_CONFIG_ONLY)
        // The Keychain entry belongs to atw-launch; macOS would ask about any other program.
        if (error)
            *error = QStringLiteral("Start the game once, then this works for a day.");
        return LoadStatus::Unavailable;
#endif
        bool unavailable = false;
        plain = AccountStore::unprotect(QByteArray::fromBase64(file["secret"].toString().toLatin1()), error, &unavailable);
        if (unavailable)
            return LoadStatus::Unavailable;
    } else {
        return LoadStatus::Unreadable;
    }

    const QJsonObject secret = QJsonDocument::fromJson(plain).object();
    if (secret.isEmpty())
        return LoadStatus::Unreadable;
    account.uuid = secret["uuid"].toString();
    account.xuid = secret["xuid"].toString();
    account.accessToken = secret["accessToken"].toString();
    account.expiresAt = QDateTime::fromString(secret["expiresAt"].toString(), Qt::ISODate);
    account.refreshToken = secret["refreshToken"].toString();
    if (saved.localId.isEmpty() || account.uuid.isEmpty() || account.refreshToken.isEmpty())
        return LoadStatus::Unreadable;
    return LoadStatus::Ok;
}
}

AccountStore::LoadStatus AccountStore::load(SavedAccount& saved, const QString& password, QString* error) {
    return loadFile(accountFilePath(), saved, password, error);
}

AccountStore::LoadStatus AccountStore::open(SavedAccount& saved, QString& password, QString* error) {
    const LoadStatus status = load(saved, password, error);
    if (status != LoadStatus::Locked && status != LoadStatus::WrongPassword)
        return status;
    const QString kept = rememberedPassword();
    if (!kept.isEmpty() && kept != password && load(saved, kept, error) == LoadStatus::Ok) {
        password = kept;
        return LoadStatus::Ok;
    }
    password.clear();
    return status;
}

AccountStore::LoadStatus AccountStore::loadOther(const QString& localId, SavedAccount& saved, const QString& password) {
    return loadFile(otherPath(localId), saved, password, nullptr);
}

bool AccountStore::isPasswordProtected() {
    return readJsonFile(accountFilePath())["version"].toInt() == passwordFileVersion;
}

bool AccountStore::choseMasterPassword() {
    const QJsonObject file = readJsonFile(accountFilePath());
    return file["version"].toInt() == passwordFileVersion && file["chosen"].toBool();
}

QString AccountStore::sealedElsewhere() {
#ifdef Q_OS_MACOS
    // Copied from another Mac, or made by the build before an update.
    return QStringLiteral("This copy of ATW can't open your saved sign-in.");
#else
    return QStringLiteral("Your sign-in only opens on the computer it was made on.");
#endif
}

bool AccountStore::savedAccountMetadata(QString* name) {
    if (name)
        name->clear();
    const QJsonObject file = readJsonFile(accountFilePath());
    const int version = file["version"].toInt();
    if ((version != systemFileVersion && version != passwordFileVersion)
            || file["localId"].toString().isEmpty() || file["name"].toString().isEmpty())
        return false;
#ifdef Q_OS_MACOS
    if (version == systemFileVersion) {
        const QByteArray marker = QByteArray::fromBase64(file["secret"].toString().toLatin1());
        if (marker != QByteArray(legacyKeychainMarker) && uniqueKeychainAccount(marker).isEmpty())
            return false;
    }
#endif
    if (name)
        *name = file["name"].toString();
    return true;
}

namespace {
// Without a password the system seals it, for this computer and this user. chosen: the player wanted the password.
bool saveFile(const QString& path, const AccountStore::SavedAccount& saved, const QString& password, bool chosen, QString* error) {
    if (path.isEmpty())
        return false;
    const MinecraftAccount& account = saved.account;
    const QJsonObject secret{
        {"uuid", account.uuid},
        {"xuid", account.xuid},
        {"accessToken", account.accessToken},
        {"expiresAt", account.expiresAt.toUTC().toString(Qt::ISODate)},
        {"refreshToken", account.refreshToken}};
    if (password.isEmpty()) {
        QString why;
        QByteArray plain = QJsonDocument(secret).toJson(QJsonDocument::Compact);
        const QByteArray sealed = AccountStore::protect(plain, &why);
        plain.fill('\0');
        if (sealed.isEmpty()) {
            if (error)
                *error = why.isEmpty() ? QStringLiteral("The system could not protect the sign-in.") : why;
            return false;
        }
        if (writeJsonFile(path, {{"version", systemFileVersion}, {"localId", saved.localId}, {"clientId", saved.clientId}, {"name", account.name},
                                 {"uuid", account.uuid}, {"secret", QString::fromLatin1(sealed.toBase64())}}, error))
            return true;
#ifdef Q_OS_MACOS
        clearReferencedKeychainSecret(sealed);      // nothing would ever lead to it again
#endif
        return false;
    }
    const QByteArray salt = randomBytes(saltBytes);
    const QByteArray nonce = randomBytes(nonceBytes);
    const PasswordKeys keys = deriveKeys(password, salt, kdfIterations);
    const QByteArray ciphertext = applyKeystream(
        QJsonDocument(secret).toJson(QJsonDocument::Compact), keys.encryption, nonce);

    // Only the profile name and IDs stay readable, so the account list works
    // without the password.
    QJsonObject file{
        {"version", passwordFileVersion},
        {"localId", saved.localId},
        {"clientId", saved.clientId},
        {"name", account.name},
        {"uuid", account.uuid},
        {"kdf", QString::fromLatin1(kdfName)},
        {"iterations", kdfIterations},
        {"salt", QString::fromLatin1(salt.toBase64())},
        {"nonce", QString::fromLatin1(nonce.toBase64())},
        {"secret", QString::fromLatin1(ciphertext.toBase64())},
        {"tag", QString::fromLatin1(
            authenticationTag(keys.authentication, saved.localId, salt, nonce, ciphertext).toBase64())}};
    if (chosen)
        file["chosen"] = true;
    return writeJsonFile(path, file, error);
}
}

namespace {
// Replaces the file of an account. On the Mac the Keychain entry of the one before goes afterwards.
bool replaceFile(const QString& path, const AccountStore::SavedAccount& saved, const QString& password, QString* error, bool chosen = false) {
    const QJsonObject before = readJsonFile(path);
    if (!saveFile(path, saved, password, chosen || before["chosen"].toBool(), error))
        return false;
#ifdef Q_OS_MACOS
    if (before["version"].toInt() == systemFileVersion && before["localId"].toString() == saved.localId)
        clearReferencedKeychainSecret(QByteArray::fromBase64(before["secret"].toString().toLatin1()));
#endif
    return true;
}

bool hasPassword(const QString& path) {
    return readJsonFile(path)["version"].toInt() == passwordFileVersion;
}
}

bool AccountStore::renew(const SavedAccount& saved, const QString& password, QString* error) {
    const Alone alone;
    const bool current = readJsonFile(accountFilePath())["localId"].toString() == saved.localId;
    const QString path = current ? accountFilePath() : otherPath(saved.localId);
    // Each account keeps the protection it has.
    SavedAccount before;
    if (saved.localId.isEmpty() || path.isEmpty() || !QFile::exists(path) || (hasPassword(path) && loadFile(path, before, password, nullptr) != LoadStatus::Ok)) {
        if (error)
            *error = QStringLiteral("The saved sign-in was changed meanwhile.");
        return false;
    }
    return replaceFile(path, saved, hasPassword(path) ? password : QString(), error) && (!current || writeLunarAccount(saved, error));
}

bool AccountStore::save(const SavedAccount& saved, const QString& password, QString* error) {
    const Alone alone;
    // Only changePassword() takes a master password away.
    if (password.isEmpty() && hasPassword(accountFilePath()) && readJsonFile(accountFilePath())["localId"].toString() == saved.localId) {
        if (error)
            *error = QStringLiteral("This sign-in is protected by a master password.");
        return false;
    }
    return replaceFile(accountFilePath(), saved, password, error) && writeLunarAccount(saved, error);
}

bool AccountStore::changePassword(const QString& before, const QString& after, QString* error) {
    const Alone alone;
    SavedAccount current;
    if (loadFile(accountFilePath(), current, before, error) != LoadStatus::Ok) {
        if (error && error->isEmpty())
            *error = QStringLiteral("The saved sign-in could not be opened.");
        return false;
    }
    if (!replaceFile(accountFilePath(), current, after, error, true))
        return false;
    // Others may have a password of their own; those stay as they are.
    for (const QString& id : QDir(othersPath()).entryList(QDir::Dirs | QDir::NoDotAndDotDot)) {
        SavedAccount other;
        if (loadFile(otherPath(id), other, before, nullptr) == LoadStatus::Ok)
            replaceFile(otherPath(id), other, after, nullptr, true);
    }
    return true;
}

bool AccountStore::writeLunarAccount(const SavedAccount& saved, QString* error, bool active) {
    // Lunar's own field set, minus refreshToken. The refresh token stays in
    // account.dat only, and the key must be absent rather than empty: Lunar
    // refreshes every account whose refreshToken is non-null at startup, and an
    // empty one makes login.live.com return an error, so Lunar wipes the access
    // token and drops the account. See AccountStore::lunarAccountEntry().
    const QJsonObject entry = lunarAccountEntry(saved);
    for (const QString& path : FS::getAllLunarAccountsPaths()) {
        QJsonObject root = readJsonFile(path);
        if (root["mojangClientToken"].toString().isEmpty())
            root["mojangClientToken"] = QUuid::createUuid().toString(QUuid::Id128);
        QJsonObject accounts = root["accounts"].toObject();
        accounts[saved.localId] = entry;
        // Newer Lunar builds take an account without this key for signed out, and only refresh one that has run out. It stays
        // empty: the real one never leaves account.dat.
        if (path != FS::getLunarAccountsPath()) {
            QJsonObject newer = entry;
            newer["refreshToken"] = QString();
            accounts[saved.localId] = newer;
        }
        root["accounts"] = accounts;
        if (active)
            root["activeAccountLocalId"] = saved.localId;
        if (!writeJsonFile(path, root, error))
            return false;
    }
    return true;
}

// ---- Several accounts ----

QList<AccountStore::AccountInfo> AccountStore::accounts() {
    const QJsonObject lunar = readJsonFile(FS::getLunarAccountsPath())["accounts"].toObject();
    QList<AccountInfo> list;
    auto take = [&](const QString& path, bool current) {
        const QJsonObject file = readJsonFile(path);
        const QString id = file["localId"].toString(), name = file["name"].toString();
        const int version = file["version"].toInt();
        if (id.isEmpty() || name.isEmpty() || (version != systemFileVersion && version != passwordFileVersion))
            return;
        // A switch that was cut short can leave the current account in both places.
        for (const AccountInfo& known : list)
            if (known.localId == id)
                return;
        QString uuid = file["uuid"].toString();
        if (uuid.isEmpty())
            uuid = lunar[id].toObject()["minecraftProfile"].toObject()["id"].toString();
        list.append({id, name, uuid.remove('-'), current});
    };
    take(accountFilePath(), true);
    const int first = int(list.size());
    for (const QString& id : QDir(othersPath()).entryList(QDir::Dirs | QDir::NoDotAndDotDot))
        take(otherPath(id), false);
    std::sort(list.begin() + first, list.end(), [](const AccountInfo& a, const AccountInfo& b) {
        return a.name.compare(b.name, Qt::CaseInsensitive) < 0;
    });
    return list;
}

namespace {
// Copies the current account to its place among the others. True if there is none.
bool setAside(QString* error) {
    const QJsonObject current = readJsonFile(AccountStore::accountFilePath());
    const QString id = current["localId"].toString();
    if (id.isEmpty())
        return true;
    return writeJsonFile(otherPath(id), current, error);
}

void dropOther(const QString& localId) {
    const QString path = otherPath(localId);
    if (path.isEmpty())
        return;
    QFile::remove(path);
    QDir().rmdir(QFileInfo(path).path());
}

void setGameAccount(const QString& localId) {
    for (const QString& path : FS::getAllLunarAccountsPaths()) {
        QJsonObject root = readJsonFile(path);
        root["activeAccountLocalId"] = localId;
        writeJsonFile(path, root, nullptr);
    }
}
}

bool AccountStore::add(SavedAccount& saved, const QString& password, QString* error) {
    const Alone alone;
    const QList<AccountInfo> known = accounts();
    QString current;
    saved.localId.clear();
    for (const AccountInfo& account : known) {
        if (account.current)
            current = account.localId;
        if (!account.uuid.isEmpty() && account.uuid == saved.account.uuid)
            saved.localId = account.localId;
    }
    const bool replacesCurrent = !current.isEmpty() && saved.localId == current;
    if (saved.localId.isEmpty())
        saved.localId = QUuid::createUuid().toString(QUuid::WithoutBraces);
    // The account before is safe in its new place before its file is replaced.
    if (!replacesCurrent && !setAside(error))
        return false;
    // A new sign-in needs no old password: the account is replaced as a whole.
    if (!replaceFile(accountFilePath(), saved, password, error) || !writeLunarAccount(saved, error))
        return false;
    dropOther(saved.localId);
    return true;
}

bool AccountStore::makeCurrent(const QString& localId, QString* error) {
    const Alone alone;
    const QJsonObject current = readJsonFile(accountFilePath());
    if (current["localId"].toString() != localId) {
        const QJsonObject wanted = readJsonFile(otherPath(localId));
        if (wanted["localId"].toString() != localId) {
            if (error)
                *error = QStringLiteral("This account is no longer saved.");
            return false;
        }
        if (!setAside(error) || !writeJsonFile(accountFilePath(), wanted, error))
            return false;
        dropOther(localId);
    }
    setGameAccount(localId);
    return true;
}

bool AccountStore::remove(const QString& localId) {
    const Alone alone;
    const QList<AccountInfo> known = accounts();
    QString next;
    bool current = false;
    for (const AccountInfo& account : known) {
        if (account.localId == localId)
            current = account.current;
        else if (next.isEmpty())
            next = account.localId;
    }
    if (current && next.isEmpty()) {
        signOut();
        return !QFile::exists(accountFilePath());
    }
#ifdef Q_OS_MACOS
    const QJsonObject file = readJsonFile(current ? accountFilePath() : otherPath(localId));
    const QByteArray marker = file["version"].toInt() == systemFileVersion ? QByteArray::fromBase64(file["secret"].toString().toLatin1()) : QByteArray();
#endif
    // The one that stays takes over first, so there is never a moment without an account.
    if (current && !makeCurrent(next))
        return false;
    dropOther(localId);
#ifdef Q_OS_MACOS
    clearReferencedKeychainSecret(marker);
#endif
    for (const QString& path : FS::getAllLunarAccountsPaths()) {
        QJsonObject root = readJsonFile(path);
        QJsonObject entries = root["accounts"].toObject();
        if (entries.contains(localId)) {
            entries.remove(localId);
            root["accounts"] = entries;
            writeJsonFile(path, root, nullptr);
        }
    }
    return !QFile::exists(otherPath(localId));
}

bool AccountStore::followGame() {
    // Every start gives both games the current account, so one that differs was switched there.
    for (const QString& path : FS::getAllLunarAccountsPaths()) {
        const QString chosen = readJsonFile(path)["activeAccountLocalId"].toString();
        for (const AccountInfo& account : accounts())
            if (account.localId == chosen && !account.current)
                return makeCurrent(chosen);
    }
    return false;
}

QJsonObject AccountStore::lunarAccountEntry(const SavedAccount& saved) {
    const MinecraftAccount& account = saved.account;
    return QJsonObject{
        {"accessToken", account.accessToken},
        {"accessTokenExpiresAt", account.expiresAt.toUTC().toString(Qt::ISODateWithMs)},
        {"eligibleForMigration", false},
        {"hasMultipleProfiles", false},
        {"legacy", false},
        {"persistent", true},
        {"localId", saved.localId},
        {"minecraftProfile", QJsonObject{{"id", account.uuid}, {"name", account.name}}},
        {"remoteId", account.xuid.isEmpty() ? account.uuid : account.xuid},
        {"type", "Xbox"},
        {"username", account.name}};
}

namespace {
#ifndef Q_OS_WIN
// Sealed the same way as account.dat, but with a random key of this computer in place of the master password.
QByteArray sealWithKey(const QByteArray& plain, QString* error) {
    if (error)
        error->clear();
    const QByteArray key = plain.isEmpty() ? QByteArray() : Keyring::key(true, error);
    if (key.isEmpty())
        return {};
    const QByteArray salt = randomBytes(saltBytes), nonce = randomBytes(nonceBytes);
    const PasswordKeys keys = deriveKeys(QString::fromLatin1(key.toHex()), salt, 1);     // a random key needs no stretching
    const QByteArray secret = applyKeystream(plain, keys.encryption, nonce);
    return salt + nonce + authenticationTag(keys.authentication, QString::fromLatin1(entropy), salt, nonce, secret) + secret;
}

QByteArray openWithKey(const QByteArray& encrypted, QString* error, bool* unavailable) {
    if (error)
        error->clear();
    if (unavailable)
        *unavailable = false;
    constexpr int head = saltBytes + nonceBytes + 32;
    if (encrypted.size() <= head)
        return {};
    const QByteArray key = Keyring::key(false, error);
    if (key.isEmpty()) {
        if (unavailable)
            *unavailable = true;
        return {};
    }
    const QByteArray salt = encrypted.left(saltBytes), nonce = encrypted.mid(saltBytes, nonceBytes), secret = encrypted.mid(head);
    const PasswordKeys keys = deriveKeys(QString::fromLatin1(key.toHex()), salt, 1);
    if (!sameBytes(encrypted.mid(saltBytes + nonceBytes, 32), authenticationTag(keys.authentication, QString::fromLatin1(entropy), salt, nonce, secret)))
        return {};
    return applyKeystream(secret, keys.encryption, nonce);
}
#endif

// What is kept beside account.dat. The Mac's own protect() is for the sign-in itself and puts it into the Keychain as a whole.
#ifdef Q_OS_MACOS
QByteArray sealKept(const QByteArray& plain, QString* error) { return sealWithKey(plain, error); }
QByteArray openKept(const QByteArray& sealed) { return openWithKey(sealed, nullptr, nullptr); }
#else
QByteArray sealKept(const QByteArray& plain, QString* error) { return AccountStore::protect(plain, error); }
QByteArray openKept(const QByteArray& sealed) { return AccountStore::unprotect(sealed); }
#endif
}

QString AccountStore::rememberedWhere() {
#if defined(Q_OS_WIN)
    return QStringLiteral("Kept for your Windows account only. Turn this off on a shared PC.");
#elif defined(Q_OS_LINUX)
    return Keyring::place() == Keyring::Place::Desktop
        ? QStringLiteral("Sealed with a key in your desktop's keyring. Turn this off on a shared PC.")
        : QStringLiteral("Your desktop has no keyring, so the key is in a file only you can read. Turn this off on a shared PC.");
#else
    return QStringLiteral("Sealed with a key in your Keychain. Turn this off on a shared Mac.");
#endif
}

bool AccountStore::canRememberPassword() {
#if defined(Q_OS_MACOS) && defined(ATW_CONFIG_ONLY)
    return false;
#else
    return true;
#endif
}

bool AccountStore::remembersPassword() {
#ifdef Q_OS_MACOS
    return readJsonFile(rememberedPasswordPath())["version"].toInt() == 1;
#else
    return !rememberedPassword().isEmpty();
#endif
}

QString AccountStore::rememberedPasswordPath() {
    return QFileInfo(accountFilePath()).dir().filePath(QStringLiteral("unlock.dat"));
}

bool AccountStore::rememberPassword(const QString& localId, const QString& password) {
    if (!canRememberPassword() || localId.isEmpty() || password.isEmpty())
        return false;
    QByteArray plain = QJsonDocument(QJsonObject{{"localId", localId}, {"password", password}}).toJson(QJsonDocument::Compact);
    QString error;
    const QByteArray sealed = sealKept(plain, &error);
    plain.fill('\0');
    if (sealed.isEmpty()
            || !writeJsonFile(rememberedPasswordPath(),
                              {{"version", 1}, {"secret", QString::fromLatin1(sealed.toBase64())}}, &error)) {
        log(QStringLiteral("The master password could not be kept on this PC: ") + error);
        return false;
    }
#ifdef Q_OS_LINUX
    log(Keyring::place() == Keyring::Place::Desktop
            ? QStringLiteral("The master password is remembered. Its key is in the desktop's keyring.")
            : QStringLiteral("The master password is remembered. There is no keyring, so its key is in a file only this user can read."));
#endif
    return true;
}

QString AccountStore::rememberedPassword() {
    if (!canRememberPassword())
        return {};
    const QJsonObject file = readJsonFile(rememberedPasswordPath());
    if (file["version"].toInt() != 1)
        return {};
    const QJsonObject plain = QJsonDocument::fromJson(
        openKept(QByteArray::fromBase64(file["secret"].toString().toLatin1()))).object();
    return plain["password"].toString();
}

void AccountStore::forgetPassword() {
    QFile::remove(rememberedPasswordPath());
#ifdef Q_OS_MACOS
    Keyring::forget();
#endif
}

void AccountStore::signOut() {
    const Alone alone;
    forgetPassword();
    {
        const QMutexLocker locker(&knownLock);
        known.clear();
    }
    auto forget = [](const QString& path) {
#ifdef Q_OS_MACOS
        const QJsonObject file = readJsonFile(path);
        if (QFile::remove(path) && file["version"].toInt() == systemFileVersion)
            clearReferencedKeychainSecret(QByteArray::fromBase64(file["secret"].toString().toLatin1()));
#else
        QFile::remove(path);
#endif
    };
    forget(accountFilePath());
    for (const QString& id : QDir(othersPath()).entryList(QDir::Dirs | QDir::NoDotAndDotDot)) {
        forget(otherPath(id));
        dropOther(id);
    }
    QDir().rmdir(othersPath());

    for (const QString& path : FS::getAllLunarAccountsPaths()) {
        QJsonObject root = readJsonFile(path);
        if (root.isEmpty())
            continue;
        root["accounts"] = QJsonObject();
        root.remove(QStringLiteral("activeAccountLocalId"));
        QString error;
        if (!writeJsonFile(path, root, &error)) {
            log(QStringLiteral("Sign-out could not clear accounts.json: ") + error);
            QFile::remove(path);
        }
    }
}

bool AccountStore::hasUsableLunarAccount(QString* name) {
    MinecraftAccount account;
    if (!lunarSession(account))
        return false;
    if (name)
        *name = account.name;
    return true;
}

bool AccountStore::lunarSession(MinecraftAccount& account) {
    const QJsonObject root = readJsonFile(FS::getLunarAccountsPath());
    const QJsonObject entry = root["accounts"].toObject()[root["activeAccountLocalId"].toString()].toObject();
    const QJsonObject profile = entry["minecraftProfile"].toObject();
    account.accessToken = entry["accessToken"].toString();
    account.expiresAt = QDateTime::fromString(entry["accessTokenExpiresAt"].toString(), Qt::ISODateWithMs);
    if (!account.expiresAt.isValid())
        account.expiresAt = QDateTime::fromString(entry["accessTokenExpiresAt"].toString(), Qt::ISODate);
    account.name = profile["name"].toString();
    account.uuid = profile["id"].toString();
    return tokenIsFresh(account);
}

bool AccountStore::tokenIsFresh(const MinecraftAccount& account, int marginSeconds) {
    return !account.accessToken.isEmpty() && account.expiresAt.isValid()
        && account.expiresAt > QDateTime::currentDateTimeUtc().addSecs(marginSeconds);
}

#ifdef Q_OS_WIN
QByteArray AccountStore::protect(const QByteArray& plain, QString* error) {
    if (error)
        error->clear();
    DATA_BLOB input{DWORD(plain.size()), reinterpret_cast<BYTE*>(const_cast<char*>(plain.data()))};
    DATA_BLOB salt{DWORD(sizeof(entropy) - 1), reinterpret_cast<BYTE*>(const_cast<char*>(entropy))};
    DATA_BLOB output{};
    if (!CryptProtectData(&input, L"ATW Client account", &salt, nullptr, nullptr, CRYPTPROTECT_UI_FORBIDDEN, &output))
        return {};
    const QByteArray result(reinterpret_cast<const char*>(output.pbData), int(output.cbData));
    LocalFree(output.pbData);
    return result;
}

QByteArray AccountStore::unprotect(const QByteArray& encrypted, QString* error, bool* unavailable) {
    if (error)
        error->clear();
    if (unavailable)
        *unavailable = false;
    if (encrypted.isEmpty())
        return {};
    DATA_BLOB input{DWORD(encrypted.size()), reinterpret_cast<BYTE*>(const_cast<char*>(encrypted.data()))};
    DATA_BLOB salt{DWORD(sizeof(entropy) - 1), reinterpret_cast<BYTE*>(const_cast<char*>(entropy))};
    DATA_BLOB output{};
    if (!CryptUnprotectData(&input, nullptr, &salt, nullptr, nullptr, CRYPTPROTECT_UI_FORBIDDEN, &output))
        return {};
    const QByteArray result(reinterpret_cast<const char*>(output.pbData), int(output.cbData));
    SecureZeroMemory(output.pbData, output.cbData);
    LocalFree(output.pbData);
    return result;
}
#elif defined(Q_OS_MACOS)
QByteArray AccountStore::protect(const QByteArray& plain, QString* error) {
    if (error)
        error->clear();
    if (plain.isEmpty())
        return {};
    const QByteArray marker = QByteArray(keychainMarkerPrefix)
        + QUuid::createUuid().toString(QUuid::Id128).toLatin1();
    const CFDataRef value = CFDataCreate(kCFAllocatorDefault,
        reinterpret_cast<const UInt8*>(plain.constData()), plain.size());
    const CFMutableDictionaryRef item = keychainQuery(marker);
    CFDictionarySetValue(item, kSecAttrAccessible, kSecAttrAccessibleWhenUnlocked);
    CFDictionarySetValue(item, kSecValueData, value);
    const OSStatus status = SecItemAdd(item, nullptr);
    CFRelease(item);
    CFRelease(value);
    if (status != errSecSuccess && error)
        *error = QStringLiteral("macOS Keychain could not save the sign-in (error %1). Unlock your login Keychain and try again.").arg(status);
    return status == errSecSuccess ? marker : QByteArray();
}

QByteArray AccountStore::unprotect(const QByteArray& encrypted, QString* error, bool* unavailable) {
    if (error)
        error->clear();
    if (unavailable)
        *unavailable = false;
    const CFMutableDictionaryRef query = keychainQuery(encrypted);
    if (!query)
        return {};
    CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue);
    CFTypeRef result = nullptr;
    // An entry of another program, and that is the build before an update too: macOS would ask for the Mac's password in a window that looks like
    // a master password of ours. Nobody chose one, so a new sign-in it is.
    const Keyring::Quiet quiet;
    const OSStatus status = SecItemCopyMatching(query, &result);
    CFRelease(query);
    if (status != errSecSuccess || !result) {
        const bool refused = (status == errSecAuthFailed || status == errSecInteractionNotAllowed) && Keyring::unlocked();
        if (unavailable)
            *unavailable = status != errSecItemNotFound && !refused;
        if (error)
            *error = refused ? QStringLiteral("The saved sign-in belongs to another build of ATW (error %1).").arg(status) : QStringLiteral("macOS Keychain could not read the saved sign-in (error %1). Unlock your login Keychain and try again.").arg(status);
        return {};
    }
    const CFDataRef value = static_cast<CFDataRef>(result);
    const QByteArray plaintext(reinterpret_cast<const char*>(CFDataGetBytePtr(value)),
        int(CFDataGetLength(value)));
    CFRelease(value);
    return plaintext;
}
#elif defined(Q_OS_LINUX)
QByteArray AccountStore::protect(const QByteArray& plain, QString* error) { return sealWithKey(plain, error); }
QByteArray AccountStore::unprotect(const QByteArray& encrypted, QString* error, bool* unavailable) { return openWithKey(encrypted, error, unavailable); }
#else
// No OS-backed secret store is wired up on other systems.
QByteArray AccountStore::protect(const QByteArray&, QString* error) {
    if (error)
        *error = QStringLiteral("No operating-system secret store is available.");
    return {};
}
QByteArray AccountStore::unprotect(const QByteArray&, QString* error, bool* unavailable) {
    if (error)
        *error = QStringLiteral("No operating-system secret store is available.");
    if (unavailable)
        *unavailable = true;
    return {};
}
#endif

void AccountStore::log(const QString& message) {
    const QString logsDir = FS::getLunarLogsPath();
    QDir().mkpath(logsDir);
    QFile logFile(FS::combinePaths(logsDir, QStringLiteral("main.log")));
    if (logFile.open(QIODevice::Append | QIODevice::Text))
        logFile.write((QStringLiteral("[Account] ") + message + QStringLiteral("\n")).toUtf8());
}
