#include "modlist.h"

#include <QFocusEvent>
#include <QHBoxLayout>
#include <QHash>
#include <QKeyEvent>
#include <QLabel>
#include <QMouseEvent>
#include <QPainter>
#include <QScrollArea>
#include <QScrollBar>
#include <QVBoxLayout>

#include <algorithm>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/passage.h"
#include "gui/widgets/pixeltoggle.h"

using namespace AtwTheme;

namespace {
constexpr int kRow = 38, kIcon = 24, kEdge = 6, kGap = 10, kHead = 24, kFold = 32, kDot = 5;
const QColor kUnderPointer(0x2E, 0x2E, 0x31);

void ring(QPainter& painter, const QRect& rect) {
    painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 140), 1));
    painter.setBrush(Qt::NoBrush);
    painter.drawRect(rect.adjusted(0, 0, -1, -1));
}
}

// A click anywhere but on the switch opens what the mod does.
class ModRow : public QWidget {
public:
    ModRow(ModList* list, const ModList::Entry& entry) : list(list) {
        setAttribute(Qt::WA_Hover);
        setCursor(Qt::PointingHandCursor);
        setFocusPolicy(Qt::TabFocus);
        setFixedHeight(kRow);
        if (entry.instead.isEmpty()) {
            toggle = new PixelToggle(this);
            QObject::connect(toggle, &QAbstractButton::clicked, list, [this](bool on) { emit this->list->switched(this->entry.key, on); });
        }
        show(entry);
    }

    void show(const ModList::Entry& now) {
        entry = now;
        setAccessibleName(QStringLiteral("About ") + entry.name);
        setToolTip(!entry.hint.isEmpty() ? entry.hint : entry.ours ? QStringLiteral("Only in ATW Client") : QString());
        setAccessibleDescription(entry.ours ? QStringLiteral("Only in ATW Client") : QString());
        if (toggle) {
            toggle->setAccessibleName(entry.name);
            toggle->setAccessibleDescription(entry.line);
            toggle->setEnabled(entry.usable);
            // Setting the same value would cut the switch's slide short.
            if (toggle->isChecked() != entry.on)
                toggle->setChecked(entry.on);
        }
        update();
    }

protected:
    void resizeEvent(QResizeEvent*) override {
        if (toggle)
            toggle->move(width() - kEdge - toggle->width(), (height() - toggle->height()) / 2);
    }
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        if (underMouse())
            painter.fillRect(rect(), kUnderPointer);
        const bool dim = toggle && !entry.on;
        painter.setOpacity(dim ? 0.45 : 1);
        painter.drawPixmap(QRect(kEdge, (height() - kIcon) / 2, kIcon, kIcon), entry.icon);
        painter.setOpacity(1);
        const QFont large = AtwTheme::font(18), small = AtwTheme::font(16);
        const int left = kEdge + kIcon + kGap;
        int right = width() - kEdge - (toggle ? toggle->width() + kGap : 0);
        // The same words in every row would be all there is to see, so they wait for the pointer.
        if (!toggle && underMouse()) {
            painter.setFont(small);
            painter.setPen(QColor(Color::InputText));
            const int words = painter.fontMetrics().horizontalAdvance(entry.instead);
            painter.drawText(right - words, 25, entry.instead);
            right -= words + kGap;
        }
        painter.setFont(large);
        painter.setPen(dim ? QColor(0xA8, 0xAA, 0xB2) : QColor(Color::ActiveText));
        const QString name = painter.fontMetrics().elidedText(entry.name, Qt::ElideRight, right - left - (entry.ours ? kDot + 8 : 0));
        painter.drawText(left, 17, name);
        if (entry.ours) {
            painter.setOpacity(dim ? 0.6 : 1);
            painter.fillRect(QRect(left + painter.fontMetrics().horizontalAdvance(name) + 8, 9, kDot, kDot), tint(Color::AccentLight));
            painter.setOpacity(1);
        }
        const int behind = left + painter.fontMetrics().horizontalAdvance(name) + (entry.ours ? kDot + 8 : 0) + 12;
        painter.setFont(small);
        painter.setPen(QColor(Color::Label));
        if (!entry.also.isEmpty() && behind + painter.fontMetrics().horizontalAdvance(entry.also) <= right)
            painter.drawText(behind, 17, entry.also);
        painter.drawText(left, 33, painter.fontMetrics().elidedText(entry.line, Qt::ElideRight, right - left));
        if (hasFocus())
            ring(painter, rect());
    }
    void mousePressEvent(QMouseEvent* event) override { event->accept(); }
    void mouseReleaseEvent(QMouseEvent* event) override {
        if (event->button() == Qt::LeftButton && rect().contains(event->position().toPoint()))
            emit list->opened(entry.key);
    }
    void keyPressEvent(QKeyEvent* event) override {
        if (event->key() == Qt::Key_Return || event->key() == Qt::Key_Enter || event->key() == Qt::Key_Space)
            emit list->opened(entry.key);
        else
            QWidget::keyPressEvent(event);
    }

private:
    ModList* const list;
    ModList::Entry entry;
    PixelToggle* toggle = nullptr;
};

// "Performance 13", with an arrow that turns down when it is open.
class ModFold : public QAbstractButton {
public:
    explicit ModFold(QWidget* parent) : QAbstractButton(parent), turned([this]() { update(); }) {
        setAttribute(Qt::WA_Hover);
        setCheckable(true);
        setCursor(Qt::PointingHandCursor);
        setFocusPolicy(Qt::TabFocus);
        setFixedHeight(kFold);
        setText(QStringLiteral("Performance"));
        QObject::connect(this, &QAbstractButton::toggled, this, [this](bool on) { turned.to(on ? 1 : 0, Motion::kShort); });
    }

    void tell(int number, int off) {
        count = off ? QStringLiteral("%1, %2 off").arg(number).arg(off) : QString::number(number);
        setAccessibleName(QStringLiteral("Performance, ") + count);
        update();
    }

protected:
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        painter.fillRect(rect(), underMouse() ? QColor(0x35, 0x35, 0x38) : QColor(0x2C, 0x2C, 0x2E));
        painter.save();
        painter.translate(kEdge + kIcon / 2, height() / 2);
        painter.rotate(90 * turned.now());
        for (int i = 0; i < 5; ++i)
            painter.fillRect(QRectF(-3 + 2 * (i < 3 ? i : 4 - i), -5 + 2 * i, 2, 2), QColor(Color::Value));
        painter.restore();
        painter.setFont(AtwTheme::font(18));
        painter.setPen(QColor(Color::Value));
        painter.drawText(kEdge + kIcon + kGap, 22, text());
        painter.setFont(AtwTheme::font(16));
        painter.setPen(QColor(Color::Label));
        painter.drawText(width() - kEdge - painter.fontMetrics().horizontalAdvance(count), 22, count);
        if (hasFocus())
            ring(painter, rect());
    }
    void keyPressEvent(QKeyEvent* event) override {
        if (event->key() == Qt::Key_Return || event->key() == Qt::Key_Enter)
            click();
        else
            QAbstractButton::keyPressEvent(event);
    }

private:
    QString count;
    Motion turned;
};

ModList::ModList(QWidget* parent) : QWidget(parent), slide([this]() { scroll->verticalScrollBar()->setValue(qRound(slide.now())); }) {
    scroll = new QScrollArea();
    scroll->setObjectName(QStringLiteral("pageScroll"));
    scroll->setFrameShape(QFrame::NoFrame);
    scroll->setWidgetResizable(true);
    scroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    scroll->setFocusPolicy(Qt::NoFocus);
    scroll->viewport()->setAutoFillBackground(false);
    // Whoever scrolls has the last word.
    connect(scroll->verticalScrollBar(), &QScrollBar::actionTriggered, this, [this]() { slide.set(scroll->verticalScrollBar()->value()); });
    QVBoxLayout* layout = new QVBoxLayout(this);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->addWidget(scroll);
    change = new Passage(scroll->viewport());
}

QPixmap ModList::icon(const QString& id) {
    static QHash<QString, QPixmap> kept;
    if (!kept.contains(id)) {
        const QPixmap own(QStringLiteral(":/res/mod-icons/%1.png").arg(id));
        kept[id] = own.isNull() ? QPixmap(QStringLiteral(":/res/mod-icons/missing.png")) : own;
    }
    return kept[id];
}

void ModList::show(const QVector<Entry>& now) {
    int fastOnes = 0, off = 0;
    for (const Entry& entry : now)
        if (entry.shelf == Shelf::Speed) {
            ++fastOnes;
            off += !entry.on;
        }
    const bool same = now.size() == entries.size() && std::equal(now.begin(), now.end(), entries.begin(), [](const Entry& a, const Entry& b) { return a.same(b); });
    entries = now;
    if (same && scroll->widget()) {
        for (int i = 0; i < rows.size(); ++i)
            rows[i]->show(entries[i]);
        if (line)
            line->tell(fastOnes, off);
        return;
    }

    const int at = scroll->verticalScrollBar()->value();
    QWidget* box = new QWidget();
    QVBoxLayout* column = new QVBoxLayout(box);
    column->setContentsMargins(0, 0, 0, 0);
    column->setSpacing(0);
    rows.clear();
    line = nullptr;
    fast = nullptr;
    QVBoxLayout* into = column;
    for (int i = 0; i < entries.size(); ++i) {
        const Entry& entry = entries[i];
        if (i == 0 || entries[i - 1].shelf != entry.shelf) {
            if (i)
                column->addSpacing(8);
            if (entry.shelf == Shelf::Speed) {
                line = new ModFold(box);
                line->setChecked(open);
                line->tell(fastOnes, off);
                connect(line, &QAbstractButton::clicked, this, &ModList::fold);
                column->addWidget(line);
                fast = new QWidget();
                into = new QVBoxLayout(fast);
                into->setContentsMargins(0, 2, 0, 0);
                into->setSpacing(0);
                column->addWidget(fast);
                fast->setVisible(open);
            } else if (entry.shelf == Shelf::Main) {
                into = column;
            } else {
                QLabel* head = new QLabel(QStringLiteral("Added by you"));
                head->setObjectName(QStringLiteral("setupStatus"));
                head->setAlignment(Qt::AlignLeft | Qt::AlignTop);
                head->setContentsMargins(kEdge, 2, 0, 0);
                head->setFixedHeight(kHead);
                column->addWidget(head);
                into = column;
            }
        }
        rows << new ModRow(this, entry);
        into->addWidget(rows.last());
    }
    if (entries.isEmpty()) {
        QLabel* none = new QLabel(QStringLiteral("No matching mods"));
        none->setObjectName(QStringLiteral("setupStatus"));
        none->setContentsMargins(kEdge, 8, 0, 0);
        column->addWidget(none);
    }
    column->addStretch();
    scroll->setWidget(box);
    box->setAutoFillBackground(false);
    scroll->verticalScrollBar()->setValue(at);
}

void ModList::setOpen(bool now) {
    open = now;
    if (!line)
        return;
    line->setChecked(open);
    fast->setVisible(open);
}

void ModList::fold(bool now) {
    open = now;
    QScrollBar* bar = scroll->verticalScrollBar();
    change->before();
    fast->setVisible(open);
    change->go(Passage::Way::Here);
    if (open) {
        // As much of it as there is room for, with its own line still in view.
        const int hidden = fast->mapTo(scroll->widget(), QPoint(0, fast->height())).y() - scroll->viewport()->height();
        slide.set(bar->value());
        slide.to(qBound(bar->value(), qMin(hidden, line->y()), bar->maximum()), Motion::kShort);
    }
    emit folded(open);
}
