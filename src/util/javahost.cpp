#include "javahost.h"

#include <QByteArray>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QVector>
#include <QtEndian>

#ifdef Q_OS_WIN
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>

namespace {
template<typename T> void put(QByteArray& to, T value) {
    value = qToLittleEndian(value);
    to.append(reinterpret_cast<const char*>(&value), sizeof(value));
}

QByteArray wide(const QString& text) {
    return QByteArray(reinterpret_cast<const char*>(text.utf16()), int(text.size() + 1) * 2);
}

void align(QByteArray& data) {
    while (data.size() % 4)
        data.append('\0');
}

// One node of a version resource: its length, the length and kind of its value, its name, the value, its children.
QByteArray node(const QString& key, const QByteArray& value, const QVector<QByteArray>& children, bool text) {
    QByteArray result;
    put<quint16>(result, 0);
    put<quint16>(result, quint16(text ? value.size() / 2 : value.size()));
    put<quint16>(result, text);
    result += wide(key);
    align(result);
    result += value;
    for (const QByteArray& child : children) {
        align(result);
        result += child;
    }
    qToLittleEndian(quint16(result.size()), result.data());
    return result;
}

QByteArray versionResource() {
    QVector<QByteArray> strings;
    for (const auto& pair : {qMakePair("CompanyName", "ATW Client"), qMakePair("FileDescription", "ATW Client"), qMakePair("ProductName", "ATW Client"),
                             qMakePair("InternalName", "ATW Client"), qMakePair("OriginalFilename", "ATW Client.exe"), qMakePair("FileVersion", "1.0.0.0"),
                             qMakePair("ProductVersion", "1.0.0.0"), qMakePair("Comments", "ATW Client game host; bundled OpenJDK 17 launcher")})
        strings << node(QString::fromLatin1(pair.first), wide(QString::fromLatin1(pair.second)), {}, true);
    QByteArray fixed, language;
    for (const quint32 value : {0xFEEF04BDu, 0x10000u, 0x10000u, 0u, 0x10000u, 0u, 0x3fu, 0u, 0x40004u, 1u, 0u, 0u, 0u})
        put(fixed, value);
    put<quint16>(language, 0x409);
    put<quint16>(language, 1200);
    return node(QStringLiteral("VS_VERSION_INFO"), fixed,
                {node(QStringLiteral("StringFileInfo"), {}, {node(QStringLiteral("040904B0"), {}, strings, false)}, false),
                 node(QStringLiteral("VarFileInfo"), {}, {node(QStringLiteral("Translation"), language, {}, false)}, false)}, false);
}
}

QString JavaHost::program(const QString& bin) {
    const QString ours = bin + QStringLiteral("/ATW Client.exe");
    return QFileInfo::exists(ours) ? ours : bin + QStringLiteral("/javaw.exe");
}

QString JavaHost::make(const QString& bin, const QString& icon) {
    const QString source = bin + QStringLiteral("/javaw.exe"), stage = bin + QStringLiteral("/.atw-game-host.tmp.exe"), target = bin + QStringLiteral("/ATW Client.exe");
    QFile picture(icon);
    if (!picture.open(QIODevice::ReadOnly))
        return QStringLiteral("The icon is missing: ") + icon;
    const QByteArray ico = picture.readAll();
    QFile::remove(stage);
    if (!QFile::copy(source, stage))
        return QStringLiteral("Java's program could not be copied: ") + source;
    const HANDLE file = BeginUpdateResourceW(reinterpret_cast<const wchar_t*>(QDir::toNativeSeparators(stage).utf16()), FALSE);
    bool good = file != nullptr;
    const auto update = [&](int kind, int name, QByteArray data) {
        good = good && UpdateResourceW(file, MAKEINTRESOURCEW(kind), MAKEINTRESOURCEW(name), 0x409, data.data(), DWORD(data.size()));
    };
    const auto number = [&ico](int at) { return qFromLittleEndian<quint16>(ico.constData() + at); };
    const int count = ico.size() >= 6 ? number(4) : 0;
    good = good && count > 0 && ico.size() >= 6 + count * 16;
    QByteArray group;
    put<quint16>(group, 0);
    put<quint16>(group, 1);
    put<quint16>(group, quint16(count));
    for (int i = 0; good && i < count; ++i) {
        const int at = 6 + i * 16;
        const quint32 size = qFromLittleEndian<quint32>(ico.constData() + at + 8), offset = qFromLittleEndian<quint32>(ico.constData() + at + 12);
        good = quint64(offset) + size <= quint64(ico.size());
        if (!good)
            break;
        update(3, 2000 + i, ico.mid(int(offset), int(size)));
        group += ico.mid(at, 12);
        put<quint16>(group, quint16(2000 + i));
    }
    update(14, 1, group);
    update(16, 1, versionResource());
    if (file)
        good = EndUpdateResourceW(file, !good) && good;
    if (good) {
        QFile::remove(target);
        good = QFile::rename(stage, target);
    }
    QFile::remove(stage);
    return good ? QString() : QStringLiteral("Our copy of Java's program could not be made in ") + bin;
}
#else
QString JavaHost::program(const QString& bin) {
    return bin + QStringLiteral("/java");
}

QString JavaHost::make(const QString&, const QString&) {
    return {};
}
#endif
