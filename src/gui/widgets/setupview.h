//
// First-run pages shown in the launcher frame: color, sign-in, ready.
//

#ifndef ATW_GUI_SETUPVIEW_H
#define ATW_GUI_SETUPVIEW_H

#include <QWidget>

class AccountPlate;
class QLabel;
class QPushButton;
class QStackedWidget;

class SetupView : public QWidget {
    Q_OBJECT
public:
    explicit SetupView(AccountPlate* account, QWidget* parent = nullptr);
    void setMemoryText(const QString& text);

signals:
    void finished();
    void launchRequested();
    void saveFailed();

private:
    enum Page { Color, SignIn, Ready };
    QWidget* page(const QString& title, const QString& body, const QList<QWidget*>& content,
                  const QList<QPushButton*>& buttons, Page step);
    void showPage(Page step);
    void leaveColorPage();
    void refreshTile();

    AccountPlate* account;
    QLabel* tile;
    QStackedWidget* pages;
    QLabel* colorValue;
    QLabel* accountValue;
    QLabel* memoryValue;
};

#endif // ATW_GUI_SETUPVIEW_H
