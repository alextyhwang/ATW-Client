#include "crashdialog.h"

#include <QClipboard>
#include <QGuiApplication>
#include <QHBoxLayout>
#include <QLabel>
#include <QPushButton>
#include <QVBoxLayout>

#ifdef Q_OS_WIN
#include <windows.h>
#endif

namespace {
constexpr int kIcon = 48, kGap = 12;
}

CrashDialog::CrashDialog(const Words& words, std::function<QString()> report, std::function<bool()> switchOff, QWidget* parent)
    : SetupDialog(QStringLiteral("Minecraft stopped"), words.sentence, parent) {
    setWindowTitle(QStringLiteral("Minecraft stopped"));
    if (!words.mod.isEmpty()) {
        QLabel* icon = new QLabel();
        icon->setFixedSize(kIcon, kIcon);
        icon->setPixmap(words.icon);
        icon->setScaledContents(true);
        QLabel* name = new QLabel(fontMetrics().elidedText(words.mod, Qt::ElideRight, 380));
        name->setObjectName(QStringLiteral("modName"));
        name->setTextFormat(Qt::PlainText);
        QLabel* about = new QLabel();
        about->setObjectName(QStringLiteral("setupStatus"));
        about->setTextFormat(Qt::PlainText);
        about->setText(about->fontMetrics().elidedText(words.about, Qt::ElideMiddle, 400));
        QVBoxLayout* lines = new QVBoxLayout();
        lines->setSpacing(1);
        lines->addStretch();
        lines->addWidget(name);
        lines->addWidget(about);
        lines->addStretch();
        QHBoxLayout* row = new QHBoxLayout();
        row->setSpacing(kGap);
        row->addWidget(icon);
        row->addLayout(lines, 1);
        content->addLayout(row);
    }
    QLabel* advice = new QLabel(words.advice);
    advice->setObjectName(QStringLiteral("setupBody"));
    advice->setTextFormat(Qt::PlainText);
    advice->setWordWrap(true);
    content->addWidget(advice);

    QPushButton* copy = button(QStringLiteral("Copy report"), false);
    connect(copy, &QPushButton::clicked, this, [this, report]() {
        QGuiApplication::clipboard()->setText(report());
        setStatus(QStringLiteral("Copied, without names, addresses and sign-in. Paste it where you ask for help."));
    });
    leading->addWidget(copy);

    const bool another = words.without || words.onlyOurs;
    QPushButton* again = button(QStringLiteral("Try again"), !another);
    connect(again, &QPushButton::clicked, this, [this]() { choose(Answer::Again); });
    trailing->addWidget(again);
    if (another) {
        QPushButton* start = button(!words.without ? QStringLiteral("Start with ATW's mods only")
                                    : words.without == 1 ? QStringLiteral("Start without it") : QStringLiteral("Start without them"), true);
        connect(start, &QPushButton::clicked, this, [this, switchOff, off = words.without > 0]() {
            if (!off)
                return choose(Answer::OnlyOurs);
            if (!switchOff())
                return setStatus(QStringLiteral("It could not be switched off. Check that the ATW folder is writable."), true);
            choose(Answer::Without);
        });
        // The long one has no room beside the others.
        if (words.without)
            trailing->addWidget(start);
        else
            content->addWidget(start);
        start->setFocus();
    }
}

void CrashDialog::choose(Answer answer) {
    chosen = answer;
    accept();
}

void CrashDialog::showEvent(QShowEvent* event) {
    SetupDialog::showEvent(event);
#ifdef Q_OS_WIN
    // The game had the screen until now, and Windows does not let this program take it. In front once is
    // enough; it does not stay above what the player does next.
    const HWND window = HWND(winId());
    for (const HWND place : {HWND_TOPMOST, HWND_NOTOPMOST})
        SetWindowPos(window, place, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
#else
    raise();
    activateWindow();
#endif
}
