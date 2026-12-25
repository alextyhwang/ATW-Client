#include "updatescene.h"

#include <QAbstractButton>
#include <QFocusEvent>
#include <QFontMetricsF>
#include <QKeyEvent>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QPushButton>
#include <QRadialGradient>

#include <algorithm>
#include <cmath>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/customtitlebar.h"
#include "gui/widgets/hover.h"
#include "gui/widgets/setupdialog.h"
#include "gui/widgets/windowframe.h"
#include "util/macdesktop.h"
#include "util/uisounds.h"

using namespace AtwTheme;

namespace {
// Seconds.
constexpr double kSpread = 0.62, kNumberComes = 0.30, kBreaks = 0.95;       // after open()
constexpr double kLoose = 0.85, kGathers = 0.75;                            // after the number broke
constexpr double kFlies = 0.52, kBuildsIn = 1.5;                            // one square, and all of them at the fastest
constexpr double kWave = 0.85, kStays = 1.15, kFolds = 0.52, kUnfolds = 0.6;
constexpr double kStill = 0.16;                                             // the new launcher's first picture is the old one's last
constexpr double kLine = 0.13, kLineComes = 0.42;
constexpr double kPi = 3.14159265358979;

double clamp(double v, double low = 0, double high = 1) { return std::max(low, std::min(high, v)); }
double mixed(double a, double b, double t) { return a + (b - a) * t; }
QPointF mixed(const QPointF& a, const QPointF& b, double t) { return a + (b - a) * t; }
double lands(double x) { return LaunchShow::easeOut(clamp(x)); }
// A little later for each of many.
double inTurn(double order, double at) { return lands((at - 0.38 * order) / 0.62); }
double travels(double x) { return Motion::easeInOut(clamp(x)); }

// The same for the same square, so nothing has to be remembered between two pictures.
double noise(int i, int which) {
    const double wave = std::sin(12.9898 + i * 78.233 + which * 37.719) * 43758.5453;
    return wave - std::floor(wave);
}

// Where the light is in the window at this part of its time.
double waveFront(double part) { return mixed(-0.15, 1.15, Motion::easeInOut(part) * 0.5 + part * 0.5); }

double bell(double x, double width) { return std::exp(-(x * x) / (width * width)); }

// The button of the last page, raised like LAUNCH.
class PlayButton : public QAbstractButton {
public:
    explicit PlayButton(QWidget* parent) : QAbstractButton(parent), hover(new Hover(this)), comes([this]() { update(); }) {
        setObjectName(QStringLiteral("updatePlay"));
        setText(QStringLiteral("Play"));
        setAttribute(Qt::WA_Hover);
        setCursor(Qt::PointingHandCursor);
        hide();
    }
    void come() {
        show();
        comes.set(0);
        comes.to(1, 260);
    }

protected:
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        const double here = comes.now();
        painter.setOpacity(here);
        painter.translate(0, 14 * (1 - here));
        const QRectF whole = QRectF(rect()).adjusted(8, 4, -8, -4);
        hover->grow(painter, whole, 7);
        const double edge = 6, sink = isDown() ? 4 : 0;
        const QRectF face(whole.left(), whole.top() + sink, whole.width(), whole.height() - edge);
        paintSurface(painter, face, launchSurface(), edge - sink);
        painter.setFont(AtwTheme::font(height() < 60 ? 16 : 24));
        for (int pass = 0; pass < 2; ++pass) {
            painter.setPen(pass ? QColor(Color::ActiveText) : QColor(0x32, 0x32, 0x3A));
            painter.drawText(face.translated(0, pass ? 1 : 4), Qt::AlignCenter, text());
        }
        if (hasFocus() && byKeyboard) {
            painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 150), 2));
            painter.setBrush(Qt::NoBrush);
            painter.drawRect(face.adjusted(4, 4, -4, -4));
        }
    }

    void focusInEvent(QFocusEvent* event) override {
        byKeyboard = event->reason() == Qt::TabFocusReason || event->reason() == Qt::BacktabFocusReason;
        QAbstractButton::focusInEvent(event);
    }

private:
    Hover* const hover;
    Motion comes;
    bool byKeyboard = false;
};
}

UpdateScene::UpdateScene(const UpdateNews& news, const QImage& picture, QWidget* window)
    : QWidget(window), news(news), picture(picture), clock([this]() { tick(); }), calm(Motion::reduced()) {
    setObjectName(QStringLiteral("updateScene"));
    setAttribute(Qt::WA_NoSystemBackground);
    setFocusPolicy(Qt::StrongFocus);
    tryAgain = SetupDialog::button(QStringLiteral("Try again"), true);
    later = SetupDialog::button(QStringLiteral("Not now"), false);
    later->setObjectName(QStringLiteral("quiet"));
    for (QPushButton* each : {tryAgain, later}) {
        each->setParent(this);
        each->setFixedHeight(42);
        each->hide();
    }
    start = new PlayButton(this);
    connect(tryAgain, &QAbstractButton::clicked, this, [this]() {
        for (Bit& bit : bits) {
            bit.flies = -1;
            bit.heard = false;
        }
        released = wanted = landed = 0;
        failedAt = -1;
        tryAgain->hide();
        later->hide();
        this->news.step = UpdateNews::Step::Checking;
        this->news.done = 0;
        begin(Mood::Building);
        broke = now();
        emit again();
    });
    connect(later, &QAbstractButton::clicked, this, &UpdateScene::notNow);
    connect(start, &QAbstractButton::clicked, this, &UpdateScene::play);
    setGeometry(window->rect());
}

double UpdateScene::k() const {
    const QRectF visible = area();
    return clamp(std::min(visible.width() / 572, visible.height() / 749), 0.5, 1.5);
}

QRectF UpdateScene::area() const {
    const int m = WindowFrame::shadowMargin();
    return QRectF(rect().adjusted(m, m, -m, -m));
}

QPointF UpdateScene::heart() const {
    const QRectF visible = area();
    return {visible.center().x(), visible.top() + visible.height() * (arrives ? 0.355 : 0.455)};
}

QRectF UpdateScene::card() const {
    const double size = std::round(156 * k());
    QRectF place(0, 0, size, size);
    place.moveCenter(area().center());
    return QRectF(std::round(place.x()), std::round(place.y()), size, size);
}

// ---- What happens when ----

void UpdateScene::begin(Mood next) {
    mood = next;
    started = now();
    // Runs for a day at most; nobody looks that long.
    if (!calm && !clock.moving())
        clock.to(clock.now() + 86400, 86400 * 1000, Motion::Curve::Linear);
    update();
}

void UpdateScene::open(const QPixmap& before, const QRect& from) {
    under = before;
    source = QRectF(from).center();
    lay();
    show();
    raise();
    setFocus();
    UiSounds::play(UiSounds::Cue::Grow);
    begin(calm ? Mood::Building : Mood::Opening);
    broke = calm ? 0 : started + kBreaks;
    if (calm)
        emit unfolded();
}

void UpdateScene::arrive(const QPixmap& behind) {
    arrives = true;
    under = behind;
    lay();
    released = count;
    show();
    raise();
    setFocus();
    begin(calm ? Mood::News : Mood::Folded);
    if (calm)
        showButtons();
}

void UpdateScene::unfold() {
    begin(calm ? Mood::Building : Mood::Unfolding);
}

void UpdateScene::leave(const QPixmap& behind) {
    under = behind;
    source = area().center();
    lay();
    for (QWidget* each : {static_cast<QWidget*>(tryAgain), static_cast<QWidget*>(later), static_cast<QWidget*>(start)})
        each->hide();
    setAttribute(Qt::WA_TransparentForMouseEvents);
    begin(Mood::Leaving);
    if (calm)
        emit left();
}

void UpdateScene::tell(const UpdateNews& next, bool plays) {
    using Step = UpdateNews::Step;
    const Step before = news.step;
    news = next;
    playing = plays;
    // What a download takes of the whole, when there is one.
    if (next.step == Step::Getting)
        had = 0.8;
    const double rest = 1 - had;
    double to = 0;
    switch (next.step) {
    case Step::Getting: to = had * next.done; break;
    case Step::Checking: to = had + rest * 0.6 * next.done; break;
    case Step::Swapping: to = had + rest * (0.6 + 0.38 * next.done); break;
    case Step::Done: to = 1; break;
    default: to = wanted; break;
    }
    if (next.step != Step::Failed)
        wanted = std::max(wanted, to);
    if (next.step == Step::Failed && before != Step::Failed) {
        had = 0;
        if (mood == Mood::Unfolding)
            failedAt = now() + kUnfolds;
        else {
            begin(Mood::Back);
            failedAt = now();
        }
    }
    const QString says = next.step == Step::Failed ? next.problem : next.step == Step::Waiting ? (plays ? QStringLiteral("Close Minecraft to update") : QStringLiteral("Just a moment")) : QString();
    setProperty("says", says);
    setAccessibleName(says.isEmpty() ? QStringLiteral("Updating to ") + next.version : says);
    showButtons();
    if (calm) {
        released = std::floor(wanted * count);
        for (int i = 0; i < bits.size(); ++i)
            bits[i].flies = bits[i].has && i < released && next.step != Step::Failed ? 0 : -1;
        if (next.step == Step::Done && mood == Mood::Building) {
            mood = Mood::Folded;
            QMetaObject::invokeMethod(this, &UpdateScene::folded, Qt::QueuedConnection);
        }
    }
    update();
}

void UpdateScene::tick() {
    const double t = now(), passed = clamp(t - last, 0, 0.1);
    last = t;
    const double here = since();
#ifdef Q_OS_MACOS
    if (mood == Mood::Folding || mood == Mood::Unfolding || (mood == Mood::Folded && here < 0.1))
        MacDesktop::renewShadow(window());
#endif
    switch (mood) {
    case Mood::Opening:
        if (here >= kSpread) {
            begin(Mood::Building);
            emit unfolded();
        }
        break;
    case Mood::Building: {
        if (broke < 0 || t < broke + kGathers)
            break;
        released = std::min(released + passed * count / kBuildsIn, wanted * count);
        double side = 0;
        int fresh = 0;
        landed = 0;
        for (int i = 0; i < count; ++i) {
            Bit& bit = bits[i];
            if (bit.flies < 0 && i < int(released + 1e-6))
                bit.flies = t;
            if (bit.flies < 0 || t < bit.flies + kFlies)
                continue;
            ++landed;
            if (!bit.heard) {
                bit.heard = true;
                side += (bit.to.x() - heart().x()) / (area().width() / 3);
                ++fresh;
            }
        }
        if (fresh && t - noted > 0.17) {
            noted = t;
            UiSounds::playSquare(float(clamp(side / fresh, -1, 1)));
        }
        if (landed == count && news.step == UpdateNews::Step::Done) {
            begin(Mood::Whole);
            waveAt = t + 0.12;
            UiSounds::play(UiSounds::Cue::Ready);
        }
        break;
    }
    case Mood::Whole:
        if (here >= kStays)
            begin(Mood::Folding);
        break;
    case Mood::Folding:
        if (here >= kFolds) {
            begin(Mood::Folded);
            emit folded();
        }
        break;
    case Mood::Folded:
        if (arrives && here >= kStill)
            begin(Mood::Unfolding);
        break;
    case Mood::Unfolding:
        if (here < kUnfolds)
            break;
        if (arrives) {
            begin(Mood::News);
            waveAt = t + 0.45;
            UiSounds::play(UiSounds::Cue::Letters);
        } else {
            begin(Mood::Back);
            failedAt = t;
        }
        break;
    case Mood::News:
    case Mood::Back:
        showButtons();
        // Nothing moves for somebody who is not looking any more.
        if (here > 40)
            clock.set(clock.now());
        break;
    case Mood::Leaving:
        if (here >= kSpread) {
            clock.set(clock.now());
            hide();
            emit left();
            return;
        }
        break;
    }
    update();
}

void UpdateScene::advance(double seconds) {
    clock.set(clock.now() + seconds);
}

void UpdateScene::showButtons() {
    using Step = UpdateNews::Step;
    const bool failed = news.step == Step::Failed && (mood == Mood::Back || calm), stopped = failed && (calm || now() > failedAt + 0.5);
    const bool talks = mood == Mood::News && (calm || since() > 0.35 + kLine * news.news.size());
    if (stopped && !tryAgain->isVisible()) {
        tryAgain->show();
        tryAgain->setFocus();
    }
    if (talks && !start->isVisible()) {
        static_cast<PlayButton*>(start)->come();
        start->setFocus(Qt::OtherFocusReason);
    }
    const bool leaves = stopped || talks || (news.step == Step::Waiting && mood == Mood::Building);
    if (leaves != later->isVisible())
        later->setVisible(leaves);
    if (leaves)
        placeButtons();
}

void UpdateScene::placeButtons() {
    const QRectF visible = area();
    const double x = visible.center().x();
    const int wide = std::max(later->sizeHint().width(), 116);
    if (mood == Mood::News) {
        // A low window on a small screen has less room for them.
        const double part = clamp(k() / 0.74);
        later->setFixedHeight(int(42 * std::max(0.7, part)));
        start->setGeometry(QRect(int(x) - 131, int(visible.top() + visible.height() * 0.775), 262, int(70 * std::max(0.64, part))));
        later->setGeometry(QRect(int(x) - wide / 2, start->geometry().bottom() + int(8 * part), wide, later->height()));
        return;
    }
    const int y = int(visible.top() + visible.height() * 0.775), both = 150 + 12 + wide;
    tryAgain->setGeometry(QRect(int(x) - both / 2, y, 150, 42));
    later->setGeometry(tryAgain->isVisible() ? QRect(int(x) - both / 2 + 162, y, wide, 42) : QRect(int(x) - wide / 2, y, wide, 42));
}

// ---- Pictures that are made once for a size of the window ----

void UpdateScene::lay() {
    const double dpr = devicePixelRatioF();
    const QRectF visible = area();
    paintBackdrop();

    // The number, both of them in whole pixels of the screen.
    const auto wide = [](const QString& number) { return LaunchShow::across(number.toLatin1().constData(), 1, 4 / 3.f, 0); };
    const double most = std::max(wide(news.old), wide(news.version));
    cell = std::max(2., std::floor(std::min(14 * k(), visible.width() * 0.76 / most) * dpr)) / dpr;
    const auto squares = [&](const QString& number) {
        const double x = std::round((heart().x() - wide(number) * cell / 2) * dpr) / dpr, y = std::round((heart().y() - 5 * cell) * dpr) / dpr;
        return LaunchShow::lay(number.toLatin1().constData(), float(x), float(y), float(cell), float(std::round(cell * 4 / 3 * dpr) / dpr), 0);
    };
    const QVector<LaunchShow::Block> old = squares(news.old), fresh = squares(news.version);
    const QVector<Bit> before = bits;
    bits.clear();
    count = int(fresh.size());
    const double left = heart().x() - most * cell / 2, across = most * cell;
    for (int i = 0; i < count; ++i) {
        Bit bit;
        bit.to = {fresh[i].x, fresh[i].y};
        bit.has = true;
        bit.topTo = fresh[i].top;
        bit.row = fresh[i].row;
        // From the bottom up, and from the left, like something that is built.
        bit.order = 0.6 * (fresh[i].x - left) / across + 0.3 * (1 - fresh[i].row / 9.) + 0.16 * noise(i, 9);
        bits << bit;
    }
    std::sort(bits.begin(), bits.end(), [](const Bit& a, const Bit& b) { return a.order < b.order; });
    for (int i = 0; i < std::max<int>(count, int(old.size())); ++i) {
        if (i >= bits.size())
            bits << Bit();
        Bit& bit = bits[i];
        if (!old.isEmpty()) {
            // Spread over all of the old number, whatever their count.
            const LaunchShow::Block& from = old[count >= old.size() ? int(qint64(i) * old.size() / count) : i];
            bit.had = true;
            bit.from = {from.x, from.y};
            bit.topFrom = from.top;
            bit.rowFrom = from.row;
        }
        bit.a = noise(i, 1);
        bit.b = noise(i, 2);
        bit.c = noise(i, 3);
        if (i < before.size()) {        // another size of the same window
            bit.flies = before[i].flies;
            bit.heard = before[i].heard;
        }
    }

    mark = LaunchShow::wordmark(LaunchShow::markFor(float(300 * k() * dpr)), 1, float(0.8 * k() * dpr), markMargin);
    shine = mark;
    for (int y = 0; y < shine.height(); ++y) {
        QRgb* line = reinterpret_cast<QRgb*>(shine.scanLine(y));
        for (int x = 0; x < shine.width(); ++x)
            line[x] = qAlpha(line[x]) == 255 && qGray(line[x]) > 92 ? qRgba(255, 255, 255, 255) : 0;
    }
    logo = appTile().scaled(QSize(1, 1) * qRound(92 * k() * dpr), Qt::KeepAspectRatio, Qt::SmoothTransformation);

    // Light behind the number, and around the logo.
    const auto glow = [dpr](double size, const QColor& color, double strength) {
        QImage image(QSize(1, 1) * qRound(size * dpr), QImage::Format_ARGB32_Premultiplied);
        image.fill(Qt::transparent);
        QPainter painter(&image);
        QRadialGradient round(image.width() / 2., image.height() / 2., image.width() / 2.);
        for (int i = 0; i <= 10; ++i) {
            QColor at = color;
            const double r = i / 10.;
            at.setAlphaF(float(clamp(strength * (std::exp(-r * r * 4.2) - std::exp(-4.2) * r))));
            round.setColorAt(r, at);
        }
        painter.fillRect(image.rect(), round);
        painter.end();
        return QPixmap::fromImage(image);
    };
    light = glow(560 * k(), QColor(accent().top), 0.62);
    halo = glow(std::min(double(width()), 380 * k()), QColor(accent().top), 0.9);
}

void UpdateScene::paintBackdrop() {
    const double dpr = devicePixelRatioF();
    const QRectF visible = area();
    const QSize size = (visible.size() * dpr).toSize();
    QImage ground(size, QImage::Format_RGB32);
    ground.fill(QColor(0x1A, 0x1B, 0x24));
    {
        QPainter painter(&ground);
        if (!picture.isNull()) {
            const int wide = qMin(picture.width(), qMax(size.width(), size.height() * picture.width() / picture.height()));
            WindowFrame::paintScene(painter, picture.scaledToWidth(wide, Qt::SmoothTransformation), QRectF(QPointF(), QSizeF(size)), 0, 0);
        }
        painter.fillRect(ground.rect(), QColor(13, 14, 22, 142));
        QLinearGradient down(0, 0, 0, size.height());
        down.setColorAt(0, QColor(10, 11, 18, 120));
        down.setColorAt(0.3, QColor(10, 11, 18, 10));
        down.setColorAt(0.62, QColor(10, 11, 18, 40));
        down.setColorAt(1, QColor(10, 11, 18, 170));
        painter.fillRect(ground.rect(), down);
    }
    flat = QPixmap::fromImage(ground);

    // Over the launcher's own window, whose shadow and round corners stay.
    if (under.isNull()) {
        under = QPixmap(this->size() * dpr);
        under.fill(Qt::transparent);
        under.setDevicePixelRatio(dpr);
    }
    QImage all = under.toImage().convertToFormat(QImage::Format_ARGB32_Premultiplied), edge = all;
    all.setDevicePixelRatio(dpr);
    edge.setDevicePixelRatio(dpr);
    QPainterPath shape;
    shape.addRoundedRect(visible, 10, 10);
    {
        QPainter painter(&edge);
        painter.setRenderHint(QPainter::Antialiasing);
        painter.setCompositionMode(QPainter::CompositionMode_DestinationOut);
        painter.fillPath(shape, Qt::black);
    }
    {
        QPainter painter(&all);
        painter.setRenderHint(QPainter::Antialiasing);
        QBrush brush(ground);
        QTransform fit;
        fit.translate(visible.x(), visible.y());
        fit.scale(1 / dpr, 1 / dpr);
        brush.setTransform(fit);
        painter.fillPath(shape, brush);
    }
    rim = QPixmap::fromImage(edge);
    backdrop = QPixmap::fromImage(all);
}

// ---- Drawing ----

double UpdateScene::wave(double x) const {
    if (waveAt < 0 || calm)
        return 0;
    const double part = (now() - waveAt) / kWave;
    return part < 0 || part > 1 ? 0 : bell(x - waveFront(part), 0.075);
}

// A tilted ring around the place of the number.
QPointF UpdateScene::around(const Bit& bit, double* depth) const {
    const double t = std::max(0., now() - std::max(broke, 0.)), size = k();
    const double angle = 2 * kPi * bit.a + t * (0.55 + 0.4 * bit.c), reach = 0.78 + 0.36 * bit.b;
    *depth = std::sin(angle);
    const double lean = 0.16 * std::cos(angle);
    return heart() + QPointF(std::cos(angle) * 222 * reach * size, (std::sin(angle) * 62 * reach + lean * 180 + (bit.c - 0.5) * 74 + 5 * std::sin(t * 1.3 + 6 * bit.b)) * size);
}

UpdateScene::Placed UpdateScene::place(const Bit& bit) const {
    const double t = now();
    // The new launcher: they come out of the logo's place.
    if (arrives) {
        const double at = mood == Mood::Unfolding ? since() - 0.12 : mood == Mood::Folded ? 0 : mood == Mood::Leaving ? 60 : since() + kUnfolds - 0.12;
        const double part = calm ? 1 : inTurn(bit.order, at);
        return {mixed(area().center(), bit.to, part), cell, clamp(part * 3), 1, part > 0.97 ? 0.8 * (1 - clamp((at - 0.45 - 0.38 * bit.order) / 0.35)) : 0.8 * part, clamp((part - 0.85) / 0.15), 1, bit.row, bit.topTo};
    }
    const QPointF home = bit.from;
    const double across = clamp((home.x() - area().left()) / area().width());
    const double loose = broke < 0 ? 0 : lands((t - broke - 0.30 * across - 0.14 * bit.a) / kLoose);
    double depth = 1;
    const QPointF cloud = around(bit, &depth);
    const double small = 0.66 + 0.22 * depth, dim = 0.62 + 0.34 * depth;
    Placed now{mixed(home, cloud, loose), mixed(cell, cell * small, loose), mixed(1, dim, loose), loose * (0.25 + 0.75 * bit.c), 0, 1 - clamp(loose * 5), loose > 0.02 ? depth : 0.5, bit.rowFrom, bit.topFrom};
    // At the moment it breaks, a flash runs along the old number.
    now.lit = broke < 0 ? 0 : 0.9 * bell((t - broke - 0.30 * across) / 0.11, 1);
    if (!bit.has)
        now.solid *= 1 - clamp((released / std::max(1, count)) * 1.6);
    if (bit.flies >= 0) {
        const double part = travels((t - bit.flies) / kFlies);
        const QPointF arc(0, -(24 + 40 * bit.b) * k() * std::sin(kPi * part));
        now = {mixed(now.at, bit.to, part) + arc, mixed(now.size, cell, part), mixed(now.solid, 1, part), mixed(now.tint, 1, part), part >= 1 ? std::exp(-(t - bit.flies - kFlies) / 0.17) : 0.35 * part,
               clamp((part - 0.8) / 0.2), part >= 1 ? 0.2 : 1, bit.row, bit.topTo};
    }
    if (failedAt >= 0) {
        const double part = travels((t - failedAt - 0.25 * bit.a) / 0.62);
        now = {mixed(now.at, home, part), mixed(now.size, cell, part), mixed(now.solid, bit.had ? 1 : 0, part), now.tint * (1 - part), now.lit * (1 - part), std::max(now.set * (1 - part), clamp((part - 0.85) / 0.15)), 1,
               bit.rowFrom, bit.topFrom};
    }
    return now;
}

void UpdateScene::paintNumber(QPainter& painter) {
    const double edge = std::max(1., std::round(cell * 0.32 * devicePixelRatioF()) / devicePixelRatioF()), line = std::max(1., std::round(cell / 7));
    // Where the new number is going to be.
    if (!arrives && broke >= 0 && failedAt < 0) {
        painter.setOpacity(veil * lands((now() - broke - 0.35) / 0.5) * 0.42);
        for (int i = 0; i < count; ++i)
            if (bits[i].flies < 0 || now() < bits[i].flies + kFlies)
                painter.fillRect(QRectF(bits[i].to, QSizeF(cell, cell)), QColor(6, 7, 12));
    }
    QVector<Placed> all;
    all.reserve(bits.size());
    for (const Bit& bit : bits) {
        if (calm && !arrives && (failedAt >= 0 ? !bit.had : bit.flies < 0))
            continue;
        if ((failedAt >= 0 && !bit.had) || (arrives && !bit.has))
            continue;
        const Placed each = place(bit);
        if (each.solid > 0.01)
            all << each;
    }
    if (calm && failedAt < 0 && !arrives && released < 1)
        for (const Bit& bit : bits)     // the old number until something of the new one is there
            all << Placed{bit.from, cell, 1, 0, 0, 1, 1, bit.rowFrom, bit.topFrom};
    std::stable_sort(all.begin(), all.end(), [](const Placed& a, const Placed& b) { return a.depth < b.depth; });
    const auto square = [](const Placed& p, double grow, double below) { return QRectF(p.at.x() - grow, p.at.y() - grow, p.size + 2 * grow, p.size + 2 * grow + below); };
    // Those that stand have one outline and one edge together, as the title has.
    painter.setOpacity(veil);
    for (const Placed& p : all)
        if (p.set > 0.99)
            painter.fillRect(square(p, line, edge), QColor(0x12, 0x13, 0x1A));
    for (const Placed& p : all) {
        const LaunchShow::Inks white = LaunchShow::ink(false, (p.row + 0.5) / LaunchShow::kRows), color = LaunchShow::ink(true, (p.row + 0.5) / LaunchShow::kRows);
        painter.setOpacity(veil * p.solid);
        painter.fillRect(QRectF(p.at.x(), p.at.y() + p.size, p.size, mixed(p.size * 0.22, edge, p.set)), mix(white.edge, color.edge, p.tint));
    }
    for (const Placed& p : all) {
        const LaunchShow::Inks white = LaunchShow::ink(false, (p.row + 0.5) / LaunchShow::kRows), color = LaunchShow::ink(true, (p.row + 0.5) / LaunchShow::kRows);
        const double lit = clamp(p.lit + wave(clamp((p.at.x() - area().left()) / area().width())) * 0.95);
        QColor face = mix(mix(white.face, color.face, p.tint), Qt::white, lit);
        painter.setOpacity(veil * p.solid);
        painter.fillRect(square(p, 0, 0), face);
        if (p.top && p.set > 0) {
            painter.setOpacity(veil * p.solid * p.set);
            painter.fillRect(QRectF(p.at.x(), p.at.y(), p.size, line), mix(mix(white.lit, color.lit, p.tint), Qt::white, lit));
        }
    }
    // A square that arrives lights up the ones around it.
    for (const Placed& p : all)
        if (p.set > 0.99 && p.lit > 0.08) {
            painter.setOpacity(veil * p.lit * 0.30);
            painter.fillRect(square(p, p.size * 0.5, 0), mix(QColor(accent().top), Qt::white, 0.5));
        }
    painter.setOpacity(veil);

    // At the wave's height some fly off.
    const double burst = waveAt < 0 ? -1 : now() - waveAt - 0.30;
    if (burst < 0 || burst > 1.3 || calm)
        return;
    for (int i = 0; i < 46; ++i) {
        const double lives = 0.65 + 0.6 * noise(i, 21), age = burst - 0.28 * noise(i, 22);
        if (age < 0 || age > lives)
            continue;
        const double angle = 2 * kPi * noise(i, 23), speed = (90 + 230 * noise(i, 24)) * k(), out = speed * (1 - std::exp(-3 * age)) / 1.6;
        const double size = (3 + 5 * noise(i, 25)) * k();
        const QPointF at = heart() + QPointF(std::cos(angle) * (out + 120 * k()), std::sin(angle) * (out * 0.8 + 36 * k()) + 60 * k() * age * age);
        painter.setOpacity(veil * clamp((lives - age) / 0.35));
        painter.fillRect(QRectF(at.x() - size / 2, at.y() - size / 2, size, size), noise(i, 26) < 0.4 ? QColor(Qt::white) : mix(QColor(accent().top), Qt::white, 0.25));
    }
    painter.setOpacity(veil);
}

void UpdateScene::paintDust(QPainter& painter) {
    if (calm)
        return;
    const QRectF visible = area();
    const double t = now() + 40;
    for (int i = 0; i < 52; ++i) {
        const double near = noise(i, 31), size = std::round((2 + 4.5 * near * near) * k()), tall = visible.height() + 40;
        const double x = visible.left() + 6 + noise(i, 32) * (visible.width() - 14) + 9 * std::sin(t * 0.5 + 7 * noise(i, 33));
        const double y = visible.bottom() + 20 - std::fmod(noise(i, 34) * tall + t * (9 + 26 * near) * k(), tall);
        if (y < visible.top() + 2 || y + size > visible.bottom() - 2)
            continue;
        const double ends = clamp(std::min(y - visible.top(), visible.bottom() - y) / 90);
        painter.setOpacity(veil * ends * (0.14 + 0.36 * near) * (0.75 + 0.25 * std::sin(t * 1.7 + i)));
        painter.fillRect(QRectF(x, y, size, size), i % 3 ? mix(QColor(accent().top), Qt::white, 0.2) : QColor(Qt::white));
    }
    painter.setOpacity(veil);
}

void UpdateScene::paintMark(QPainter& painter) {
    const double dpr = devicePixelRatioF();
    const QRectF visible = area();
    const double comes = arrives ? (mood == Mood::Unfolding ? inTurn(0, since() - 0.25) : 1) : mood == Mood::Opening ? inTurn(0, since() - 0.2) : 1;
    const double x = std::round((visible.center().x() * dpr - mark.width() / 2.)) / dpr, y = std::round((visible.top() + visible.height() * (arrives ? 0.125 : 0.145)) * dpr - markMargin) / dpr;
    if (const double part = (now() - waveAt) / kWave; waveAt >= 0 && !calm && part > 0 && part < 1) {
        // White letters cannot get brighter, so the light also shines around them.
        const double at = visible.left() + visible.width() * waveFront(part), wide = 250 * k(), tall = 150 * k(), middle = y + mark.height() / dpr / 2;
        painter.setOpacity(veil * std::sin(kPi * part));
        painter.drawPixmap(QRectF(at - wide / 2, middle - tall / 2, wide, tall), light, QRectF(light.rect()));
    }
    painter.setOpacity(veil * comes);
    painter.drawImage(QRectF(x, y, mark.width() / dpr, mark.height() / dpr), mark);
    if (waveAt < 0 || calm)
        return;
    const int strip = std::max(2, qRound(4 * dpr));
    for (int at = 0; at < shine.width(); at += strip) {
        const double lit = wave(clamp((x + at / dpr - visible.left()) / visible.width()));
        if (lit < 0.03)
            continue;
        const int wide = std::min(strip, shine.width() - at);
        painter.setOpacity(veil * comes * lit * 0.9);
        painter.drawImage(QRectF(x + at / dpr, y, wide / dpr, shine.height() / dpr), shine, QRectF(at, 0, wide, shine.height()));
    }
    painter.setOpacity(veil);
}

// Multiples of eight, as everywhere: only there the letters have even strokes.
double UpdateScene::wordSize() const { return k() < 1.1 ? 16 : 24; }

double UpdateScene::across(const QString& words, double size) const { return QFontMetricsF(AtwTheme::font(size)).horizontalAdvance(words); }

void UpdateScene::text(QPainter& painter, const QString& words, double size, QPointF at, double opacity) const {
    if (opacity <= 0)
        return;
    painter.setFont(AtwTheme::font(size));
    at = {std::round(at.x()), std::round(at.y())};
    for (int pass = 0; pass < 2; ++pass) {
        painter.setOpacity(veil * opacity * (pass ? 1 : 0.75));
        painter.setPen(pass ? QColor(0xF3, 0xF5, 0xFA) : QColor(0x0C, 0x0D, 0x16));
        painter.drawText(pass ? at : at + QPointF(0, 2), words);
    }
    painter.setOpacity(veil);
}

void UpdateScene::paintWords(QPainter& painter) {
    using Step = UpdateNews::Step;
    if (arrives)
        return;
    const double size = wordSize(), y = heart().y() + 172 * k(), middle = area().center().x();
    const double comes = calm || mood != Mood::Building ? 1 : clamp((now() - broke) / 0.3);
    if (mood == Mood::Opening)
        return;
    if (news.step == Step::Failed) {
        // One sentence, in two rows when it is long.
        QStringList rows{QString()};
        for (const QString& word : news.problem.split(QLatin1Char(' '))) {
            const QString longer = rows.last().isEmpty() ? word : rows.last() + QLatin1Char(' ') + word;
            if (across(longer, size) > area().width() - 80 * k())
                rows << word;
            else
                rows.last() = longer;
        }
        for (int i = 0; i < rows.size(); ++i)
            text(painter, rows[i], size, {middle - across(rows[i], size) / 2, y + i * size * 1.45 - (rows.size() - 1) * size * 0.7}, calm ? 1 : clamp((now() - failedAt - 0.1) / 0.3));
        return;
    }
    if (news.step == Step::Waiting) {
        const QString words = playing ? QStringLiteral("Close Minecraft to update") : QStringLiteral("Just a moment");
        return text(painter, words, size, {middle - across(words, size) / 2, y}, comes);
    }
    const bool whole = mood == Mood::Whole || mood == Mood::Folding || mood == Mood::Folded;
    const QString words = whole ? calm ? QStringLiteral("Starting ") + news.version : news.version + QStringLiteral(" is ready")
        : news.step == Step::Getting ? QStringLiteral("Downloading ") + news.version
        : news.step == Step::Checking ? QStringLiteral("Checking the files") : QStringLiteral("Installing ") + news.version;
    if (whole)
        return text(painter, words, size, {middle - across(words, size) / 2, y}, 1);
    // The number beside them changes its width and must not push the words.
    const double number = across(QStringLiteral("100%"), size), gap = 14 * k(), left = middle - (across(words, size) + gap + number) / 2;
    text(painter, words, size, {left, y}, comes);
    text(painter, QString::number(int(100 * released / std::max(1, count))) + QLatin1Char('%'), size, {left + across(words, size) + gap, y}, comes);
}

void UpdateScene::paintNews(QPainter& painter) {
    if (!arrives || mood == Mood::Folded || mood == Mood::Unfolding)
        return;
    const double size = wordSize(), step = 40 * k();
    double wide = 0;
    for (const QString& line : news.news)
        wide = std::max(wide, across(line, size));
    const double bullet = std::round(8 * k()), left = area().center().x() - (wide + bullet + 14 * k()) / 2;
    const double top = area().top() + area().height() * 0.575 + (3 - news.news.size()) * step / 2;
    for (int i = 0; i < news.news.size(); ++i) {
        const double part = calm || mood == Mood::Leaving ? 1 : inTurn(0, (since() - 0.10 - i * kLine) / kLineComes * 0.55);
        const double x = left - 46 * k() * (1 - part), y = top + i * step;
        painter.setOpacity(veil * clamp(part * 1.4));
        const QRectF dot(std::round(x), std::round(y - size * 0.36 - bullet / 2), bullet, bullet);
        painter.fillRect(dot.translated(0, 2), QColor(accent().bottom));
        painter.fillRect(dot, mix(QColor(accent().top), Qt::white, 0.2));
        text(painter, news.news[i], size, {x + bullet + 14 * k(), y}, clamp(part * 1.4));
    }
}

void UpdateScene::paintContents(QPainter& painter) {
    painter.save();
    painter.setClipRect(area(), Qt::IntersectClip);
    // The light grows with the number.
    const double done = arrives ? 1 : clamp(released / std::max(1, count)), beat = 0.5 + 0.5 * std::sin(now() * 1.6);
    const double flash = waveAt < 0 || calm ? 0 : bell((now() - waveAt - 0.42) / 0.32, 1);
    const double size = light.width() / devicePixelRatioF();
    painter.setOpacity(veil * clamp((failedAt >= 0 ? 0.22 : 0.30 + 0.42 * done) + 0.05 * beat + 0.3 * flash));
    painter.drawPixmap(QRectF(heart().x() - size / 2, heart().y() - size / 2, size, size), light, QRectF(light.rect()));
    paintDust(painter);
    paintMark(painter);
    if (mood == Mood::Opening) {
        const double before = veil;
        veil *= clamp((since() - kNumberComes) / 0.25);
        paintNumber(painter);
        veil = before;
    } else {
        paintNumber(painter);
    }
    paintWords(painter);
    paintNews(painter);
    painter.restore();
}

// The window's picture in squares, from the button outwards, in the scattered order of the loading screen.
void UpdateScene::paintTiles(QPainter& painter, double part, bool comes) {
    const double dpr = devicePixelRatioF(), size = std::round(44 * k());
    const QRectF visible = area();
    double far = 1;
    for (const QPointF& corner : {visible.topLeft(), visible.topRight(), visible.bottomLeft(), visible.bottomRight()})
        far = std::max(far, std::hypot(corner.x() - source.x(), corner.y() - source.y()));
    painter.setRenderHint(QPainter::SmoothPixmapTransform, false);
    int i = 0;
    for (double y = visible.top(); y < visible.bottom(); y += size)
        for (double x = visible.left(); x < visible.right(); x += size, ++i) {
            const QRectF tile = QRectF(x, y, size, size).intersected(visible);
            const double order = 0.52 * std::hypot(tile.center().x() - source.x(), tile.center().y() - source.y()) / far + 0.2 * noise(i, 41);
            double there = clamp((part - order) / 0.28);
            there = comes ? lands(there) : 1 - travels(there);
            if (there <= 0)
                continue;
            QRectF place(QPointF(), tile.size() * mixed(0.55, 1, std::min(1., there / 0.8)));
            place.moveCenter(tile.center());
            painter.setOpacity(std::min(1., there * 1.5));
            painter.drawPixmap(there >= 0.8 ? tile : place, backdrop, QRectF(tile.topLeft() * dpr, tile.size() * dpr));
            // The front of it is light.
            const double hot = 0.55 * bell(there - 0.45, 0.3);
            if (hot > 0.03) {
                painter.setOpacity(hot);
                painter.fillRect(place, QColor(accent().top));
            }
        }
    painter.setOpacity(1);
}

void UpdateScene::paintCard(QPainter& painter, double folded) {
    const double dpr = devicePixelRatioF(), part = travels(folded);
    const QRectF visible = area(), small = card();
    const QRectF now(mixed(visible.x(), small.x(), part), mixed(visible.y(), small.y(), part), mixed(visible.width(), small.width(), part), mixed(visible.height(), small.height(), part));
    // Its shadow belongs to the large window, the light to the small one.
    if (part < 0.4) {
        painter.setOpacity(1 - part / 0.4);
        painter.drawPixmap(0, 0, rim);
    }
    const double breath = folded >= 1 ? 0.5 - 0.5 * std::cos(since() * 3.4) : 0, wide = halo.width() / dpr;
    if (part > 0.5) {
        painter.setOpacity(clamp((part - 0.5) * 2) * (0.62 + 0.38 * breath));
        painter.drawPixmap(QRectF(visible.center().x() - wide / 2, visible.center().y() - wide / 2, wide, wide), halo, QRectF(halo.rect()));
    }
    painter.setOpacity(1);
    painter.setRenderHint(QPainter::Antialiasing);
    // Nobody sees single pixels of a picture that shrinks this fast, and a weak computer has to keep up.
    painter.setRenderHint(QPainter::SmoothPixmapTransform, false);
    QPainterPath shape;
    const double round = mixed(10, 30 * k(), part);
    shape.addRoundedRect(now, round, round);
    // The picture keeps its shape: the card sees the middle of it, a little smaller.
    const double zoom = std::max(now.width() / flat.width(), now.height() / flat.height());
    QBrush brush(flat);
    QTransform fit;
    fit.translate(now.center().x() - flat.width() * zoom / 2, now.center().y() - flat.height() * zoom / 2);
    fit.scale(zoom, zoom);
    brush.setTransform(fit);
    painter.fillPath(shape, brush);
    painter.setPen(QPen(QColor(255, 255, 255, int(46 * part)), 2));
    painter.setBrush(Qt::NoBrush);
    if (part > 0.05)
        painter.drawRoundedRect(now.adjusted(1, 1, -1, -1), round - 1, round - 1);
    painter.setRenderHint(QPainter::Antialiasing, false);

    // What was in the window shrinks with it and is gone halfway.
    if (part < 0.55) {
        const double before = veil, scale = now.width() / visible.width();
        veil = clamp(1 - part / 0.5);
        painter.save();
        painter.translate(now.center());
        painter.scale(scale, scale);
        painter.translate(-visible.center());
        paintContents(painter);
        painter.restore();
        veil = before;
    }
    const double comes = clamp((part - 0.35) / 0.65);
    if (comes > 0) {
        const double size = 92 * k() * mixed(1.7, 1, lands(comes));
        const QPointF middle(now.center().x(), now.center().y() - 12 * k() * part);
        painter.setOpacity(clamp(comes * 1.6));
        painter.setRenderHint(QPainter::SmoothPixmapTransform, comes < 1);
        painter.drawPixmap(QRectF(std::round((middle.x() - size / 2) * dpr) / dpr, std::round((middle.y() - size / 2) * dpr) / dpr, size, size), logo, QRectF(logo.rect()));
        // Three squares take turns while the new launcher starts.
        const double dot = std::round(7 * k()), gap = std::round(8 * k()), y = std::round(small.bottom() - 27 * k());
        for (int i = 0; i < 3; ++i) {
            const double turn = folded >= 1 ? 0.5 + 0.5 * std::cos(since() * 5 - i * 1.3) : i == 0 ? 1 : 0.35;
            painter.setOpacity(clamp((comes - 0.7) / 0.3) * (0.28 + 0.72 * turn));
            painter.fillRect(QRectF(std::round(small.center().x() - (3 * dot + 2 * gap) / 2 + i * (dot + gap)), y, dot, dot), mix(QColor(accent().top), Qt::white, 0.35));
        }
    }
    painter.setOpacity(1);
}

void UpdateScene::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    veil = 1;
    switch (mood) {
    case Mood::Opening: {
        painter.drawPixmap(0, 0, under);
        paintTiles(painter, since() / kSpread, true);
        veil = clamp((since() - 0.18) / 0.3);
        paintContents(painter);
        return;
    }
    case Mood::Leaving:
        painter.drawPixmap(0, 0, under);
        paintTiles(painter, since() / kSpread, false);
        veil = clamp(1 - since() / 0.16);
        if (veil > 0)
            paintContents(painter);
        return;
    case Mood::Folding:
        return paintCard(painter, clamp(since() / kFolds));
    case Mood::Folded:
        if (!calm)
            return paintCard(painter, 1);
        break;
    case Mood::Unfolding:
        return paintCard(painter, clamp(1 - since() / kUnfolds));
    default:
        break;
    }
    painter.drawPixmap(0, 0, backdrop);
    paintContents(painter);
}

// ---- The window under it ----

void UpdateScene::mousePressEvent(QMouseEvent* event) {
    if (event->button() != Qt::LeftButton)
        return;
    dragging = !startWindowMove(this);
    grabbed = event->globalPosition().toPoint() - window()->frameGeometry().topLeft();
}

void UpdateScene::mouseMoveEvent(QMouseEvent* event) {
    if (dragging && event->buttons() & Qt::LeftButton)
        window()->move(event->globalPosition().toPoint() - grabbed);
}

void UpdateScene::keyPressEvent(QKeyEvent* event) {
    if (event->key() == Qt::Key_Escape && later->isVisible())
        return later->click();
    if (event->key() == Qt::Key_Return || event->key() == Qt::Key_Enter)
        for (QAbstractButton* each : {start, static_cast<QAbstractButton*>(tryAgain)})
            if (each->isVisible())
                return each->click();
    QWidget::keyPressEvent(event);
}

void UpdateScene::resizeEvent(QResizeEvent*) {
    if (!isVisible())
        return;
    under = {};
    lay();
    placeButtons();
}
