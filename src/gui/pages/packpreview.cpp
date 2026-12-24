#include "packpreview.h"

#include <QCoreApplication>
#include <QLinearGradient>
#include <QPainter>
#include <QPointer>
#include <QTextLayout>
#include <QThreadPool>

#include <cmath>

#include "core/packs/packversion.h"
#include "gui/pages/packlist.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"

using namespace AtwTheme;

namespace {
constexpr int kWide = 192, kHigh = 108, kGap = 14, kLine = 18;
constexpr int kKnown = 40;

// The size for a square picture that should be about this large: a whole multiple of it, or a half, a quarter...
int sideOf(int pixels, double about) {
    while (pixels > about * 1.3 && pixels > 1)
        pixels /= 2;
    return pixels * qMax(1, qRound(about / pixels));
}

void put(QPainter& painter, const QImage& image, int side, int x, int y) {
    const bool larger = side >= image.width();
    painter.drawImage(x, y, image.scaled(side, side, Qt::IgnoreAspectRatio, larger ? Qt::FastTransformation : Qt::SmoothTransformation));
}

QImage sceneImage(const PackLook& look, const QSize& pixels) {
    const int width = pixels.width(), height = pixels.height();
    QImage result(pixels, QImage::Format_ARGB32_Premultiplied);
    QPainter painter(&result);
    QLinearGradient back(0, 0, 0, height);
    back.setColorAt(0, QColor(0x3A3A40));
    back.setColorAt(1, QColor(0x242428));
    painter.fillRect(result.rect(), back);
    int free = height;
    if (!look.blocks.isEmpty()) {
        const QImage first = QImage::fromData(look.blocks.first());
        const int block = sideOf(first.width(), width / 5.0), count = (width + block - 1) / block, left = (width - count * block) / 2;
        free = look.items.isEmpty() ? (height + block) / 2 : height;
        for (int i = 0; i < count; ++i)
            put(painter, QImage::fromData(look.blocks[i % look.blocks.size()]), block, left + i * block, free - block);
        free -= block;
    }
    if (!look.wide.isEmpty() && look.items.isEmpty()) {
        const QImage wide = QImage::fromData(look.wide);
        const bool sky = wide.width() * 10 > wide.height() * 16;
        const QImage sized = wide.scaled(sky ? pixels : QSize(width, height - 8), sky ? Qt::KeepAspectRatioByExpanding : Qt::KeepAspectRatio, Qt::SmoothTransformation);
        painter.drawImage((width - sized.width()) / 2, (height - sized.height()) / 2, sized);
    }
    // As many in a row as fit well, and only full rows where there are several.
    const int items = int(look.items.size());
    int across = qMin(items, 6), rows = across ? qMax(1, qMin(items / across, free * 6 / width)) : 0;
    if (items == 7 || items == 8) {
        across = items / 2;
        rows = 2;
    }
    for (int i = 0; i < across * rows; ++i) {
        const QImage item = QImage::fromData(look.items[i]);
        const int side = sideOf(item.width(), width / (rows > 1 ? 8.0 : 6.6));
        put(painter, item, side, qRound(width * (i % across + 0.5) / across) - side / 2, qRound(free * (i / across + 0.5) / rows) - side / 2);
    }
    // Nothing to show but the pack's own picture.
    if (items == 0 && look.blocks.isEmpty() && look.wide.isEmpty() && !look.icon.isEmpty()) {
        const QImage icon = QImage::fromData(look.icon);
        const int side = height * 6 / 10;
        put(painter, icon, side, (width - side) / 2, (height - side) / 2);
    }
    return result;
}
}

PackPreview::PackPreview(QWidget* parent) : QWidget(parent) {
    setFixedHeight(kHigh);
    setAccessibleName(QStringLiteral("Preview"));
}

void PackPreview::present(const PackRow* row) {
    any = row;
    if (row)
        shown = *row;
    update();
    if (!row)
        return;
    const PackInfo& info = shown.pack.info;
    const qreal ratio = devicePixelRatioF();
    const QString key = QStringLiteral("%1|%2|%3|%4|%5").arg(info.path).arg(info.size).arg(info.modified).arg(ratio).arg(PackVersion::current().name);
    if (key == asked)
        return;
    asked = key;
    const auto ready = known.constFind(key);
    if (ready != known.constEnd()) {
        picture = *ready;
        return;
    }
    const QSize pixels = (QSizeF(kWide, kHigh) * ratio).toSize();
    QPointer<PackPreview> self(this);
    QThreadPool::globalInstance()->start([self, info, key, pixels, ratio, classic = PackVersion::classic()]() {
        const QImage made = sceneImage(PackReader::look(info, classic), pixels);
        QMetaObject::invokeMethod(QCoreApplication::instance(), [self, key, made, ratio]() {
            if (!self)
                return;
            QPixmap picture = QPixmap::fromImage(made);
            picture.setDevicePixelRatio(ratio);
            if (self->known.size() >= kKnown)
                self->known.clear();
            self->known.insert(key, picture);
            // A small pack can overtake a large one that was asked about before it.
            if (key != self->asked)
                return;
            self->picture = picture;
            self->update();
        }, Qt::QueuedConnection);
    });
}

void PackPreview::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    if (!any || picture.isNull())
        painter.fillRect(QRect(0, 0, kWide, kHigh), QColor(Color::Edge));
    else
        painter.drawPixmap(0, 0, picture);
    if (!any)
        return;
    painter.setFont(AtwTheme::font(16));
    const int left = kWide + kGap, room = width() - left;
    int y = 0;
    const auto line = [&](const QString& text, const QColor& color) {
        if (!text.isEmpty() && y + kLine <= kHigh) {
            PackPaint::text(painter, QRectF(left, y, room, kLine), text, color);
            y += kLine;
        }
    };
    line(shown.text, QColor(Color::ActiveText));
    line(shown.version, shown.warn ? QColor(Color::Warning) : tint(Color::Glow));
    line(shown.what, QColor(Color::Value));
    // Sentences go on in the next line, as long as there is one.
    const auto words = [&](const QString& text, const QColor& color) {
        QTextLayout layout(text, painter.font());
        layout.beginLayout();
        for (QTextLine each = layout.createLine(); each.isValid() && y + kLine <= kHigh; each = layout.createLine()) {
            each.setLineWidth(room);
            line(text.mid(each.textStart(), y + 2 * kLine > kHigh ? -1 : each.textLength()).trimmed(), color);
        }
        layout.endLayout();
    };
    words(shown.warning, QColor(Color::Warning));
    words(shown.description, QColor(Color::Label));
}
