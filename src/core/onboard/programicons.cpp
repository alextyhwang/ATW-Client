#if defined(_WIN32) && !defined(_WIN32_WINNT)
#define _WIN32_WINNT 0x0A00   // before any header picks an older one
#endif

#include "programicons.h"

#include <QBuffer>
#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QFileInfo>
#include <QImageReader>
#include <QRegularExpression>
#include <QSettings>
#include <QStandardPaths>
#include <QStringList>
#include <QtEndian>

#include "core/packs/packscanner.h"

#ifdef Q_OS_WIN
#include <windows.h>
#include <shlobj.h>
#include <shobjidl.h>
#endif

namespace {
using FoundGames::Kind;
constexpr int kSize = 128, kSmallest = 48;

#if defined(Q_OS_WIN)
// Windows' own picture of a program, a shortcut or an app from its store.
QImage shellPicture(const QString& name) {
    IShellItemImageFactory* factory = nullptr;
    const QString path = QDir::toNativeSeparators(name);
    if (FAILED(SHCreateItemFromParsingName(reinterpret_cast<const wchar_t*>(path.utf16()), nullptr, IID_PPV_ARGS(&factory))))
        return {};
    HBITMAP bitmap = nullptr;
    const HRESULT done = factory->GetImage(SIZE{kSize, kSize}, SIIGBF_ICONONLY | SIIGBF_BIGGERSIZEOK, &bitmap);
    factory->Release();
    if (FAILED(done) || !bitmap)
        return {};
    QImage image;
    BITMAP about{};
    if (GetObjectW(bitmap, sizeof about, &about) && about.bmBitsPixel == 32 && about.bmWidth > 0 && about.bmWidth <= 1024 && about.bmHeight > 0 && about.bmHeight <= 1024) {
        image = QImage(about.bmWidth, about.bmHeight, QImage::Format_ARGB32_Premultiplied);
        BITMAPINFO info{};
        info.bmiHeader.biSize = sizeof info.bmiHeader;
        info.bmiHeader.biWidth = about.bmWidth;
        info.bmiHeader.biHeight = -about.bmHeight;
        info.bmiHeader.biPlanes = 1;
        info.bmiHeader.biBitCount = 32;
        const HDC screen = GetDC(nullptr);
        if (!GetDIBits(screen, bitmap, 0, UINT(about.bmHeight), image.bits(), &info, DIB_RGB_COLORS))
            image = {};
        ReleaseDC(nullptr, screen);
    }
    DeleteObject(bitmap);
    return image;
}

QString folder(int csidl) {
    wchar_t path[MAX_PATH];
    return SHGetFolderPathW(nullptr, csidl, nullptr, SHGFP_TYPE_CURRENT, path) == S_OK ? QDir::fromNativeSeparators(QString::fromWCharArray(path)) : QString();
}

QImage find(Kind kind) {
    const QString local = folder(CSIDL_LOCAL_APPDATA), programs = folder(CSIDL_PROGRAM_FILES), programs86 = folder(CSIDL_PROGRAM_FILESX86);
    QStringList places, shortcuts;
    switch (kind) {
    case Kind::Minecraft:
        places << programs86 + QStringLiteral("/Minecraft Launcher/MinecraftLauncher.exe") << programs + QStringLiteral("/Minecraft Launcher/MinecraftLauncher.exe")
               << QStringLiteral("C:/XboxGames/Minecraft Launcher/Content/Minecraft.exe");
        shortcuts << QStringLiteral("Minecraft Launcher.lnk") << QStringLiteral("Minecraft.lnk");
        break;
    case Kind::Lunar:
        places << local + QStringLiteral("/Programs/lunarclient/Lunar Client.exe") << local + QStringLiteral("/Programs/launcher/Lunar Client.exe")
               << programs + QStringLiteral("/Lunar Client/Lunar Client.exe");
        shortcuts << QStringLiteral("Lunar Client.lnk");
        break;
    case Kind::Badlion:
        places << programs + QStringLiteral("/Badlion Client/Badlion Client.exe") << local + QStringLiteral("/Programs/Badlion Client/Badlion Client.exe");
        shortcuts << QStringLiteral("Badlion Client.lnk");
        break;
    default:
        return {};
    }
    for (const int menu : {CSIDL_PROGRAMS, CSIDL_COMMON_PROGRAMS, CSIDL_DESKTOPDIRECTORY, CSIDL_COMMON_DESKTOPDIRECTORY})
        for (const QString& name : shortcuts) {
            places << folder(menu) + '/' + name;
            places << folder(menu) + '/' + name.chopped(4) + '/' + name;
        }
    for (const QString& place : places) {
        if (!QFileInfo::exists(place))
            continue;
        const QImage image = shellPicture(place);
        if (!image.isNull())
            return image;
    }
    // Minecraft's launcher from the store has no file one may open, but Windows knows its picture.
    return kind == Kind::Minecraft ? shellPicture(QStringLiteral("shell:AppsFolder\\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft")) : QImage();
}
#elif defined(Q_OS_MACOS)
// An .icns file is a row of pictures, the larger ones as PNG.
QImage fromIcns(const QString& path) {
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly) || file.size() > 32 * 1024 * 1024)
        return {};
    const QByteArray data = file.readAll();
    QImage best;
    for (qint64 at = 8; at + 8 <= data.size();) {
        const qint64 length = qFromBigEndian<quint32>(reinterpret_cast<const uchar*>(data.constData()) + at + 4);
        if (length < 8 || at + length > data.size())
            break;
        if (data.mid(int(at) + 8, 8) == QByteArray("\x89PNG\r\n\x1a\n", 8)) {
            const QImage image = QImage::fromData(data.mid(int(at) + 8, int(length) - 8), "PNG");
            if (!image.isNull() && (best.isNull() || (best.width() < kSize ? image.width() > best.width() : image.width() >= kSize && image.width() < best.width())))
                best = image;
        }
        at += length;
    }
    return best;
}

QImage find(Kind kind) {
    const QString name = kind == Kind::Minecraft ? QStringLiteral("Minecraft.app") : kind == Kind::Lunar ? QStringLiteral("Lunar Client.app")
        : kind == Kind::Badlion ? QStringLiteral("Badlion Client.app") : QString();
    if (name.isEmpty())
        return {};
    for (const QString& root : {QStringLiteral("/Applications/"), PackPlaces::home().home + QStringLiteral("/Applications/")}) {
        const QDir resources(root + name + QStringLiteral("/Contents/Resources"));
        QString icon = QSettings(root + name + QStringLiteral("/Contents/Info.plist"), QSettings::NativeFormat).value(QStringLiteral("CFBundleIconFile")).toString();
        if (!icon.isEmpty() && !icon.endsWith(QLatin1String(".icns")))
            icon += QStringLiteral(".icns");
        QStringList files = resources.entryList({QStringLiteral("*.icns")}, QDir::Files);
        if (!icon.isEmpty())
            files.prepend(icon);
        for (const QString& file : files) {
            const QImage image = fromIcns(resources.filePath(file));
            if (!image.isNull())
                return image;
        }
    }
    return {};
}
#else
QImage find(Kind kind) {
    const QStringList names = kind == Kind::Minecraft ? QStringList{QStringLiteral("minecraft-launcher"), QStringLiteral("com.mojang.Minecraft")}
        : kind == Kind::Lunar ? QStringList{QStringLiteral("lunarclient"), QStringLiteral("lunar-client"), QStringLiteral("com.lunarclient.LunarClient")}
        : kind == Kind::Badlion ? QStringList{QStringLiteral("badlion-client"), QStringLiteral("badlionclient")} : QStringList();
    const QString home = PackPlaces::home().home;
    const QStringList roots{home + QStringLiteral("/.local/share"), QStringLiteral("/usr/share"), QStringLiteral("/usr/local/share"),
                            QStringLiteral("/var/lib/flatpak/exports/share"), home + QStringLiteral("/.local/share/flatpak/exports/share")};
    auto read = [](const QString& path) {
        QImageReader reader(path);
        const QSize size = reader.size();
        if (path.endsWith(QLatin1String(".svg")))
            reader.setScaledSize(QSize(kSize, kSize));
        return size.isValid() && size.width() <= 2048 ? reader.read() : QImage();
    };
    QStringList icons = names;
    for (const QString& root : roots)
        for (const QString& name : names) {
            QFile desktop(root + QStringLiteral("/applications/") + name + QStringLiteral(".desktop"));
            if (!desktop.open(QIODevice::ReadOnly) || desktop.size() > 256 * 1024)
                continue;
            for (const QByteArray& line : desktop.readAll().split('\n'))
                if (line.startsWith("Icon="))
                    icons.prepend(QString::fromUtf8(line.mid(5)).trimmed());
        }
    for (const QString& icon : icons) {
        if (icon.startsWith(QLatin1Char('/'))) {
            const QImage image = read(icon);
            if (!image.isNull())
                return image;
            continue;
        }
        for (const QString& root : roots) {
            for (const char* size : {"128x128", "256x256", "512x512", "96x96", "64x64", "scalable", "48x48"})
                for (const char* end : {".png", ".svg"}) {
                    const QImage image = read(root + QStringLiteral("/icons/hicolor/") + QLatin1String(size) + QStringLiteral("/apps/") + icon + QLatin1String(end));
                    if (!image.isNull())
                        return image;
                }
            const QImage image = read(root + QStringLiteral("/pixmaps/") + icon + QStringLiteral(".png"));
            if (!image.isNull())
                return image;
        }
    }
    return {};
}
#endif
}

QImage ProgramIcons::of(Kind kind) {
    QImage image;
    const PackPlaces::Home home = PackPlaces::home();
    if (home.test) {
        // A made-up home has made-up pictures.
        const char* name = kind == Kind::Minecraft ? "minecraft" : kind == Kind::Lunar ? "lunar" : kind == Kind::Badlion ? "badlion" : "other";
        image = QImage(home.home + QStringLiteral("/icons/") + QLatin1String(name) + QStringLiteral(".png"));
    } else {
#ifdef Q_OS_WIN
        const HRESULT com = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
#endif
        image = find(kind);
#ifdef Q_OS_WIN
        if (SUCCEEDED(com))
            CoUninitialize();
#endif
    }
    return image.width() < kSmallest || image.height() < kSmallest ? QImage() : image;
}
