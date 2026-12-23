//
// Master password dialog. See passworddialog.h.
//

#include "passworddialog.h"

#include <QHBoxLayout>
#include <QLabel>
#include <QPushButton>
#include <QVBoxLayout>

#include "auth/accountstore.h"
#include "gui/widgets/pixeltoggle.h"

namespace {
constexpr int kMinimumLength = 4;
#ifdef Q_OS_MACOS
const QString kComputer = QStringLiteral("Mac");
#else
const QString kComputer = QStringLiteral("PC");
#endif

QString titleFor(PasswordDialog::Mode mode, const QString& name) {
    if (mode == PasswordDialog::Mode::Create)
        return QStringLiteral("Choose a master password");
    return name.isEmpty() ? QStringLiteral("Welcome back") : QStringLiteral("Welcome back, %1").arg(name);
}

QString bodyFor(PasswordDialog::Mode mode) {
    const bool once = AccountStore::canRememberPassword();
    if (mode == PasswordDialog::Mode::Create)
        return once ? QStringLiteral("It protects your saved sign-in. You only type it when you set up ATW on a new %1.").arg(kComputer)
                    : QStringLiteral("It protects your saved sign-in. You type it each time you start the game.");
    return once ? QStringLiteral("Enter your master password to finish setting up this %1. You only do this once.").arg(kComputer)
                : QStringLiteral("Enter your master password to unlock your sign-in.");
}
}

PasswordDialog::PasswordDialog(Mode mode, const QString& accountName, const QString& notice,
                               bool allowOffline, QWidget* parent)
    : SetupDialog(titleFor(mode, accountName), bodyFor(mode), parent), mode(mode) {
    const bool create = mode == Mode::Create;
    setWindowTitle(create ? QStringLiteral("ATW Client - Master password")
                          : QStringLiteral("ATW Client - Unlock"));

    passwordEdit = new BlockPasswordEdit(QStringLiteral("Master password"));
    passwordEdit->setAccessibleName(QStringLiteral("Master password"));
    content->addWidget(passwordEdit);
    if (create) {
        confirmEdit = new BlockPasswordEdit(QStringLiteral("Type it again"));
        confirmEdit->setAccessibleName(QStringLiteral("Type the master password again"));
        content->addWidget(confirmEdit);
    }
    if (AccountStore::canRememberPassword()) {
        QLabel* label = new QLabel(QStringLiteral("Remember on this ") + kComputer);
        label->setObjectName(QStringLiteral("setupBody"));
        rememberBox = new PixelToggle();
        rememberBox->setChecked(true);
        rememberBox->setAccessibleName(QStringLiteral("Remember on this ") + kComputer);
        rememberBox->setToolTip(AccountStore::rememberedWhere());
        QHBoxLayout* row = new QHBoxLayout();
        row->setContentsMargins(0, 4, 0, 0);
        row->addWidget(label);
        row->addStretch();
        row->addWidget(rememberBox);
        content->addLayout(row);
    }
    if (!notice.isEmpty())
        setStatus(notice, true);

    if (!create) {
        QPushButton* signIn = button(QStringLiteral("Forgot it?"), false);
        signIn->setToolTip(QStringLiteral("Sign in with Microsoft again and choose a new master password."));
        connect(signIn, &QPushButton::clicked, this, [this]() { pick(Choice::SignInAgain); });
        leading->addWidget(signIn);
    }
    if (allowOffline) {
        QPushButton* offline = button(QStringLiteral("Play offline"), false);
        offline->setToolTip(QStringLiteral("Start without an account. Online servers will reject you."));
        connect(offline, &QPushButton::clicked, this, [this]() { pick(Choice::Offline); });
        trailing->addWidget(offline);
    }
    QPushButton* main = button(create ? QStringLiteral("Save") : QStringLiteral("Unlock"), true);
    connect(main, &QPushButton::clicked, this, &PasswordDialog::submit);
    trailing->addWidget(main);
    passwordEdit->setFocus();
}

QString PasswordDialog::password() const {
    return passwordEdit->text();
}

bool PasswordDialog::remember() const {
    return rememberBox && rememberBox->isChecked();
}

void PasswordDialog::pick(Choice choice) {
    picked = choice;
    accept();
}

void PasswordDialog::submit() {
    auto fail = [this](const QString& message, BlockPasswordEdit* field) {
        setStatus(message, true);
        field->setFocus();
        field->selectAll();
    };
    const QString text = passwordEdit->text();
    if (text.isEmpty())
        return fail(QStringLiteral("Type your password first."), passwordEdit);
    if (mode == Mode::Create) {
        if (text.size() < kMinimumLength)
            return fail(QStringLiteral("Use at least %1 characters.").arg(kMinimumLength), passwordEdit);
        if (confirmEdit->text().isEmpty()) {
            setStatus(QString());
            return confirmEdit->setFocus();
        }
        if (confirmEdit->text() != text)
            return fail(QStringLiteral("Those two don't match. Try the second one again."), confirmEdit);
    }
    pick(Choice::Password);
}
