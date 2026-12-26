//
// First-run style dialog. See setupdialog.h.
//

#include "setupdialog.h"

#include <QCoreApplication>
#include <QFrame>
#include <QGuiApplication>
#include <QHBoxLayout>
#include <QLabel>
#include <QMouseEvent>
#include <QPainter>
#include <QPushButton>
#include <QScreen>
#include <QTimer>
#include <QStyle>
#include <QToolButton>
#include <QVBoxLayout>
#include <QVariantAnimation>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/customtitlebar.h"
#include "gui/widgets/setupheader.h"
#include "gui/widgets/windowframe.h"
#include "util/macdesktop.h"

using namespace AtwTheme;

namespace {
constexpr int kHeight = 560;
constexpr int kField = 46;
constexpr int kBlock = 16;
constexpr int kBlockGap = 7;
constexpr int kInset = 15;
}

SetupDialog::SetupDialog(const QString& title, const QString& body, QWidget* parent) : QDialog(parent) {
    setWindowFlags(Qt::Dialog | Qt::FramelessWindowHint);
    setAttribute(Qt::WA_TranslucentBackground);
    const int m = WindowFrame::shadowMargin();
    setFixedSize(Metrics::FrameWidth + 2 * m, kHeight + 2 * m);

    WindowFrame* frame = new WindowFrame(this);
    header = new SetupHeader();
    header->setText(title, body);
    QFrame* card = new QFrame();
    card->setObjectName(QStringLiteral("card"));
    status = new QLabel();
    status->setObjectName(QStringLiteral("setupStatus"));
    status->setWordWrap(true);
    status->hide();
    content = new QVBoxLayout();
    content->setSpacing(12);
    leading = new QHBoxLayout();
    leading->setSpacing(10);
    trailing = new QHBoxLayout();
    trailing->setSpacing(10);

    QHBoxLayout* footer = new QHBoxLayout();
    footer->setSpacing(10);
    footer->addLayout(leading);
    footer->addStretch();
    footer->addLayout(trailing);
    QVBoxLayout* page = new QVBoxLayout(card);
    const int pad = Metrics::CardPadding + 4;
    page->setContentsMargins(pad, pad, pad, Metrics::CardPadding);
    page->setSpacing(14);
    page->addLayout(content);
    page->addWidget(status);
    page->addStretch();
    page->addLayout(footer);

    // Same rhythm as the first-run pages (setupview.cpp).
    QVBoxLayout* root = new QVBoxLayout(frame);
    root->setSpacing(0);
    root->setContentsMargins(m + Metrics::Margin, m + Metrics::TitleTop, m + Metrics::Margin, m + Metrics::BottomMargin);
    CustomTitleBar* titleBar = new CustomTitleBar(frame);
    titleBar->showNothing();
    root->addWidget(titleBar);
    root->addSpacing(12);
    root->addWidget(header);
    root->addSpacing(12);
    root->addWidget(card, 1);
    QVBoxLayout* outer = new QVBoxLayout(this);
    outer->setContentsMargins(0, 0, 0, 0);
    outer->addWidget(frame);
}

QPushButton* SetupDialog::button(const QString& text, bool primary) {
    QPushButton* result = new QPushButton(text);
    if (primary) {
        result->setObjectName(QStringLiteral("primary"));
        result->setDefault(true);
    } else {
        result->setAutoDefault(false);
    }
    result->setCursor(Qt::PointingHandCursor);
    return result;
}

void SetupDialog::showEvent(QShowEvent* event) {
    QDialog::showEvent(event);
    if (event->spontaneous())
        return;
    // Over the launcher it takes the launcher's place; alone it is centered.
    const QScreen* screen = QGuiApplication::primaryScreen();
    const QRect area = parentWidget() ? parentWidget()->window()->geometry()
        : screen ? screen->availableGeometry() : QRect(0, 0, 1280, 720);
    move(area.center() - QPoint(width() / 2, height() / 2));
    raise();
    activateWindow();
#ifdef Q_OS_MACOS
    // A question of atw-launch, which has no icon otherwise: the player must find it again, and may be somewhere else now.
    if (!parentWidget()) {
        MacDesktop::showInDock(true);
        // Whoever is in front now decides. macOS forgets the wish while it gives the program its icon, and the window would lie behind the launcher: so again right after.
        if (MacDesktop::inFront()) {
            MacDesktop::comeForward();
            for (const int moment : {100, 400})
                QTimer::singleShot(moment, this, []() {
                    if (MacDesktop::inFront())
                        MacDesktop::comeForward();
                });
        } else {
            MacDesktop::callForPlayer();
        }
    }
#endif
}

void SetupDialog::hideEvent(QHideEvent* event) {
    QDialog::hideEvent(event);
#ifdef Q_OS_MACOS
    if (!event->spontaneous() && !parentWidget() && QCoreApplication::applicationName() == QLatin1String("atw-launch"))
        MacDesktop::showInDock(false);
#endif
}

void SetupDialog::setHeading(const QString& title, const QString& body) {
    header->setText(title, body);
}

void SetupDialog::setStatus(const QString& message, bool error) {
    status->setText(message);
    status->setStyleSheet(error ? QStringLiteral("color: #FF9C9C;") : QString());
    status->setVisible(!message.isEmpty());
}

BlockPasswordEdit::BlockPasswordEdit(const QString& placeholder, QWidget* parent) : QLineEdit(parent) {
    setObjectName(QStringLiteral("password"));
    setEchoMode(QLineEdit::Password);
    setPlaceholderText(placeholder);
    setFixedHeight(kField);
    setMaxLength(128);
    setContextMenuPolicy(Qt::NoContextMenu);

    reveal = new QToolButton(this);
    reveal->setText(QStringLiteral("Show"));
    reveal->setCheckable(true);
    reveal->setCursor(Qt::PointingHandCursor);
    reveal->setFocusPolicy(Qt::NoFocus);
    reveal->setObjectName(QStringLiteral("reveal"));
    connect(reveal, &QToolButton::toggled, this, [this](bool on) {
        setEchoMode(on ? QLineEdit::Normal : QLineEdit::Password);
        reveal->setText(on ? QStringLiteral("Hide") : QStringLiteral("Show"));
    });

    pop = new QVariantAnimation(this);
    pop->setDuration(120);
    pop->setStartValue(0.6);
    pop->setEndValue(1.0);
    pop->setEasingCurve(QEasingCurve::OutCubic);
    connect(pop, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
        newest = value.toReal();
        update();
    });
    connect(this, &QLineEdit::textChanged, this, [this](const QString& value) {
        if (value.size() > shown && isVisible())
            pop->start();
        shown = value.size();
        update();
    });
}

void BlockPasswordEdit::setShown(bool plain) {
    reveal->setChecked(plain);
}

void BlockPasswordEdit::setWrong(bool wrong) {
    if (refused == wrong)
        return;
    refused = wrong;
    setProperty("wrong", wrong);
    style()->unpolish(this);
    style()->polish(this);
    update();
}

void BlockPasswordEdit::resizeEvent(QResizeEvent* event) {
    QLineEdit::resizeEvent(event);
    reveal->setGeometry(width() - 64, 0, 64, height() - 3);
    setTextMargins(kInset - 5, 0, 66, 0);
}

void BlockPasswordEdit::mouseMoveEvent(QMouseEvent* event) {
    // Dragging would select letters the player cannot see.
    if (echoMode() == QLineEdit::Normal)
        QLineEdit::mouseMoveEvent(event);
}

void BlockPasswordEdit::paintEvent(QPaintEvent* event) {
    // Empty it looks the same either way.
    if (echoMode() == QLineEdit::Normal && !text().isEmpty())
        return QLineEdit::paintEvent(event);
    QPainter painter(this);
    painter.fillRect(rect(), QColor(0x1B, 0x1B, 0x1E));
    painter.fillRect(QRect(0, 0, width(), 3), QColor(0x13, 0x13, 0x16));
    painter.fillRect(QRect(0, height() - 3, width(), 3), refused ? QColor(Color::Danger) : hasFocus() ? QColor(accent().middle) : QColor(Color::Edge));
    const int count = text().size(), step = kBlock + kBlockGap;
    const int room = (width() - kInset - 74) / step;
    // A long password keeps its newest blocks in view.
    const int first = qMax(0, count - room);
    const qreal top = (height() - 3 - kBlock) / 2.0;
    if (!count) {
        painter.setFont(AtwTheme::font());
        painter.setPen(QColor(0x77, 0x77, 0x7E));
        painter.drawText(QRect(kInset + (hasFocus() ? 8 : 0), 2, width() - 90, height() - 3), Qt::AlignVCenter, placeholderText());
    }
    const bool all = hasSelectedText();
    for (int i = first; i < count; ++i) {
        const qreal size = i == count - 1 ? kBlock * newest : kBlock;
        const qreal x = kInset + (i - first) * step + (kBlock - size) / 2, y = top + (kBlock - size) / 2;
        if (all)
            painter.fillRect(QRectF(x - 3, y - 3, size + 6, size + 9), QColor(0x4A, 0x4B, 0x53));
        paintSurface(painter, QRectF(qRound(x), qRound(y), qRound(size), qRound(size)), launchSurface(), 3);
    }
    if (hasFocus() && !all) {
        const int x = kInset + (count - first) * step - (count ? 1 : 0);
        painter.fillRect(QRect(x, int(top) - 1, 2, kBlock + 5), QColor(0xE7, 0xED, 0xF9));
    }
}
