//
// Small files out of a jar, such as the description of a mod. Reads the jar's index and the
// entries asked for only, with a limit on both, and checks their checksums.
//

#ifndef ATW_UTIL_JARENTRY_H
#define ATW_UTIL_JARENTRY_H

#include <QByteArray>
#include <QIODevice>
#include <QList>
#include <QString>

#include <functional>
#include <memory>

namespace JarEntry {
constexpr quint32 kMost = 1024 * 1024;

class Jar {
public:
    explicit Jar(const QString& path);
    // A jar inside a jar.
    explicit Jar(const QByteArray& bytes);

    // False when the file is no jar or its index is damaged.
    bool whole() const { return !index.isEmpty(); }
    QList<QByteArray> names() const;
    // Empty when there is no such entry, it is damaged or larger than most.
    QByteArray read(const QByteArray& name, quint32 most = kMost) const;

private:
    void open();
    // Stops when visit returns false.
    void each(const std::function<bool(const QByteArray& name, qsizetype at)>& visit) const;
    QByteArray bytes(qint64 at, qint64 size) const;

    std::unique_ptr<QIODevice> file;
    QByteArray index;
};

// Empty when the file is no jar, is damaged or has no such entry.
QByteArray read(const QString& jar, const QByteArray& name);
}

#endif // ATW_UTIL_JARENTRY_H
