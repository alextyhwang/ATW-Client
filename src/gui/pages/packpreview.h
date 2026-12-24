//
// The pack chosen in the Packs tab, always above its list: what it changes on the left, as on the game's page
// (PackSide, PackLooks), and its name, version, purpose and own words beside it.
//

#ifndef ATW_PACKPREVIEW_H
#define ATW_PACKPREVIEW_H

#include <QHash>
#include <QPixmap>
#include <QWidget>

#include "core/packs/packbook.h"

class PackPreview : public QWidget {
    Q_OBJECT
public:
    explicit PackPreview(QWidget* parent = nullptr);

    // The pictures are read on another thread; until then the ones before stay.
    void present(const PackRow* row);
    // What it says, and whether its pictures are there.
    QString name() const { return any ? PackText::plain(shown.text) : QString(); }
    bool ready() const { return !picture.isNull() && known.contains(asked); }

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    PackRow shown;
    bool any = false;
    QString asked;              // the pack whose pictures are wanted: its path, size and time
    QPixmap picture;
    QHash<QString, QPixmap> known;
};

#endif // ATW_PACKPREVIEW_H
