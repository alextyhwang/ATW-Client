//
// Accent presets and the live accent used by every launcher painter.
//

#ifndef ATW_GUI_ACCENT_H
#define ATW_GUI_ACCENT_H

#include <QColor>
#include <QIcon>
#include <QObject>
#include <QPixmap>
#include <QString>
#include <QVector>

class QFileSystemWatcher;

namespace AtwTheme {

struct AccentPreset {
    QString id;       // stored in config/theme.json
    QString name;     // shown to the player
    QRgb top;         // raised face gradient
    QRgb middle;
    QRgb bottom;
    QRgb edge;        // hard edge under the face
};

const QVector<AccentPreset>& accentPresets();
const AccentPreset& accent();
// Moves one of the Figma blues to the current accent. Blue returns it unchanged.
QColor tint(QRgb blue);
// Tints every blue in a stylesheet and picks the matching check mark.
QString tintStyleSheet(QString css);
// The boxed ATW app icon in the current accent.
QPixmap appTile();
QIcon appIcon();

class AccentController : public QObject {
    Q_OBJECT
public:
    static AccentController* instance();
    // Shows a preset without saving it.
    void preview(const QString& id);
    // Shows and saves a preset. False if it could not be saved.
    bool choose(const QString& id);
    // Follows changes the game makes to config/theme.json.
    void followFile();

signals:
    void changed();

private:
    explicit AccentController(QObject* parent = nullptr);
    void reload();
    QFileSystemWatcher* watcher = nullptr;
};

} // namespace AtwTheme

#endif // ATW_GUI_ACCENT_H
