//
// The master password. See passworddialog.h.
//

#include "passworddialog.h"

#include <QCoreApplication>
#include <QHBoxLayout>
#include <QKeyEvent>
#include <QLabel>
#include <QPainter>
#include <QPointer>
#include <QPushButton>
#include <QThreadPool>
#include <QVBoxLayout>

#include "auth/accountstore.h"
#include "core/look/facestore.h"
#include "gui/widgets/pixeltoggle.h"

namespace {
constexpr int kMinimumLength = 4;
constexpr int kFace = 48;
constexpr int kTop = 76;        // head and name
#ifdef Q_OS_MACOS
const QString kComputer = QStringLiteral("Mac");
#else
const QString kComputer = QStringLiteral("PC");
#endif
}

// ---- The panel ----

QString PasswordPanel::title(Mode mode) {
    return mode == Mode::Unlock ? QStringLiteral("Welcome back")
        : AccountStore::isPasswordProtected() ? QStringLiteral("Change your master password") : QStringLiteral("Set a master password");
}

QString PasswordPanel::body(Mode mode) {
    return mode == Mode::Unlock ? QStringLiteral("Type your master password to open your sign-in.")
                                : QStringLiteral("One password opens your sign-in on any computer: Windows, Mac or Linux.");
}

QString PasswordPanel::notKept() {
    return QStringLiteral("This %1 can't remember your password, so you type it again next time.").arg(kComputer);
}

PasswordPanel::PasswordPanel(Mode mode, QWidget* parent) : QWidget(parent), mode(mode), faces(new FaceStore(this)) {
    big = new QLabel();
    big->setObjectName(QStringLiteral("signInName"));
    big->setAlignment(Qt::AlignCenter);
    big->setFixedHeight(kTop);
    big->setContentsMargins(kFace + 14, 0, 0, 0);
    big->setVisible(mode == Mode::Unlock);
    showAccount();
    connect(faces, &FaceStore::changed, this, QOverload<>::of(&QWidget::update));

    edit = new BlockPasswordEdit(mode == Mode::Unlock ? QStringLiteral("Master password") : QStringLiteral("New master password"));
    edit->setAccessibleName(QStringLiteral("Master password"));
    if (mode == Mode::Create)
        edit->setShown(true);
    edit->installEventFilter(this);
    setFocusProxy(edit);
    hint = new QLabel();
    hint->setObjectName(QStringLiteral("setupStatus"));
    hint->setWordWrap(true);
    hint->setAlignment(Qt::AlignLeft | Qt::AlignTop);
    hint->setFixedHeight(40);       // two lines, so that nothing moves when there is something to say
    connect(edit, &QLineEdit::textEdited, this, [this]() {
        trouble.clear();
        tell();
    });

    rememberLabel = new QLabel(QStringLiteral("Remember on this ") + kComputer);
    rememberLabel->setObjectName(QStringLiteral("setupBody"));
    rememberBox = new PixelToggle();
    rememberBox->setChecked(true);
    rememberBox->setAccessibleName(rememberLabel->text());
    rememberBox->setToolTip(AccountStore::rememberedWhere());
    QHBoxLayout* row = new QHBoxLayout();
    row->setContentsMargins(0, 0, 0, 0);
    row->addWidget(rememberLabel);
    row->addStretch();
    row->addWidget(rememberBox);

    QVBoxLayout* column = new QVBoxLayout(this);
    column->setContentsMargins(0, 0, 0, 0);
    column->setSpacing(0);
    column->addWidget(big);
    column->addSpacing(mode == Mode::Unlock ? 8 : 0);
    column->addWidget(edit);
    column->addSpacing(8);
    column->addWidget(hint);
    column->addSpacing(4);
    column->addLayout(row);
    tell();
}

void PasswordPanel::showAccount() {
    const QList<AccountStore::AccountInfo> accounts = AccountStore::accounts();
    big->setText(accounts.isEmpty() ? QString() : accounts.first().name);
    uuid = accounts.isEmpty() ? QString() : accounts.first().uuid;
    if (mode == Mode::Unlock)
        faces->face(uuid);
    update();
}

void PasswordPanel::rest() {
    for (QWidget* each : std::initializer_list<QWidget*>{edit, hint, rememberLabel, rememberBox})
        each->hide();
}

bool PasswordPanel::remember() const {
    return rememberBox->isChecked();
}

void PasswordPanel::submit() {
    if (waiting)
        return;
    const QString text = edit->text();
    if (text.isEmpty())
        return problem(QStringLiteral("Type your password first."));
    if (mode == Mode::Create && text.size() < kMinimumLength)
        return problem(QStringLiteral("Use at least %1 characters.").arg(kMinimumLength));
    trouble.clear();
    wait(true);
    emit submitted(text, remember());
}

void PasswordPanel::wrong() {
    problem(QStringLiteral("That is not the right password. Try again."));
}

void PasswordPanel::problem(const QString& text) {
    wait(false);
    trouble = text;
    tell();
    edit->setFocus(Qt::OtherFocusReason);
    edit->selectAll();
}

void PasswordPanel::clear() {
    edit->clear();
    trouble.clear();
    wait(false);
}

void PasswordPanel::wait(bool on) {
    waiting = on;
    edit->setReadOnly(on);
    rememberBox->setEnabled(!on);
    tell();
    emit waitingChanged(on);
}

void PasswordPanel::tell() {
    const bool bad = !trouble.isEmpty();
    edit->setWrong(bad);
    hint->setStyleSheet(bad ? QStringLiteral("color: #FF9C9C;") : caps ? QStringLiteral("color: #E8B65C;") : QString());
    hint->setText(bad ? trouble : caps ? QStringLiteral("Caps Lock is on.")
                  : mode == Mode::Create ? QStringLiteral("If you forget it, you just sign in with Microsoft again.") : QString());
}

// A letter tells whether Caps Lock is on, on every system the same: large without Shift, or small with it.
bool PasswordPanel::eventFilter(QObject* watched, QEvent* event) {
    if (event->type() == QEvent::KeyPress) {
        const auto* key = static_cast<QKeyEvent*>(event);
        const QString text = key->text();
        const bool before = caps;
        if (key->key() == Qt::Key_CapsLock)
            caps = false;       // it went off, or the next letter shows that it is on
        else if (text.size() == 1 && text[0].toUpper() != text[0].toLower())
            caps = text[0].isUpper() != key->modifiers().testFlag(Qt::ShiftModifier);
        if (caps != before)
            tell();
    }
    return QWidget::eventFilter(watched, event);
}

void PasswordPanel::paintEvent(QPaintEvent*) {
    if (mode != Mode::Unlock || uuid.isEmpty())
        return;
    QPainter painter(this);
    const QRect top = big->geometry();
    const int words = big->fontMetrics().horizontalAdvance(big->text());
    const QRect frame(top.center().x() - (words + kFace + 14) / 2, top.center().y() - kFace / 2, kFace, kFace);
    painter.fillRect(frame.adjusted(-2, -2, 2, 2), QColor(0x15, 0x15, 0x1F));
    static const QImage unknown(QStringLiteral(":/res/mod-icons/avatar.png"));
    const QImage face = faces->face(uuid);
    painter.drawImage(frame, face.isNull() ? unknown : face);
}

// ---- The dialog ----

PasswordDialog::PasswordDialog(Mode mode, bool allowOffline, QWidget* parent)
    : SetupDialog(PasswordPanel::title(mode), PasswordPanel::body(mode), parent), middle(new PasswordPanel(mode)) {
    const bool create = mode == Mode::Create;
    setWindowTitle(create ? QStringLiteral("ATW Client - Master password") : QStringLiteral("ATW Client - Unlock"));
    content->addSpacing(create ? 24 : 12);
    content->addWidget(middle);

    if (!create) {
        forgot = button(QStringLiteral("Forgot it?"), false);
        forgot->setToolTip(QStringLiteral("Sign in with Microsoft again. Your settings stay as they are."));
        connect(forgot, &QPushButton::clicked, this, [this]() { pick(Choice::SignInAgain); });
        leading->addWidget(forgot);
    }
    if (allowOffline) {
        offline = button(QStringLiteral("Play offline"), false);
        offline->setToolTip(QStringLiteral("Start without an account. Online servers will reject you."));
        connect(offline, &QPushButton::clicked, this, [this]() { pick(Choice::Offline); });
        trailing->addWidget(offline);
    }
    const QString act = create ? QStringLiteral("Save") : QStringLiteral("Unlock");
    main = button(act, true);
    connect(main, &QPushButton::clicked, this, [this]() { over ? pick(Choice::Password) : middle->submit(); });
    trailing->addWidget(main);
    connect(middle, &PasswordPanel::waitingChanged, this, [this, act](bool waits) {
        main->setEnabled(!waits);
        main->setText(waits ? QStringLiteral("One moment") : act);
    });
    // A new one is right by itself.
    if (create)
        connect(middle, &PasswordPanel::submitted, this, [this]() { right(); });
    middle->setFocus();
}

void PasswordDialog::checkWith(const std::function<bool(const QString&)>& opens) {
    connect(middle, &PasswordPanel::submitted, this, [this, opens](const QString& password, bool remember) {
        // Turning a password into a key takes a moment on purpose, so not on this thread.
        QPointer<PasswordDialog> self(this);
        QThreadPool::globalInstance()->start([self, opens, password, remember]() {
            const bool good = opens(password);
            QMetaObject::invokeMethod(QCoreApplication::instance(), [self, good, password, remember]() {
                if (!self)
                    return;
                if (!good) {
                    AccountStore::log(QStringLiteral("Master password did not unlock the saved sign-in."));
                    return self->middle->wrong();
                }
                AccountStore::SavedAccount saved;
                AccountStore::load(saved);
                if (!remember)
                    AccountStore::forgetPassword();
                self->right(!remember || AccountStore::rememberPassword(saved.localId, password));
            }, Qt::QueuedConnection);
        });
    });
}

void PasswordDialog::right(bool kept) {
    if (kept)
        return pick(Choice::Password);
    over = true;
    middle->rest();
    for (QPushButton* other : {forgot, offline})
        if (other)
            other->hide();
    setHeading(QStringLiteral("All good"), PasswordPanel::notKept());
    main->setEnabled(true);
    main->setText(QStringLiteral("Continue"));
    main->setFocus(Qt::OtherFocusReason);
}

void PasswordDialog::pick(Choice choice) {
    picked = choice;
    accept();
}
