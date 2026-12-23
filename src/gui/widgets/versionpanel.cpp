#include "versionpanel.h"

#include <QAbstractButton>
#include <QEvent>
#include <QFocusEvent>
#include <QGridLayout>
#include <QLabel>
#include <QPainter>
#include <QPushButton>
#include <QScrollArea>
#include <QScrollBar>
#include <QShortcut>
#include <QVBoxLayout>

#include "core/versions/gameversions.h"
#include "core/versions/versionstore.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"

using namespace AtwTheme;

namespace {
constexpr int kTileFace = 52, kTileEdge = 4, kTileGap = 7, kIcon = 48;
constexpr int kChipFace = 24, kChipEdge = 3, kChipsInRow = 6, kChipGap = 6;

struct Look {
    bool ready = false, loading = false;
    qreal progress = 0;
};

Look lookOf(const VersionStore& store, const QString& version) {
    const VersionStore::State state = store.state(version);
    Look look;
    look.ready = state == VersionStore::State::Ready;
    look.loading = state == VersionStore::State::Loading || state == VersionStore::State::Waiting;
    const VersionStore::Progress progress = store.progress(version);
    if (look.loading && progress.total > 0)
        look.progress = qBound<qreal>(0, qreal(progress.done) / qreal(progress.total), 1);
    return look;
}

QPixmap dimmed(const QPixmap& picture) {
    QImage image = picture.toImage().convertToFormat(QImage::Format_ARGB32);
    for (int y = 0; y < image.height(); ++y) {
        QRgb* line = reinterpret_cast<QRgb*>(image.scanLine(y));
        for (int x = 0; x < image.width(); ++x) {
            const int gray = qGray(line[x]);
            line[x] = qRgba((qRed(line[x]) + 2 * gray) / 4, (qGreen(line[x]) + 2 * gray) / 4, (qBlue(line[x]) + 2 * gray) / 4, qAlpha(line[x]));
        }
    }
    return QPixmap::fromImage(image);
}

// Arrow onto a tray, of 2 px squares.
void paintDownload(QPainter& painter, const QPointF& at, const QColor& color) {
    static const char* const rows[] = {"...##...", "...##...", ".######.", "..####..", "...##...", "#......#", "########"};
    for (int y = 0; y < 7; ++y)
        for (int x = 0; x < 8; ++x)
            if (rows[y][x] == '#')
                painter.fillRect(QRectF(at.x() + 2 * x, at.y() + 2 * y, 2, 2), color);
}

void shadowed(QPainter& painter, const QPointF& at, const QString& words, const QColor& color) {
    painter.setPen(QColor(0, 0, 0, 80));
    painter.drawText(at + QPointF(0, 2), words);
    painter.setPen(color);
    painter.drawText(at, words);
}
}

// What tiles and chips share: hover, focus and the raised face.
class VersionButton : public QAbstractButton {
public:
    explicit VersionButton(QWidget* parent) : QAbstractButton(parent) {
        setAttribute(Qt::WA_Hover);
        setCheckable(true);
        setFocusPolicy(Qt::StrongFocus);
        setCursor(Qt::PointingHandCursor);
    }

    void setLook(const Look& now) {
        if (now.ready == look.ready && now.loading == look.loading && qFuzzyCompare(1 + now.progress, 1 + look.progress))
            return;
        look = now;
        update();
    }

protected:
    // Returns the face, moved while it is pressed.
    QRectF paintFace(QPainter& painter, int height, int edge) {
        const qreal depth = isDown() ? 2 : 0;
        const QRectF face(0, depth, width(), height);
        Surface surface = isChecked() ? selectedTabSurface() : tabSurface();
        if (underMouse() && !isChecked()) {
            surface.top = mix(surface.top, Qt::white, 0.05);
            surface.bottom = mix(surface.bottom, Qt::white, 0.04);
            surface.glow.setAlphaF(0.16);
        }
        paintSurface(painter, face, surface, edge - depth);
        if (look.loading) {
            painter.fillRect(QRectF(face.left(), face.bottom() - 3, face.width(), 3), QColor(0, 0, 0, 80));
            painter.fillRect(QRectF(face.left(), face.bottom() - 3, qRound(face.width() * look.progress), 3), tint(0x76A5FF));
        }
        if (keyboardFocus && hasFocus()) {
            painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 150), 2));
            painter.setBrush(Qt::NoBrush);
            painter.drawRect(face.adjusted(3, 3, -3, -3));
        }
        return face;
    }

    void focusInEvent(QFocusEvent* event) override {
        keyboardFocus = event->reason() == Qt::TabFocusReason || event->reason() == Qt::BacktabFocusReason;
        QAbstractButton::focusInEvent(event);
    }

    Look look;

private:
    bool keyboardFocus = false;
};

class VersionTile : public VersionButton {
public:
    VersionTile(const QString& title, const QString& name, const QString& picture, QWidget* parent)
        : VersionButton(parent), title(title), name(name) {
        const QPixmap small(QStringLiteral(":/res/version-icons/%1.png").arg(picture));
        full = small.scaled(kIcon, kIcon);
        gray = dimmed(small).scaled(kIcon, kIcon);
        setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Fixed);
        setFixedHeight(kTileFace + kTileEdge);
        setName(name);
    }

    // The update a click would pick, which changes with the smaller version.
    void setName(const QString& now) {
        name = now;
        setAccessibleName(QStringLiteral("Minecraft %1, %2").arg(title, name));
        update();
    }

protected:
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        const QRectF face = paintFace(painter, kTileFace, kTileEdge);
        const bool bright = look.ready || look.loading;
        painter.setOpacity(bright || isChecked() || underMouse() ? 1 : 0.75);
        painter.drawPixmap(face.topLeft() + QPointF(9, 2), bright || isChecked() ? full : gray);
        painter.setOpacity(1);
        const qreal left = face.left() + 68, right = face.right() - 12 - (bright ? 0 : 26);
        painter.setFont(AtwTheme::font(24));
        shadowed(painter, {left, face.top() + 26}, title, isChecked() || underMouse() ? QColor(Color::ActiveText) : look.ready ? QColor(Color::Value) : QColor(Color::Label));
        painter.setFont(AtwTheme::font(16));
        const QFontMetricsF metrics(painter.font());
        shadowed(painter, {left, face.top() + 44}, metrics.elidedText(name, Qt::ElideRight, right - left),
                 isChecked() ? mix(QColor(Color::ActiveText), tint(0x284780), 0.3) : QColor(look.ready ? 0x9A9AA0 : 0x85858B));
        if (!bright)
            paintDownload(painter, {face.right() - 28, face.top() + 19}, isChecked() ? QColor(Color::ActiveText) : QColor(underMouse() ? Color::Value : 0x7A7A80));
        else if (look.loading) {
            const QString words = QString::number(int(look.progress * 100)) + QLatin1Char('%');
            shadowed(painter, {face.right() - 10 - metrics.horizontalAdvance(words), face.top() + 24}, words, QColor(Color::ActiveText));
        }
    }

private:
    QString title, name;
    QPixmap full, gray;
};

class VersionChip : public VersionButton {
public:
    VersionChip(const QString& version, QWidget* parent) : VersionButton(parent) {
        setText(version);
        setAccessibleName(QStringLiteral("Minecraft ") + version);
        setToolTip(GameVersions::updateName(version));
        setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Fixed);
        setFixedHeight(kChipFace + kChipEdge);
    }

protected:
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        const QRectF face = paintFace(painter, kChipFace, kChipEdge);
        painter.setFont(AtwTheme::font(16));
        const QFontMetricsF metrics(painter.font());
        shadowed(painter, {face.left() + qRound((face.width() - metrics.horizontalAdvance(text())) / 2), face.top() + 18}, text(),
                 isChecked() || underMouse() ? QColor(Color::ActiveText) : QColor(look.ready || look.loading ? Color::Value : 0x8A8A90));
    }
};

VersionPanel::VersionPanel(VersionStore* store, QWidget* parent) : QFrame(parent), store(store) {
    setObjectName(QStringLiteral("card"));
    QVBoxLayout* layout = new QVBoxLayout(this);
    layout->setContentsMargins(Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding - 4);
    layout->setSpacing(0);

    QStringList versions;
    for (const GameVersions::Version& version : GameVersions::all())
        versions << version.id;
    groups = GameVersions::groups(versions);
    // 1.8.9 is the client's own version: first, and as wide as two.
    for (int i = 0; i < groups.size(); ++i)
        if (groups[i].versions.contains(QLatin1String(GameVersions::kClassic)))
            groups.move(i, 0);

    // The tiles scroll where the window is too low for them; the footer always shows.
    QWidget* list = new QWidget();
    list->setObjectName(QStringLiteral("versionList"));
    QVBoxLayout* listLayout = new QVBoxLayout(list);
    listLayout->setContentsMargins(0, 0, 0, 0);
    listLayout->setSpacing(0);
    scroll = new QScrollArea(this);
    scroll->setObjectName(QStringLiteral("pageScroll"));
    scroll->setWidgetResizable(true);
    scroll->setFrameShape(QFrame::NoFrame);
    scroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    scroll->setWidget(list);
    layout->addWidget(scroll, 1);

    QGridLayout* grid = new QGridLayout();
    grid->setContentsMargins(0, 0, 0, 0);
    grid->setSpacing(kTileGap);
    grid->setColumnStretch(0, 1);
    grid->setColumnStretch(1, 1);
    for (int i = 0; i < groups.size(); ++i) {
        const GameVersions::Group& group = groups[i];
        const bool classic = i == 0;
        VersionTile* tile = classic ? new VersionTile(QLatin1String(GameVersions::kClassic), QStringLiteral("The original ATW Client, made for PvP"), group.id, this)
                                    : new VersionTile(group.id, GameVersions::updateName(group.id), group.id, this);
        if (classic)
            grid->addWidget(tile, 0, 0, 1, 2);
        else
            grid->addWidget(tile, 1 + (i - 1) / 2, (i - 1) % 2);
        connect(tile, &QAbstractButton::clicked, this, [this, i]() { emit picked(best(groups[i])); });
        tiles << tile;
    }
    listLayout->addLayout(grid);
    listLayout->addSpacing(12);

    chipBox = new QWidget(this);
    chipGrid = new QGridLayout(chipBox);
    chipGrid->setContentsMargins(0, 0, 0, 0);
    chipGrid->setSpacing(kChipGap);
    for (int i = 0; i < kChipsInRow; ++i)
        chipGrid->setColumnStretch(i, 1);
    listLayout->addWidget(chipBox);
    listLayout->addStretch(1);
    layout->addSpacing(8);

    QHBoxLayout* footer = new QHBoxLayout();
    footer->setSpacing(8);
    about = new QLabel(this);
    about->setObjectName(QStringLiteral("fieldValue"));
    action = new QPushButton(this);
    QPushButton* done = new QPushButton(QStringLiteral("Done"), this);
    done->setObjectName(QStringLiteral("primary"));
    done->setMinimumWidth(76);
    for (QPushButton* button : {action, done})
        button->setCursor(Qt::PointingHandCursor);
    footer->addWidget(about, 1);
    footer->addWidget(action);
    footer->addWidget(done);
    layout->addLayout(footer);

    connect(done, &QAbstractButton::clicked, this, &VersionPanel::closed);
    connect(new QShortcut(QKeySequence(Qt::Key_Escape), this, nullptr, nullptr, Qt::WidgetWithChildrenShortcut), &QShortcut::activated, this, &VersionPanel::closed);
    connect(action, &QAbstractButton::clicked, this, [this]() {
        if (this->store->state(current) != VersionStore::State::Ready) {
            this->store->cancel(current);
        } else if (sure) {
            sure = false;
            this->store->remove(current);
        } else {
            sure = true;
        }
        refresh();
    });
    connect(store, &VersionStore::changed, this, [this]() {
        if (isVisible())
            refresh();
    });
}

QString VersionPanel::size(qint64 bytes) {
    if (bytes <= 0)
        return {};
    const double mega = bytes / 1000. / 1000;
    return mega < 995 ? QStringLiteral("%1 MB").arg(qMax(1, qRound(mega))) : QStringLiteral("%1 GB").arg(mega / 1000, 0, 'f', 1);
}

void VersionPanel::setCurrent(const QString& version) {
    if (version == current)
        return;
    current = version;
    sure = false;
    chosen[GameVersions::groupOf(version)] = version;
    showChips();
    refresh();
}

void VersionPanel::showEvent(QShowEvent* event) {
    QFrame::showEvent(event);
    if (!event->spontaneous()) {
        sure = false;
        refresh();
        for (VersionTile* tile : tiles)
            if (tile->isChecked())
                scroll->ensureWidgetVisible(tile);
    }
}

QString VersionPanel::best(const GameVersions::Group& group) const {
    const QString last = chosen.value(group.id);
    if (group.versions.contains(current))
        return current;
    if (!last.isEmpty() && store->state(last) != VersionStore::State::Missing)
        return last;
    for (const QString& version : group.versions)
        if (store->state(version) == VersionStore::State::Ready)
            return version;
    return last.isEmpty() ? group.versions.first() : last;
}

void VersionPanel::showChips() {
    for (VersionChip* chip : chips) {
        chip->hide();
        chip->deleteLater();     // this may run inside its own click
    }
    chips.clear();
    for (const GameVersions::Group& group : groups) {
        if (group.id != GameVersions::groupOf(current) || group.versions.size() < 2)
            continue;
        for (int i = 0; i < group.versions.size(); ++i) {
            const QString version = group.versions[i];
            VersionChip* chip = new VersionChip(version, chipBox);
            chipGrid->addWidget(chip, i / kChipsInRow, i % kChipsInRow);
            connect(chip, &QAbstractButton::clicked, this, [this, version]() { emit picked(version); });
            chips << chip;
        }
    }
}

void VersionPanel::refresh() {
    for (int i = 0; i < groups.size(); ++i) {
        // A group is here when one of its versions is, and shows a download of any of them.
        Look look;
        for (const QString& version : groups[i].versions) {
            const Look one = lookOf(*store, version);
            look.ready |= one.ready;
            if (one.loading) {
                look.loading = true;
                look.progress = one.progress;
            }
        }
        look.ready &= !look.loading;
        tiles[i]->setLook(look);
        if (i > 0)
            tiles[i]->setName(GameVersions::updateName(best(groups[i])));
        tiles[i]->setChecked(groups[i].id == GameVersions::groupOf(current));
    }
    for (VersionChip* chip : chips) {
        chip->setLook(lookOf(*store, chip->text()));
        chip->setChecked(chip->text() == current);
    }

    const Look look = lookOf(*store, current);
    const bool classic = current == QLatin1String(GameVersions::kClassic);
    const QString room = size(store->missingBytes(current));
    QString words;
    if (classic)
        words = QStringLiteral("Comes with ATW Client");
    else if (sure && look.ready)
        words = QStringLiteral("Your worlds and settings stay.");
    else if (look.ready)
        words = QStringLiteral("Ready to play");
    else if (look.loading)
        words = QStringLiteral("%1 %2").arg(store->progress(current).words, QString::number(int(look.progress * 100)) + QLatin1Char('%'));
    else
        words = QStringLiteral("LAUNCH downloads it first") + (room.isEmpty() ? QString() : QStringLiteral(" (%1)").arg(room));
    about->setText(words);
    action->setVisible(look.loading || (look.ready && !classic));
    action->setText(look.loading ? QStringLiteral("Cancel") : sure ? QStringLiteral("Really remove") : QStringLiteral("Remove"));
}
