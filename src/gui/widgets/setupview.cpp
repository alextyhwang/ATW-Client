//
// First-run pages. See setupview.h.
//

#include "setupview.h"

#include <QEvent>
#include <QFrame>
#include <QHBoxLayout>
#include <QLabel>
#include <QPainter>
#include <QPushButton>
#include <QScrollArea>
#include <QStackedWidget>
#include <QVBoxLayout>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/accentpicker.h"
#include "gui/widgets/accountplate.h"

using namespace AtwTheme;

namespace {
constexpr int kTile = 128;
constexpr int kSteps = 3;

// Three blocks showing how far along setup is.
class StepBlocks : public QWidget {
public:
    explicit StepBlocks(int step, QWidget* parent = nullptr) : QWidget(parent), step(step) {
        setFixedSize(kSteps * 34 + (kSteps - 1) * 6, 6);
        setAccessibleName(QStringLiteral("Step %1 of %2").arg(step + 1).arg(kSteps));
    }

protected:
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        for (int i = 0; i < kSteps; ++i)
            painter.fillRect(QRect(i * 40, 0, 34, 6), i <= step ? QColor(accent().middle) : QColor(0x46, 0x46, 0x4B));
    }

private:
    int step;
};

QPushButton* button(const QString& text, bool primary) {
    QPushButton* result = new QPushButton(text);
    if (primary)
        result->setObjectName(QStringLiteral("primary"));
    result->setCursor(Qt::PointingHandCursor);
    return result;
}

QWidget* summaryRow(const QString& label, QLabel*& value) {
    QWidget* row = new QWidget();
    QHBoxLayout* layout = new QHBoxLayout(row);
    layout->setContentsMargins(0, 0, 0, 0);
    // Same size on both sides so the words share a baseline.
    QLabel* name = new QLabel(label);
    name->setObjectName(QStringLiteral("setupBody"));
    value = new QLabel();
    value->setObjectName(QStringLiteral("setupBody"));
    layout->addWidget(name);
    layout->addStretch();
    layout->addWidget(value);
    return row;
}
}

SetupView::SetupView(AccountPlate* account, QWidget* parent) : QWidget(parent), account(account) {
    tile = new QLabel();
    tile->setFixedSize(kTile, kTile);
    tile->setAccessibleName(QStringLiteral("ATW Client"));

    AccentPicker* picker = new AccentPicker(AccentPicker::Layout::Grid);
    connect(picker, &AccentPicker::picked, this, [](const QString& id) { AccentController::instance()->preview(id); });
    QPushButton* next = button(QStringLiteral("Continue"), true);
    connect(next, &QPushButton::clicked, this, &SetupView::leaveColorPage);

    QPushButton* skip = button(QStringLiteral("Skip for now"), false);
    connect(skip, &QPushButton::clicked, this, [this]() { showPage(Ready); });
    QPushButton* signIn = button(QStringLiteral("Sign in with Microsoft"), true);
    connect(signIn, &QPushButton::clicked, account, &AccountPlate::promptSignInIfSignedOut);
    connect(account, &AccountPlate::refreshed, this, [this]() {
        if (pages->currentIndex() == SignIn && this->account->isSignedIn())
            showPage(Ready);
    });

    QPushButton* settings = button(QStringLiteral("Open settings"), false);
    connect(settings, &QPushButton::clicked, this, &SetupView::finished);
    QPushButton* launch = button(QStringLiteral("Launch"), true);
    connect(launch, &QPushButton::clicked, this, &SetupView::launchRequested);

    pages = new QStackedWidget();
    pages->setObjectName(QStringLiteral("pageStack"));
    pages->addWidget(page(QStringLiteral("Pick your color"),
                          QStringLiteral("You can change it later in the Game tab."),
                          {picker}, {next}, Color));
    pages->addWidget(page(QStringLiteral("Sign in to play online"),
                          QStringLiteral("Use the Microsoft account that owns Minecraft. You'll also choose a master "
                                         "password that protects the sign-in. You type it once per PC."),
                          {}, {skip, signIn}, SignIn));
    pages->addWidget(page(QStringLiteral("Ready to play"), QString(),
                          {summaryRow(QStringLiteral("Color"), colorValue),
                           summaryRow(QStringLiteral("Account"), accountValue),
                           summaryRow(QStringLiteral("Memory"), memoryValue)},
                          {settings, launch}, Ready));

    QFrame* card = new QFrame();
    card->setObjectName(QStringLiteral("card"));
    QVBoxLayout* cardLayout = new QVBoxLayout(card);
    cardLayout->setContentsMargins(Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding);
    cardLayout->addWidget(pages);

    // The tile overlaps the header split the way LAUNCH does.
    QVBoxLayout* root = new QVBoxLayout(this);
    root->setContentsMargins(0, 0, 0, 0);
    root->setSpacing(0);
    root->addSpacing(12);
    root->addWidget(tile, 0, Qt::AlignHCenter);
    root->addSpacing(28);
    root->addWidget(card, 1);

    connect(AccentController::instance(), &AccentController::changed, this, &SetupView::refreshTile);
    refreshTile();
}

QWidget* SetupView::page(const QString& title, const QString& body, const QList<QWidget*>& content,
                         const QList<QPushButton*>& buttons, Page step) {
    QWidget* result = new QWidget();
    QVBoxLayout* layout = new QVBoxLayout(result);
    layout->setContentsMargins(4, 4, 4, 0);
    layout->setSpacing(14);
    QLabel* heading = new QLabel(title);
    heading->setObjectName(QStringLiteral("setupTitle"));
    layout->addWidget(heading);
    if (!body.isEmpty()) {
        QLabel* text = new QLabel(body);
        text->setObjectName(QStringLiteral("setupBody"));
        text->setWordWrap(true);
        layout->addWidget(text);
    }
    layout->addSpacing(4);
    for (QWidget* widget : content)
        layout->addWidget(widget);
    layout->addStretch();
    QHBoxLayout* footer = new QHBoxLayout();
    footer->setSpacing(10);
    footer->addWidget(new StepBlocks(step), 0, Qt::AlignVCenter);
    footer->addStretch();
    for (QPushButton* item : buttons)
        footer->addWidget(item);
    layout->addLayout(footer);
    return result;
}

void SetupView::setMemoryText(const QString& text) {
    memoryValue->setText(text);
}

void SetupView::refreshTile() {
    const qreal dpr = devicePixelRatioF();
    QPixmap pixmap = appTile().scaled(qRound(kTile * dpr), qRound(kTile * dpr), Qt::KeepAspectRatio, Qt::SmoothTransformation);
    pixmap.setDevicePixelRatio(dpr);
    tile->setPixmap(pixmap);
    colorValue->setText(accent().name);
}

void SetupView::showPage(Page step) {
    if (step == Ready)
        accountValue->setText(account->isSignedIn() ? account->accountName() : QStringLiteral("Not signed in"));
    pages->setCurrentIndex(step);
}

void SetupView::leaveColorPage() {
    if (!AccentController::instance()->choose(accent().id))
        emit saveFailed();
    // Players who already signed in only needed to see the color page.
    if (account->isSignedIn())
        emit finished();
    else
        showPage(SignIn);
}
