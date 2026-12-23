#include "versionpanel.h"

#include <QAbstractButton>
#include <QCoreApplication>
#include <QEvent>
#include <QFocusEvent>
#include <QImageReader>
#include <QGridLayout>
#include <QLabel>
#include <QPainter>
#include <QPointer>
#include <QPushButton>
#include <QScrollArea>
#include <QScrollBar>
#include <QShortcut>
#include <QThreadPool>
#include <QVBoxLayout>
#include <QVariantAnimation>

#include "core/look/scenes.h"
#include "core/versions/gameversions.h"
#include "core/versions/versionstore.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/windowframe.h"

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

    virtual void setLook(const Look& now) {
        if (now.ready == look.ready && now.loading == look.loading && qFuzzyCompare(1 + now.progress, 1 + look.progress))
            return;
        look = now;
        update();
    }

protected:
    // Returns the face, moved while it is pressed. A picture covers it up to where the download is.
    QRectF paintFace(QPainter& painter, int height, int edge, const QImage& picture = {}, qreal shown = 0) {
        const qreal depth = isDown() ? 2 : 0;
        const QRectF face(0, depth, width(), height);
        // Under a picture that is still arriving the tile stays gray, also when it is picked.
        const bool arriving = look.loading && !picture.isNull();
        Surface surface = isChecked() && !arriving ? selectedTabSurface() : tabSurface();
        if (underMouse() && !isChecked()) {
            surface.top = mix(surface.top, Qt::white, 0.05);
            surface.bottom = mix(surface.bottom, Qt::white, 0.04);
            surface.glow.setAlphaF(0.16);
        }
        paintSurface(painter, face, surface, edge - depth);
        if (!picture.isNull()) {
            const qreal wide = qRound(face.width() * qBound<qreal>(0, shown, 1));
            painter.save();
            painter.setClipRect(QRectF(face.left(), face.top(), wide, face.height()));
            painter.setRenderHint(QPainter::SmoothPixmapTransform);
            WindowFrame::paintScene(painter, picture, face, 0, 0);
            // Dark on the left, where the words are, and in the accent color when picked.
            const QColor side = isChecked() ? tint(0x1B3468) : QColor(14, 15, 20);
            QLinearGradient dark(face.topLeft(), face.topRight());
            const int lift = underMouse() && !isChecked() ? 30 : 0;
            dark.setColorAt(0, QColor(side.red(), side.green(), side.blue(), 190 - lift));
            dark.setColorAt(qMin<qreal>(0.62, 190 / face.width()), QColor(side.red(), side.green(), side.blue(), 105 - lift));
            dark.setColorAt(1, QColor(side.red(), side.green(), side.blue(), 20));
            painter.fillRect(face, dark);
            painter.fillRect(QRectF(face.left(), face.top(), face.width(), 1), QColor(255, 255, 255, 50));
            painter.restore();
            if (wide > 0 && wide < face.width())
                painter.fillRect(QRectF(face.left() + wide - 2, face.top(), 2, face.height()), tint(0x9DBEFF));
            if (isChecked()) {
                painter.setPen(QPen(tint(0x76A5FF), 2));
                painter.setBrush(Qt::NoBrush);
                painter.drawRect(face.adjusted(1, 1, -1, -1));
            }
        } else if (look.loading) {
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
        // The store tells its progress in steps; the picture moves on smoothly.
        glide.setDuration(350);
        connect(&glide, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
            shown = value.toReal();
            update();
        });
    }

    void setLook(const Look& now) override {
        const bool went = now.loading || (now.ready && look.loading);
        const qreal to = now.loading ? now.progress : now.ready ? 1 : 0;
        VersionButton::setLook(now);
        if (qFuzzyCompare(1 + to, 1 + goal))
            return;
        goal = to;
        glide.stop();
        if (went && isVisible()) {
            glide.setStartValue(shown);
            glide.setEndValue(to);
            glide.start();
        } else {
            shown = to;
            update();
        }
    }

    // The picture of the version it stands for. Only a version that is here or on its way has one.
    void setScene(const QImage& image) {
        scene = image;
        update();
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
        const QRectF face = paintFace(painter, kTileFace, kTileEdge, look.ready || look.loading ? scene : QImage(), shown);
        const bool bright = look.ready || look.loading;
        painter.setOpacity(bright || isChecked() || underMouse() ? 1 : 0.75);
        painter.drawPixmap(face.topLeft() + QPointF(9, 2), bright || isChecked() ? full : gray);
        painter.setOpacity(1);
        const qreal left = face.left() + 68, right = face.right() - 12 - (bright ? 0 : 26);
        painter.setFont(AtwTheme::font(24));
        shadowed(painter, {left, face.top() + 26}, title, isChecked() || underMouse() || bright ? QColor(Color::ActiveText) : QColor(Color::Label));
        painter.setFont(AtwTheme::font(16));
        const QFontMetricsF metrics(painter.font());
        shadowed(painter, {left, face.top() + 44}, metrics.elidedText(name, Qt::ElideRight, right - left),
                 isChecked() ? mix(QColor(Color::ActiveText), tint(0x284780), 0.15) : QColor(bright ? 0xC4C6CE : 0x85858B));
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
    QImage scene;
    qreal shown = 0, goal = 0;
    QVariantAnimation glide;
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

void VersionPanel::showScene(VersionTile* tile, const QString& file) {
    if (tile->property("scene").toString() == file)
        return;
    tile->setProperty("scene", file);
    if (scenes.contains(file))
        return tile->setScene(scenes[file]);
    QPointer<VersionPanel> self(this);
    QPointer<VersionTile> target(tile);
    QThreadPool::globalInstance()->start([self, target, file]() {
        QImageReader reader(file);
        const QSize size = reader.size();
        if (size.isValid())
            reader.setScaledSize(size.scaled(1000, 1000, Qt::KeepAspectRatio));      // a JPEG is read much faster this way
        const QImage image = reader.read().convertToFormat(QImage::Format_RGB32);
        QMetaObject::invokeMethod(QCoreApplication::instance(), [self, target, file, image]() {
            if (!self)
                return;
            self->scenes[file] = image;
            if (target && target->property("scene").toString() == file)
                target->setScene(image);
        });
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
        QString shows = best(groups[i]);
        for (const QString& version : groups[i].versions) {
            const Look one = lookOf(*store, version);
            look.ready |= one.ready;
            if (one.loading) {
                look.loading = true;
                look.progress = one.progress;
                shows = version;
            }
        }
        look.ready &= !look.loading;
        tiles[i]->setLook(look);
        if (look.ready || look.loading)
            showScene(tiles[i], Scenes::file(shows, Scenes::Kind::Home));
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
