#include "accountplate.h"

#include <QEnterEvent>
#include <QFontMetrics>
#include <QKeyEvent>
#include <QMouseEvent>
#include <QPainter>
#include <QTimer>
#include <QVariantAnimation>
#include <QWheelEvent>
#ifdef Q_OS_MACOS
#include <QDir>
#include <QFileInfo>
#include <QProcess>
#include "auth/passwordpipe.h"
#include "util/fs.h"
#endif

#include "auth/accountsession.h"
#include "auth/passworddialog.h"
#include "auth/signindialog.h"
#include "config/config.h"
#include "core/look/facestore.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/hover.h"
#include "gui/widgets/smoothscroll.h"
#include "launch/launchshow.h"

#include <algorithm>

using namespace AtwTheme;

namespace {
constexpr int kFace = 31;       // height of a raised face; the edge hangs below it
constexpr int kEdge = 3;
constexpr int kRoom = 2;        // around the button, to grow into under the pointer
constexpr int kStep = kFace + kEdge + 4;
constexpr int kHead = 24;
constexpr int kLeft = 8;        // of the head
constexpr int kText = kLeft + kHead + 9;
constexpr int kCross = 30;      // the remove button's width
constexpr int kMost = 9;        // accounts shown at once; the wheel reaches the rest
constexpr int kFadeMs = 120;
constexpr int kPanel = 4;       // around the rows

// The game's icons, see Icon.java.
const char* const kDown[] = {"###......###", "###......###", "#####..#####", "..###..###..", "..########..", "....####....", "....####...."};

void drawCells(QPainter& painter, const char* const* rows, int count, const QPointF& topLeft, qreal cell, const QColor& color) {
    for (int y = 0; y < count; ++y)
        for (int x = 0; rows[y][x]; ++x)
            if (rows[y][x] == '#')
                painter.fillRect(QRectF(topLeft.x() + x * cell, topLeft.y() + y * cell, cell, cell), color);
}

Surface question() {
    Surface surface;
    surface.top = QColor(0xFF7676);
    surface.middle = QColor(0xD84747);
    surface.bottom = QColor(0x762F2F);
    surface.edge = QColor(0x4A2020);
    surface.glow = QColor(0xFF, 0xC8, 0xC8, 0x46);
    return surface;
}

void words(QPainter& painter, const QString& text, qreal x, qreal top, const QColor& color) {
    const QFontMetricsF metrics(painter.font());
    const QPointF baseline(x, top + (kFace + metrics.ascent()) / 2);
    painter.setPen(QColor(0x17, 0x17, 0x1F, 0xBA));
    painter.drawText(baseline + QPointF(0, 2), text);
    painter.setPen(color);
    painter.drawText(baseline, text);
}

int textWidth(const QString& text) { return QFontMetrics(AtwTheme::font()).horizontalAdvance(text); }
}

// Empty while it is asked for; the unknown one only when none came.
void AccountPlate::head(QPainter& painter, QWidget* on, const QString& uuid, qreal left, qreal top) {
    const QRectF frame(left, top + (kFace - kHead) / 2.0, kHead, kHead), inside = frame.adjusted(1, 1, -1, -1);
    const QImage face = uuid.isEmpty() ? QImage() : faces->face(uuid);
    const bool coming = face.isNull() && faces->asking(uuid);
    soon.expect(coming || std::any_of(accounts.begin(), accounts.end(), [this](const auto& each) { return faces->asking(each.uuid) && faces->face(each.uuid).isNull(); }));
    painter.fillRect(frame, QColor(0x15151F));
    painter.setRenderHint(QPainter::SmoothPixmapTransform, false);
    static const QImage unknown(QStringLiteral(":/res/mod-icons/avatar.png"));
    if (!coming)
        painter.drawImage(inside, face.isNull() ? unknown : face);
    else if (soon.shows())
        Skeleton::paint(painter, on, inside, QColor(Color::Body));
}

// ---- The list ----

// Covers the window's frame, so that a click anywhere else closes it.
class AccountMenu : public QWidget {
public:
    AccountMenu(AccountPlate* plate, QWidget* frame) : QWidget(frame), plate(plate) {
        setAttribute(Qt::WA_DeleteOnClose);
        setMouseTracking(true);
        setFocusPolicy(Qt::StrongFocus);
        setAccessibleName(QStringLiteral("Accounts"));
        setGeometry(frame->rect());
        origin = plate->mapTo(frame, QPoint(kRoom, kRoom + kFace + kEdge + 4 + kPanel));
        int widest = qMax(textWidth(QStringLiteral("Add account")), questionWidth());
        for (const AccountStore::AccountInfo& account : plate->accounts)
            widest = qMax(widest, textWidth(account.name) + kCross);
        wide = qMax(plate->width(), kText + widest + 12);
        QObject::connect(plate->faces, &FaceStore::changed, this, QOverload<>::of(&QWidget::update));
        fade = new QVariantAnimation(this);
        fade->setDuration(kFadeMs);
        fade->setStartValue(0.0);
        fade->setEndValue(1.0);
        fade->setEasingCurve(QEasingCurve::OutCubic);
        QObject::connect(fade, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
            shown = value.toReal();
            update();
        });
        if (LaunchShow::reducedMotion())
            shown = 1;
        else
            fade->start();
        show();
        raise();
        setFocus(Qt::PopupFocusReason);
    }

protected:
    // A row, and the part of it: 0 the row itself, 1 the cross or No, 2 Yes.
    struct Spot {
        int row = -1, part = 0;
        bool operator==(const Spot& other) const { return row == other.row && part == other.part; }
    };

    int visibleAccounts() const { return qMin<int>(kMost, plate->accounts.size()); }
    // Accounts from first on, then "Add account".
    int rows() const { return visibleAccounts() + 1; }
    bool addRow(int row) const { return row == visibleAccounts(); }
    const AccountStore::AccountInfo& account(int row) const { return plate->accounts[first + row]; }
    QRect rowRect(int row) const { return {origin.x(), origin.y() + row * kStep, wide, kFace}; }
    static int answer(const char* text) { return textWidth(QLatin1String(text)) + 20; }
    static int questionWidth() { return textWidth(QStringLiteral("Remove?")) + 10 + answer("Yes") + answer("No"); }
    bool asks(int row) const { return !addRow(row) && !asking.isEmpty() && account(row).localId == asking; }

    Spot spotAt(const QPoint& at) const {
        for (int row = 0; row < rows(); ++row) {
            const QRect r = rowRect(row).adjusted(0, 0, 0, kEdge);
            if (!r.contains(at))
                continue;
            const int fromRight = r.right() + 1 - at.x();
            if (asks(row))
                return {row, fromRight <= answer("No") ? 1 : fromRight <= answer("No") + answer("Yes") ? 2 : 0};
            return {row, !addRow(row) && fromRight <= kCross ? 1 : 0};
        }
        return {};
    }

    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        painter.setOpacity(shown);
        painter.translate(0, -5 * (1 - shown));
        painter.setFont(AtwTheme::font());
        // A panel under the whole list with a soft shadow: it lies over other buttons.
        const QRect all = rowRect(0).united(rowRect(rows() - 1)).adjusted(0, 0, 0, kEdge);
        for (int i = 6; i > 0; --i)
            painter.fillRect(all.adjusted(-kPanel - i, -kPanel - i + 3, kPanel + i, kPanel + i + 3), QColor(7, 6, 18, 20));
        painter.fillRect(all.adjusted(-kPanel, -kPanel, kPanel, kPanel), QColor(0x1B1B1E));
        for (int row = 0; row < rows(); ++row)
            paintRow(painter, row);
        if (plate->accounts.size() > kMost) {
            const QRect bar(origin.x() + wide + 5, rowRect(0).top(), 5, kMost * kStep - 4);
            painter.fillRect(bar, QColor(0x19191D));
            const int thumb = bar.height() * kMost / int(plate->accounts.size());
            painter.fillRect(QRect(bar.left(), bar.top() + (bar.height() - thumb) * first / int(plate->accounts.size() - kMost), 5, thumb), tint(Color::Accent));
        }
    }

    void paintRow(QPainter& painter, int row) {
        const QRect r = rowRect(row);
        if (asks(row)) {
            paintSurface(painter, r, question(), kEdge);
            plate->head(painter, this, account(row).uuid, r.left() + kLeft, r.top());
            words(painter, QStringLiteral("Remove?"), r.left() + kText, r.top(), QColor(0xF7F8FB));
            const int no = r.right() + 1 - answer("No"), yes = no - answer("Yes");
            for (const auto& [left, text, part] : {std::tuple{yes, "Yes", 2}, std::tuple{no, "No", 1}}) {
                painter.fillRect(QRect(left, r.top(), answer(text), kFace), QColor(255, 255, 255, hot == Spot{row, part} ? 72 : 24));
                painter.fillRect(QRect(left, r.top(), 1, kFace), QColor(0, 0, 0, 64));
                words(painter, QLatin1String(text), left + 10, r.top(), QColor(0xF7F8FB));
            }
            return;
        }
        const bool current = !addRow(row) && account(row).current, over = hot == Spot{row, 0} && !current;
        const int sink = over && pressed ? 2 : 0;
        Surface surface = current ? selectedTabSurface() : plainSurface(over ? 0.10 : 0);
        paintSurface(painter, r.translated(0, sink), surface, kEdge - sink);
        const QColor ink(current || over ? 0xFFFFFF : 0xE8E9EE);
        if (addRow(row)) {
            const QPoint middle(r.left() + kLeft + kHead / 2, r.top() + sink + kFace / 2 + 1);
            painter.fillRect(QRect(middle.x() - 6, middle.y() - 2, 12, 4), ink);
            painter.fillRect(QRect(middle.x() - 2, middle.y() - 6, 4, 12), ink);
            words(painter, QStringLiteral("Add account"), r.left() + kText, r.top() + sink, ink);
            return;
        }
        plate->head(painter, this, account(row).uuid, r.left() + kLeft, r.top() + sink);
        words(painter, account(row).name, r.left() + kText, r.top() + sink, ink);
        const bool onCross = hot == Spot{row, 1};
        if (onCross)
            painter.fillRect(QRect(r.right() + 1 - kCross, r.top(), kCross, kFace), QColor(255, 255, 255, 36));
        paintGlyph(painter, Glyph::CloseCross, QRectF(r.right() + 1 - kCross / 2 - 5, r.top() + sink + (kFace - 10) / 2, 10, 10),
                   QColor(onCross || current ? 0xFFFFFF : 0xBDBDC4));
    }

    void setHot(const Spot& spot) {
        if (hot == spot)
            return;
        hot = spot;
        const bool acts = spot.row >= 0 && (addRow(spot.row) || spot.part != 0 || (!account(spot.row).current && !asks(spot.row)));
        setCursor(acts ? Qt::PointingHandCursor : Qt::ArrowCursor);
        setToolTip(spot.row >= 0 && !addRow(spot.row) && !asks(spot.row) && spot.part == 1 ? QStringLiteral("Remove account") : QString());
        update();
    }

    void mouseMoveEvent(QMouseEvent* event) override { setHot(spotAt(event->position().toPoint())); }

    void mousePressEvent(QMouseEvent* event) override {
        const Spot spot = spotAt(event->position().toPoint());
        setHot(spot);
        if (spot.row < 0) {
            plate->closeMenu();
            return;
        }
        pressed = event->button() == Qt::LeftButton;
        update();
    }

    void mouseReleaseEvent(QMouseEvent* event) override {
        const Spot spot = spotAt(event->position().toPoint());
        const bool click = pressed && spot == hot && event->button() == Qt::LeftButton;
        pressed = false;
        update();
        if (click)
            trigger(spot);
    }

    // "No" appears where the cross was, so the second click of a double click must not answer.
    void mouseDoubleClickEvent(QMouseEvent*) override {}

    void wheelEvent(QWheelEvent* event) override {
        event->accept();
        const int rows = SmoothScroll::rows(event, kStep, turned);
        if (!rows)
            return;
        first = qBound(0, first - rows, qMax(0, int(plate->accounts.size()) - kMost));
        asking.clear();
        setHot(spotAt(event->position().toPoint()));
        update();
    }

    void keyPressEvent(QKeyEvent* event) override {
        switch (event->key()) {
        case Qt::Key_Escape:
            plate->closeMenu();
            plate->setFocus(Qt::PopupFocusReason);
            return;
        case Qt::Key_Down:
        case Qt::Key_Up:
            setHot({qBound(0, hot.row + (event->key() == Qt::Key_Down ? 1 : -1), rows() - 1), 0});
            return;
        case Qt::Key_Delete:
            if (hot.row >= 0 && !addRow(hot.row))
                trigger({hot.row, 1});
            return;
        case Qt::Key_Left:
        case Qt::Key_Right:
            if (hot.row >= 0 && asks(hot.row))
                setHot({hot.row, event->key() == Qt::Key_Left ? 2 : 1});
            return;
        case Qt::Key_Return:
        case Qt::Key_Enter:
        case Qt::Key_Space:
            if (hot.row >= 0)
                trigger(hot);
            return;
        default:
            QWidget::keyPressEvent(event);
        }
    }

    void trigger(const Spot& spot) {
        AccountPlate* owner = plate;
        if (addRow(spot.row)) {
            owner->closeMenu();
            owner->signIn();
            return;
        }
        const QString id = account(spot.row).localId;
        if (asks(spot.row)) {
            if (spot.part == 0)
                return;
            if (spot.part == 1) {
                asking.clear();
                hot = {};
                setHot(spot);
                update();
                return;
            }
            owner->closeMenu();
            owner->remove(id);
        } else if (spot.part == 1) {
            asking = id;
            hot = {};
            setHot(spot);
            update();
        } else if (!account(spot.row).current) {
            owner->closeMenu();
            owner->choose(id);
        }
    }

private:
    AccountPlate* plate;
    QVariantAnimation* fade;
    QPoint origin;
    int wide = 0, first = 0;
    double turned = 0;          // of the wheel, not yet a whole row
    qreal shown = 0;
    Spot hot;
    bool pressed = false;
    QString asking;
};

// ---- The plate ----

void AccountPlate::faceNews() {
    update();
    if (menu)
        menu->update();
}

AccountPlate::AccountPlate(const Config& config, QWidget* parent) : QWidget(parent), config(config), faces(new FaceStore(this)), shared(new AccountSession(config.msaClientId, this)), hover(new Hover(this)) {
    setAttribute(Qt::WA_Hover);
    setFocusPolicy(Qt::TabFocus);
    setCursor(Qt::PointingHandCursor);
    setSizePolicy(QSizePolicy::Fixed, QSizePolicy::Fixed);
    connect(faces, &FaceStore::changed, this, QOverload<>::of(&QWidget::update));
    // The first to hear of it, so the others find a session that has forgotten the account before.
    connect(this, &AccountPlate::accountChanged, shared, [this]() { shared->reset(); });
    refresh();
}

QSize AccountPlate::sizeHint() const {
    const QString text = isSignedIn() ? accountName() : QStringLiteral("Sign in");
    return {kText + textWidth(text) + (isSignedIn() ? 31 : 12) + 2 * kRoom, kFace + kEdge + 2 * kRoom};
}

void AccountPlate::refresh() {
    const bool switched = AccountStore::followGame();
    accounts = AccountStore::accounts();
    // A package made from a copied Lunar profile has no file of ours.
    QString name;
    if (accounts.isEmpty() && AccountStore::hasUsableLunarAccount(&name)) {
        MinecraftAccount session;
        AccountStore::lunarSession(session);
        accounts.append({QString(), name, session.uuid, true});
    }
    setAccessibleName(isSignedIn() ? QStringLiteral("Account: ") + accountName() : QStringLiteral("Sign in"));
    setFixedSize(sizeHint());
    update();
    emit refreshed();
    if (switched)
        emit accountChanged();
}

void AccountPlate::setPlaying(bool now) {
    playing = now;
    if (playing)
        closeMenu();
}

void AccountPlate::closeMenu() {
    if (!menu)
        return;
    AccountMenu* closing = menu;
    menu = nullptr;
    closing->hide();
    closing->deleteLater();
    update();
}

void AccountPlate::activate() {
    if (menu)
        return closeMenu();
    if (playing) {
        emit message(QStringLiteral("Switch accounts in the game while it runs."), false);
        return;
    }
    refresh();
    if (!isSignedIn())
        return signIn();
    menu = new AccountMenu(this, window()->findChild<QWidget*>(QStringLiteral("windowFrame")));
    update();
}

void AccountPlate::choose(const QString& localId) {
    QString error;
    const bool done = AccountStore::makeCurrent(localId, &error);
    refresh();
    if (!done)
        return emit message(QStringLiteral("Couldn't switch accounts. ") + error, true);
    AccountStore::log(QStringLiteral("Switched to %1.").arg(accountName()));
    emit accountChanged();
}

void AccountPlate::remove(const QString& localId) {
    const QString before = isSignedIn() ? accounts.first().localId : QString();
    // The copied Lunar profile has no id of ours; it can only be cleared as a whole.
    const bool done = localId.isEmpty() ? (AccountStore::signOut(), true) : AccountStore::remove(localId);
    refresh();
    if (!done)
        emit message(QStringLiteral("Couldn't remove the account. Check that the ATW folder is writable."), true);
    if (!isSignedIn() || accounts.first().localId != before)
        emit accountChanged();
}

void AccountPlate::promptSignInIfSignedOut() {
    refresh();
    if (!isSignedIn())
        signIn();
}

void AccountPlate::signIn() {
#ifdef Q_OS_MACOS
    startAccountProgram();
#else
    const bool expired = shared->known() && shared->status() == AccountSession::Status::Expired;
    const bool done = signInAccount(config.msaClientId, window(), shared->password(),
                                    expired ? QStringLiteral("Your sign-in has run out.") : QString());
    refresh();
    if (done)
        emit accountChanged();
#endif
}

void AccountPlate::signedInElsewhere() {
    refresh();
    emit accountChanged();
}

AccountPlate::Unlocked AccountPlate::unlock(bool allowOffline) {
    if (asking)
        return Unlocked::No;
    asking = true;
    PasswordDialog dialog(PasswordDialog::Mode::Unlock, allowOffline, window());
    connect(dialog.panel(), &PasswordPanel::submitted, shared, &AccountSession::unlock);
    connect(shared, &AccountSession::changed, &dialog, [this, &dialog]() {
        // An answer to an earlier question may still come in.
        if (!dialog.panel()->waits() || shared->status() == AccountSession::Status::Locked)
            return;
        if (shared->last().opened())
            dialog.right(shared->last().kept != AccountWork::Kept::No);
        else if (shared->status() == AccountSession::Status::WrongPassword)
            dialog.panel()->wrong();
        else
            dialog.panel()->problem(QStringLiteral("Your sign-in could not be opened. ") + shared->last().why);
    });
    const bool done = dialog.exec() == QDialog::Accepted;
    asking = false;
    if (!done)
        return Unlocked::No;
    if (dialog.choice() == PasswordDialog::Choice::Offline)
        return Unlocked::Offline;
    if (dialog.choice() == PasswordDialog::Choice::Password)
        return Unlocked::Yes;
#ifdef Q_OS_MACOS
    // Its own window goes on from there, and accountChanged() tells how it ended.
    startAccountProgram(true);
    return Unlocked::No;
#else
    if (!signInAnew(config.msaClientId, window()))
        return Unlocked::No;
    refresh();
    emit accountChanged();
    return Unlocked::Yes;
#endif
}

void AccountPlate::setPassword() {
    if (protecting || (shared->needsPassword() && unlock() != Unlocked::Yes))
        return refresh();
    PasswordDialog dialog(PasswordDialog::Mode::Create, false, window());
    if (dialog.exec() == QDialog::Accepted)
        protect(dialog.password(), dialog.remember());
    else
        refresh();
}

void AccountPlate::dropPassword() {
    if (protecting || (shared->needsPassword() && unlock() != Unlocked::Yes))
        return refresh();
    // Somebody who forgot it has signed in anew, and there is none any more.
    if (AccountStore::isPasswordProtected())
        protect(QString(), false);
}

void AccountPlate::protect(const QString& password, bool remember) {
    protecting = true;
    auto* waits = new QObject(this);
    connect(shared, &AccountSession::changed, waits, [this, waits, password]() {
        // Errands that were on their way are answered first.
        const AccountWork::Answer now = shared->last();
        if (!now.protects)
            return;
        protecting = false;
        shared->disconnect(waits);
        waits->deleteLater();
        refresh();
        if (!now.opened()) {
            emit message(QStringLiteral("The password could not be changed. Your sign-in is as it was."), true);
            return shared->open();
        }
        emit message(password.isEmpty() ? QStringLiteral("Your sign-in opens only on this computer now.")
                     : now.kept == AccountWork::Kept::No ? PasswordPanel::notKept() : QStringLiteral("Your password opens your sign-in on any computer now."), false);
    });
    shared->protect(password, remember);
}

bool AccountPlate::event(QEvent* event) {
    // Back in the launcher after copying a saved sign-in from another computer into its folder.
    if (event->type() == QEvent::WindowActivate && !isSignedIn() && !AccountStore::accounts().isEmpty())
        signedInElsewhere();
    return QWidget::event(event);
}

void AccountPlate::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    painter.setFont(AtwTheme::font());
    const int width = this->width() - 2 * kRoom;
    const QRectF rest(kRoom, kRoom, width, kFace + kEdge);
    hover->grow(painter, rest, kRoom);
    painter.translate(rest.topLeft());
    paintSurface(painter, QRectF(0, 0, width, kFace), plainSurface(menu ? 0.10 : 0), kEdge);
    head(painter, this, isSignedIn() ? accounts.first().uuid : QString(), kLeft, 0);
    const QColor ink(menu ? 0xFFFFFF : 0xE8E9EE);
    words(painter, isSignedIn() ? accountName() : QStringLiteral("Sign in"), kText, 0, ink);
    if (isSignedIn())
        drawCells(painter, kDown, 7, QPointF(width - 21, 13), 1, ink);
    if (hasFocus() && window()->testAttribute(Qt::WA_KeyboardFocusChange)) {
        painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 140), 1));
        painter.drawRect(QRect(2, 2, width - 5, kFace - 5));
    }
}

void AccountPlate::mousePressEvent(QMouseEvent* event) {
    if (event->button() == Qt::LeftButton)
        activate();
}

void AccountPlate::keyPressEvent(QKeyEvent* event) {
    if (event->key() == Qt::Key_Return || event->key() == Qt::Key_Enter || event->key() == Qt::Key_Space || event->key() == Qt::Key_Down)
        activate();
    else
        QWidget::keyPressEvent(event);
}

void AccountPlate::focusInEvent(QFocusEvent* event) {
    QWidget::focusInEvent(event);
    update();
}

void AccountPlate::focusOutEvent(QFocusEvent* event) {
    QWidget::focusOutEvent(event);
    update();
}

#ifdef Q_OS_MACOS
// atw-launch owns sign-in on the Mac: Keychain access stays under one program.
void AccountPlate::startAccountProgram(bool anew) {
    if (accountProcess)
        return;
    const QString root = QFileInfo(FS::getPackageRoot()).canonicalFilePath();
    const QString path = QDir(root).filePath(QStringLiteral("atw-launch.app/Contents/MacOS/atw-launch"));
    const QFileInfo executable(path);
    if (root.isEmpty() || !executable.isFile() || !executable.isExecutable()
            || executable.isSymLink() || executable.canonicalFilePath() != path)
        return emit message(QStringLiteral("The packaged account launcher is missing or invalid. Repair the ATW Client installation."), true);
    QProcess* process = accountProcess = new QProcess(this);
    connect(process, &QProcess::errorOccurred, this, [this, process](QProcess::ProcessError error) {
        if (error != QProcess::FailedToStart)
            return;
        accountProcess = nullptr;
        process->deleteLater();
        emit message(QStringLiteral("Could not open the account launcher. ") + process->errorString(), true);
    });
    connect(process, qOverload<int, QProcess::ExitStatus>(&QProcess::finished), this, [this, process](int code, QProcess::ExitStatus status) {
        accountProcess = nullptr;
        process->deleteLater();
        refresh();
        // Closing the sign-in window is a normal choice, not a failure.
        if (status == QProcess::NormalExit && code == 0)
            emit accountChanged();
    });
    process->setProgram(path);
    QStringList arguments{anew ? QStringLiteral("--sign-in-anew") : QStringLiteral("--sign-in")};
    if (!anew && !shared->password().isEmpty()) {
        // It needs the master password too, and nobody types it twice.
        PasswordPipe* pipe = new PasswordPipe(shared->password(), this);
        arguments << QStringLiteral("--password-from") << pipe->name();
        connect(process, &QProcess::started, pipe, [pipe, process]() { pipe->answer(process->processId()); });
    }
    process->setArguments(arguments);
    process->setWorkingDirectory(root);
    process->start();
}
#endif
