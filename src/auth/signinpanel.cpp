#include "signinpanel.h"

#include <QClipboard>
#include <QDesktopServices>
#include <QGuiApplication>
#include <QHBoxLayout>
#include <QLabel>
#include <QPainter>
#include <QPushButton>
#include <QTimer>
#include <QUrlQuery>
#include <QVBoxLayout>

#include "auth/accountstore.h"
#include "auth/msaauth.h"
#include "auth/passworddialog.h"
#include "core/look/facestore.h"
#include "gui/style/accent.h"
#include "launch/launchshow.h"

namespace {
constexpr int kTop = 96;            // code, face or nothing, always as high
constexpr int kFace = 64;
constexpr int kSeenMs = 1800;       // name and face stay this long before it goes on
const QString kBuy = QStringLiteral("https://www.minecraft.net/get-minecraft");

QPushButton* button(const QString& name) {
    QPushButton* result = new QPushButton();
    if (!name.isEmpty())
        result->setObjectName(name);
    result->setCursor(Qt::PointingHandCursor);
    result->setAutoDefault(false);
    return result;
}
}

SignInPanel::SignInPanel(const QString& clientId, QWidget* parent)
    : QWidget(parent), auth(new MsaAuth(clientId, this)), faces(new FaceStore(this)), clientId(MsaAuth::resolveClientId(clientId)) {
    big = new QLabel();
    big->setObjectName(QStringLiteral("signInBig"));
    big->setAlignment(Qt::AlignCenter);
    big->setFixedHeight(kTop);
    big->setTextInteractionFlags(Qt::TextSelectableByMouse);
    text = new QLabel();
    text->setObjectName(QStringLiteral("setupBody"));
    text->setAlignment(Qt::AlignHCenter | Qt::AlignTop);
    text->setWordWrap(true);
    text->setFixedHeight(62);       // three lines, so that the buttons never move
    primary = button(QStringLiteral("primary"));
    primary->setProperty("tall", true);
    primary->setMinimumWidth(320);
    second = button({});
    third = button({});

    QVBoxLayout* column = new QVBoxLayout(this);
    column->setContentsMargins(0, 0, 0, 0);
    column->setSpacing(12);
    column->addWidget(big);
    column->addWidget(text);
    column->addWidget(primary, 0, Qt::AlignHCenter);
    QHBoxLayout* row = new QHBoxLayout();
    row->setSpacing(10);
    row->addStretch();
    row->addWidget(second);
    row->addWidget(third);
    row->addStretch();
    row->addStrut(38);              // with or without buttons
    column->addLayout(row);

    goOn = new QTimer(this);
    goOn->setSingleShot(true);
    goOn->setInterval(kSeenMs);
    connect(goOn, &QTimer::timeout, this, &SignInPanel::finished);
    beat = new QTimer(this);
    beat->setInterval(180);
    connect(beat, &QTimer::timeout, this, [this]() {
        ++tick;
        update();
    });
    connect(faces, &FaceStore::changed, this, QOverload<>::of(&QWidget::update));

    connect(primary, &QPushButton::clicked, this, [this]() {
        switch (now) {
        case State::Idle:
        case State::Failed: return start();
        case State::Waiting: return openPage();
        case State::Done:
            goOn->stop();
            emit finished();
            return;
        default: return;
        }
    });
    connect(second, &QPushButton::clicked, this, [this]() {
        if (now == State::Failed)
            QDesktopServices::openUrl(QUrl(kBuy));
        else
            QGuiApplication::clipboard()->setText(code);
    });
    connect(third, &QPushButton::clicked, this, &SignInPanel::cancel);

    connect(auth, &MsaAuth::deviceCode, this, [this](const QString& userCode, const QUrl& uri) {
        code = userCode;
        page = pageFor(uri, userCode);
        openPage();
        turn(State::Waiting, QStringLiteral("Your browser asks you to sign in. If it wants a code, it is this one, already copied. "
                                            "This page goes on by itself."));
    });
    connect(auth, &MsaAuth::approved, this, [this]() { turn(State::Finishing, QStringLiteral("Almost there")); });
    connect(auth, &MsaAuth::succeeded, this, &SignInPanel::take);
    connect(auth, &MsaAuth::failed, this, [this](const QString& message, bool) {
        AccountStore::log(QStringLiteral("Sign-in failed: ") + message);
        noMinecraft = auth->problem() == MsaAuth::Problem::NoMinecraft;
        QString words = message;
        switch (auth->problem()) {
        case MsaAuth::Problem::Offline: words = QStringLiteral("Microsoft can't be reached. Check your internet connection, then try again."); break;
        case MsaAuth::Problem::Declined: words = QStringLiteral("The sign-in was cancelled in the browser."); break;
        case MsaAuth::Problem::Expired: words = QStringLiteral("That took too long, so the code no longer works. You get a new one."); break;
        case MsaAuth::Problem::NoMinecraft:
            words = QStringLiteral("This account has no Minecraft: Java Edition, or no player name yet. Use another account, or get it at minecraft.net.");
            break;
        default: break;
        }
        turn(State::Failed, words);
    });
    turn(State::Idle, {});
}

QUrl SignInPanel::pageFor(const QUrl& verification, const QString& code) {
    const QString host = verification.host();
    auto below = [&host](const char* domain) { return host == QLatin1String(domain) || host.endsWith(QLatin1Char('.') + QLatin1String(domain)); };
    if (verification.scheme() != QLatin1String("https") || (!below("microsoft.com") && !below("live.com") && !below("microsoftonline.com")))
        return QUrl(QStringLiteral("https://www.microsoft.com/link"));
    // Microsoft's page fills in a code that comes with the address. One that does not know it asks for the code as ever.
    QUrl page = verification;
    QUrlQuery query(page);
    if (!query.hasQueryItem(QStringLiteral("otc")))
        query.addQueryItem(QStringLiteral("otc"), code);
    page.setQuery(query);
    return page;
}

void SignInPanel::openPage() {
    QGuiApplication::clipboard()->setText(code);
    if (!QDesktopServices::openUrl(page))
        text->setText(QStringLiteral("Open microsoft.com/link in a browser, also on your phone, and type this code."));
}

void SignInPanel::start() {
    goOn->stop();
    turn(State::Preparing, QStringLiteral("One moment"));
    auth->startDeviceLogin();
}

void SignInPanel::cancel() {
    auth->cancel();
    goOn->stop();
    turn(State::Idle, {});
}

void SignInPanel::useMasterPassword(const QString& now, bool keep) {
    password = now;
    remember = keep;
}

void SignInPanel::turn(State state, const QString& words) {
    now = state;
    big->setText(state == State::Waiting ? code : state == State::Done ? QStringLiteral("Hi, %1!").arg(name) : QString());
    big->setProperty("code", state == State::Waiting);
    big->setContentsMargins(state == State::Done ? kFace + 18 : 0, 0, 0, 0);
    text->setText(words);
    const bool busy = state == State::Preparing || state == State::Finishing;
    primary->setText(state == State::Waiting ? QStringLiteral("Open the browser again") : state == State::Done ? QStringLiteral("Continue")
                     : state == State::Failed ? (noMinecraft ? QStringLiteral("Use another account") : QStringLiteral("Try again"))
                     : busy ? QStringLiteral("Signing in") : QStringLiteral("Sign in with Microsoft"));
    primary->setEnabled(!busy);
    second->setText(state == State::Failed ? QStringLiteral("minecraft.net") : QStringLiteral("Copy code"));
    second->setVisible(state == State::Waiting || (state == State::Failed && noMinecraft));
    third->setText(QStringLiteral("Cancel"));
    third->setVisible(busy || state == State::Waiting);
    if ((busy || state == State::Waiting) && !LaunchShow::reducedMotion())
        beat->start();
    else
        beat->stop();
    update();
    if (primary->isEnabled() && isVisible())
        primary->setFocus(Qt::OtherFocusReason);
    emit stateChanged();
}

void SignInPanel::take(const MinecraftAccount& account) {
    // Without a master password the system protects it. A failed file write must never sign out an existing account.
    AccountStore::SavedAccount entry{QString(), clientId, account};
    QString error;
    bool done = AccountStore::add(entry, password, &error);
    if (!done && password.isEmpty()) {
        // This computer has no place for secrets, or it is locked. A password of the player's own does without.
        AccountStore::log(QStringLiteral("The system could not protect the sign-in: ") + error);
        PasswordDialog dialog(PasswordDialog::Mode::Create, false, window());
        if (dialog.exec() == QDialog::Accepted) {
            password = dialog.password();
            remember = dialog.remember();
            done = AccountStore::add(entry, password, &error);
        }
    }
    if (!done) {
        AccountStore::log(QStringLiteral("Sign-in could not be saved: ") + error);
        noMinecraft = false;
        return turn(State::Failed, QStringLiteral("You are signed in, but it could not be saved. ") + error);
    }
    AccountStore::log(QStringLiteral("Signed in as %1.").arg(account.name));
    const bool kept = !password.isEmpty() && remember && AccountStore::rememberPassword(entry.localId, password);
    if (!kept)
        AccountStore::forgetPassword();
    name = account.name;
    uuid = account.uuid;
    faces->face(uuid);
    turn(State::Done, remember && !password.isEmpty() && !kept ? PasswordPanel::notKept() : QStringLiteral("You are signed in."));
    goOn->start();
    emit saved();
}

void SignInPanel::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    const QRect top = big->geometry();
    if (now == State::Waiting) {
        painter.fillRect(top.adjusted(0, 8, 0, -8), QColor(0x1B, 0x1B, 0x1E));
        painter.fillRect(QRect(top.left(), top.bottom() - 10, top.width(), 3), AtwTheme::tint(0x4779D8));
    }
    if (now == State::Done) {
        const int words = big->fontMetrics().horizontalAdvance(big->text());
        const QRect frame(top.center().x() - (words + kFace + 18) / 2, top.center().y() - kFace / 2, kFace, kFace);
        painter.fillRect(frame.adjusted(-2, -2, 2, 2), QColor(0x15, 0x15, 0x1F));
        static const QImage unknown(QStringLiteral(":/res/mod-icons/avatar.png"));
        const QImage face = faces->face(uuid);
        painter.drawImage(frame, face.isNull() ? unknown : face);
    }
    if (now == State::Preparing || now == State::Finishing) {
        // Four squares, one of them lit, as in the loading screen.
        const int lit = tick % 4, left = top.center().x() - 38, y = top.center().y() - 7;
        for (int i = 0; i < 4; ++i)
            painter.fillRect(QRect(left + i * 21, y, 14, 14), i == lit ? AtwTheme::tint(0x76A5FF) : QColor(0x46, 0x46, 0x4B));
    }
}
