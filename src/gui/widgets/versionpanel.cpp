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
#include <QResizeEvent>
#include <QScrollArea>
#include <QScrollBar>
#include <QShortcut>
#include <QThreadPool>
#include <QVBoxLayout>
#include <QVariantAnimation>

#include <algorithm>

#include "core/look/scenes.h"
#include "core/versions/gameversions.h"
#include "core/versions/versionstore.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/fetchbutton.h"
#include "gui/widgets/hover.h"
#include "gui/widgets/skeleton.h"
#include "gui/widgets/windowframe.h"
#include "launch/launchshow.h"

using namespace AtwTheme;

namespace {
constexpr int kTileFace = 52, kTileEdge = 4, kTileGap = 10, kIcon = 48;
constexpr int kRoom = 5, kRoomAbove = 2;     // around tiles and chips, to grow into under the pointer
constexpr int kChipFace = 26, kChipEdge = 3, kChipsInRow = 4, kChipGap = 10;
constexpr int kTileFetch = 34, kChipFetch = 34;      // how wide the part with the arrow is

struct Look {
    bool ready = false, loading = false;     // loading: also while it waits for another one
    bool waiting = false;
    qreal progress = 0;
};

Look lookOf(const VersionStore& store, const QString& version) {
    const VersionStore::State state = store.state(version);
    Look look;
    look.ready = state == VersionStore::State::Ready;
    look.waiting = state == VersionStore::State::Waiting;
    look.loading = look.waiting || state == VersionStore::State::Loading;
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
    // Its right end with the arrow, as wide as told, and as high as the button.
    VersionButton(int fetchWidth, QWidget* parent) : QAbstractButton(parent), fetch(new FetchButton(this)), fetchWidth(fetchWidth) {
        setAttribute(Qt::WA_Hover);
        setCheckable(true);
        setFocusPolicy(Qt::StrongFocus);
        setCursor(Qt::PointingHandCursor);
        entrance.setStartValue(0.0);
        entrance.setEndValue(1.0);
        connect(&entrance, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
            const qreal t = value.toReal() * entrance.duration();
            arrived = qBound<qreal>(0, (t - wait) / 190, 1);
            update();
        });
    }

    // Fades in after this many milliseconds.
    void arrive(int delay) {
        if (LaunchShow::reducedMotion())
            return;
        wait = delay;
        arrived = 0;
        entrance.stop();
        entrance.setDuration(delay + 200);
        entrance.start();
    }

    virtual void setLook(const Look& now) {
        if (now.ready == look.ready && now.loading == look.loading && now.waiting == look.waiting && qFuzzyCompare(1 + now.progress, 1 + look.progress))
            return;
        look = now;
        update();
    }

protected:
    // Returns the face, which sinks while it is pressed. A picture covers it up to where the download is.
    QRectF paintFace(QPainter& painter, int height, int edge, const QImage& picture = {}, qreal shown = 0, qreal there = 1) {
        const qreal depth = isDown() ? 2 : 0;
        const QRectF face(kRoom, kRoomAbove + depth, width() - 2 * kRoom, height);
        hover.grow(painter, face, kRoom);
        const bool covered = (look.ready || look.loading) && !picture.isNull();
        // Under a picture that is still arriving the tile stays gray, also when it is picked.
        paintSurface(painter, face, isChecked() && !(look.loading && covered) ? selectedTabSurface() : tabSurface(), edge - depth);
        if (covered) {
            const qreal wide = qRound(face.width() * qBound<qreal>(0, shown, 1));
            painter.save();
            painter.setClipRect(QRectF(face.left(), face.top(), wide, face.height()));
            painter.setRenderHint(QPainter::SmoothPixmapTransform);
            painter.setOpacity(there);
            WindowFrame::paintScene(painter, picture, face, 0, 0);
            // Dark on the left, where the words are, and in the accent color when picked.
            const QColor side = isChecked() ? tint(0x1B3468) : QColor(14, 15, 20);
            auto shade = [&side](int alpha) { return QColor(side.red(), side.green(), side.blue(), alpha); };
            QLinearGradient dark(face.topLeft(), face.topRight());
            dark.setColorAt(0, shade(190));
            dark.setColorAt(qMin<qreal>(0.62, 190 / face.width()), shade(105));
            dark.setColorAt(1, shade(20));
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

    // The room the arrow takes, 0 where there is none.
    int fetchRoom() const { return fetch->isHidden() ? 0 : fetchWidth; }
    void paintFetch(QPainter& painter, const QRectF& face, const QColor& color) {
        fetch->paint(painter, QRectF(face.right() - fetchWidth, face.top(), fetchWidth, face.height()), color, QColor(Color::ActiveText));
    }

    void resizeEvent(QResizeEvent* event) override {
        QAbstractButton::resizeEvent(event);
        fetch->setGeometry(width() - kRoom - fetchWidth, 0, fetchWidth + kRoom, height());
    }

    void focusInEvent(QFocusEvent* event) override {
        keyboardFocus = event->reason() == Qt::TabFocusReason || event->reason() == Qt::BacktabFocusReason;
        QAbstractButton::focusInEvent(event);
    }

    // Over what was painted, in the color of the card, until the button has arrived.
    void paintArrival(QPainter& painter) {
        if (arrived >= 1)
            return;
        QColor card(Color::Frame);
        card.setAlphaF(1 - arrived);
        painter.setOpacity(1);
        painter.resetTransform();
        painter.fillRect(rect(), card);
    }

public:
    FetchButton* const fetch;

protected:
    Look look;
    Hover hover{this};

private:
    const int fetchWidth;
    bool keyboardFocus = false;
    QVariantAnimation entrance;
    qreal arrived = 1;
    int wait = 0;
};

class VersionTile : public VersionButton {
public:
    VersionTile(const QString& title, const QString& name, const QString& picture, QWidget* parent)
        : VersionButton(kTileFetch, parent), title(title), name(name) {
        const QPixmap small(QStringLiteral(":/res/version-icons/%1.png").arg(picture));
        full = small.scaled(kIcon, kIcon);
        gray = dimmed(small).scaled(kIcon, kIcon);
        setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Fixed);
        setFixedHeight(2 * kRoomAbove + kTileFace + kTileEdge);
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

    // The picture of the version it stands for is being read, and here it is; empty when it cannot be.
    void expectScene() { soon.expect(true); }
    void setScene(const QImage& image) {
        const bool waited = soon.shows() || (scene.isNull() && isVisible());
        scene = image;
        soon.expect(false);
        there.set(waited ? 0 : 1);
        if (!soon.holds())
            there.to(1, Motion::kShort);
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
        const QRectF face = paintFace(painter, kTileFace, kTileEdge, scene, shown, there.now());
        if (soon.shows() && (look.ready || look.loading))
            Skeleton::light(painter, this, face);
        const bool here = look.ready || look.loading, bright = here || isChecked();
        painter.setOpacity(bright ? 1 : 0.75);
        painter.drawPixmap(face.topLeft() + QPointF(7, 2), bright ? full : gray);
        painter.setOpacity(1);
        const QColor lit(Color::ActiveText);
        const qreal left = face.left() + 62, right = face.right() - 4 - fetchRoom();
        painter.setFont(AtwTheme::font(kHeadSize, true));
        shadowed(painter, {left, face.top() + 25}, title, bright ? lit : QColor(Color::Label));
        painter.setFont(AtwTheme::font());
        const QFontMetricsF metrics(painter.font());
        shadowed(painter, {left, face.top() + 46}, wholeWords(look.waiting ? QStringLiteral("Waiting") : name, metrics, right - left),
                 isChecked() ? mix(lit, tint(0x284780), 0.15) : QColor(here ? 0xC4C6CE : 0x85858B));
        if (look.loading && !look.waiting) {
            const QString words = QString::number(int(look.progress * 100)) + QLatin1Char('%');
            shadowed(painter, {right - metrics.horizontalAdvance(words), face.top() + 23}, words, lit);
        }
        paintFetch(painter, face, bright ? lit : QColor(0x9A9AA2));
        paintArrival(painter);
    }

private:
    QString title, name;
    QPixmap full, gray;
    QImage scene;
    qreal shown = 0, goal = 0;
    Motion there{[this]() { update(); }};      // how far the picture has come in
    Skeleton soon{[this]() {
        if (!soon.shows())
            there.to(1, Motion::kShort);
        update();
    }};
    QVariantAnimation glide;
};

class VersionChip : public VersionButton {
public:
    VersionChip(const QString& version, QWidget* parent) : VersionButton(kChipFetch, parent) {
        setText(version);
        setAccessibleName(QStringLiteral("Minecraft ") + version);
        setToolTip(GameVersions::updateName(version));
        setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Fixed);
        setFixedHeight(2 * kRoomAbove + kChipFace + kChipEdge);
    }

protected:
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        const QRectF face = paintFace(painter, kChipFace, kChipEdge);
        painter.setFont(AtwTheme::font(kTextSize, true));
        const QFontMetricsF metrics(painter.font());
        shadowed(painter, {face.left() + qRound((face.width() - fetchRoom() - metrics.horizontalAdvance(text())) / 2), face.top() + 19}, text(),
                 QColor(isChecked() ? Color::ActiveText : look.ready || look.loading ? Color::Value : 0x8A8A90));
        paintFetch(painter, face, QColor(isChecked() || look.loading ? Color::ActiveText : 0x9A9AA2));
        paintArrival(painter);
    }
};

VersionPanel::VersionPanel(VersionStore* store, QWidget* parent) : QFrame(parent), store(store) {
    setObjectName(QStringLiteral("card"));
    QVBoxLayout* layout = new QVBoxLayout(this);
    layout->setContentsMargins(Metrics::CardPadding - kRoom, Metrics::CardPadding - kRoomAbove, Metrics::CardPadding - kRoom, Metrics::CardPadding - 4);
    layout->setSpacing(0);

    QStringList versions;
    for (const GameVersions::Version& version : GameVersions::all())
        versions << version.id;
    // Shown in the order they came out, so 1.8.9, the client's own version and as wide as two, is the first.
    groups = GameVersions::groups(versions);
    std::reverse(groups.begin(), groups.end());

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
    grid->setHorizontalSpacing(kTileGap - 2 * kRoom);
    grid->setVerticalSpacing(3);
    grid->setColumnStretch(0, 1);
    grid->setColumnStretch(1, 1);
    for (int i = 0; i < groups.size(); ++i) {
        const GameVersions::Group& group = groups[i];
        const bool classic = group.versions.contains(QLatin1String(GameVersions::kClassic));
        VersionTile* tile = classic ? new VersionTile(QLatin1String(GameVersions::kClassic), QStringLiteral("Made for PvP"), group.id, this)
                                    : new VersionTile(group.id, GameVersions::updateName(group.id), group.id, this);
        if (classic)
            grid->addWidget(tile, 0, 0, 1, 2);
        else
            grid->addWidget(tile, 1 + (i - 1) / 2, (i - 1) % 2);
        connect(tile, &QAbstractButton::clicked, this, [this, i]() { emit picked(best(groups[i])); });
        connect(tile->fetch, &QAbstractButton::clicked, this, [this, tile]() { tile->fetch->act(*this->store); });
        tiles << tile;
    }
    listLayout->addLayout(grid);
    listLayout->addSpacing(9);

    chipBox = new QWidget(this);
    chipGrid = new QGridLayout(chipBox);
    chipGrid->setContentsMargins(0, 0, 0, 0);
    chipGrid->setHorizontalSpacing(kChipGap - 2 * kRoom);
    chipGrid->setVerticalSpacing(2);
    for (int i = 0; i < kChipsInRow; ++i)
        chipGrid->setColumnStretch(i, 1);
    listLayout->addWidget(chipBox);
    listLayout->addStretch(1);
    layout->addSpacing(8);

    QHBoxLayout* footer = new QHBoxLayout();
    footer->setSpacing(8);
    footer->setContentsMargins(kRoom, 0, kRoom, 0);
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
    tile->expectScene();
    QPointer<VersionTile> target(tile);
    readScene(file, this, [this, target, file](const QImage& image) {
        scenes[file] = image;
        if (target && target->property("scene").toString() == file)
            target->setScene(image);
    });
}

void VersionPanel::readScene(const QString& file, QObject* receiver, std::function<void(const QImage&)> done) {
    QPointer<QObject> self(receiver);
    QThreadPool::globalInstance()->start([self, file, done]() {
        QImageReader reader(file);
        const QSize size = reader.size();
        if (size.isValid())
            reader.setScaledSize(size.scaled(1000, 1000, Qt::KeepAspectRatio));      // a JPEG is read much faster this way
        const QImage image = reader.read().convertToFormat(QImage::Format_RGB32);
        QMetaObject::invokeMethod(QCoreApplication::instance(), [self, done, image]() {
            if (self)
                done(image);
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
        int turn = 0;
        for (VersionTile* tile : tiles) {
            tile->arrive(16 * turn++);
            if (tile->isChecked())
                scroll->ensureWidgetVisible(tile);
        }
        for (VersionChip* chip : chips)
            chip->arrive(16 * turn);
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
            const QString version = group.versions[group.versions.size() - 1 - i];      // oldest first, like the tiles
            VersionChip* chip = new VersionChip(version, chipBox);
            chipGrid->addWidget(chip, i / kChipsInRow, i % kChipsInRow);
            connect(chip, &QAbstractButton::clicked, this, [this, version]() { emit picked(version); });
            connect(chip->fetch, &QAbstractButton::clicked, this, [this, chip]() { chip->fetch->act(*store); });
            chips << chip;
            chip->arrive(14 * i);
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
            // The one that runs comes before those that wait.
            if (one.loading && (!look.loading || look.waiting)) {
                look.loading = true;
                look.waiting = one.waiting;
                look.progress = one.progress;
                shows = version;
            }
        }
        look.ready &= !look.loading;
        tiles[i]->fetch->tell(*store, shows);
        tiles[i]->setLook(look);
        if (look.ready || look.loading)
            showScene(tiles[i], Scenes::file(shows, Scenes::Kind::Cover));
        if (i > 0)
            tiles[i]->setName(GameVersions::updateName(best(groups[i])));
        tiles[i]->setChecked(groups[i].id == GameVersions::groupOf(current));
    }
    for (VersionChip* chip : chips) {
        chip->fetch->tell(*store, chip->text());
        chip->setLook(lookOf(*store, chip->text()));
        chip->setChecked(chip->text() == current);
    }

    const Look look = lookOf(*store, current);
    const bool classic = current == QLatin1String(GameVersions::kClassic);
    const QString room = size(store->missingBytes(current));
    QString words;
    if (look.ready)
        words = sure && !classic ? QStringLiteral("Your worlds and settings stay.") : QString();
    else if (look.waiting)
        words = QStringLiteral("Waiting");
    else if (look.loading)
        words = QStringLiteral("%1 %2").arg(store->progress(current).words, QString::number(int(look.progress * 100)) + QLatin1Char('%'));
    else
        words = room.isEmpty() ? QStringLiteral("Not downloaded") : room + QStringLiteral(" to download");
    about->setText(words);
    action->setVisible(look.loading || (look.ready && !classic));
    action->setText(look.loading ? QStringLiteral("Cancel") : sure ? QStringLiteral("Really remove") : QStringLiteral("Remove"));
}
