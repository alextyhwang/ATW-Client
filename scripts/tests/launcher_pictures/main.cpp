// Opens the launcher's real window without a screen, clicks through it and saves a picture of each page.
// launcher_pictures.exe OUT; built and run by run.py.
#include <QAbstractButton>
#include <QApplication>
#include <QDir>
#include <QElapsedTimer>
#include <QPainter>
#include <QTabBar>
#include <QTimer>

#include "gui/mainwindow.h"
#include "gui/style/atwtheme.h"

int main(int argc, char* argv[]) {
    QApplication app(argc, argv);
    QApplication::setApplicationName(QStringLiteral("atw-config"));
    AtwTheme::installApplicationTheme(app);
    MainWindow window;
    window.show();
    window.resize(608, 785);
    // Questions such as signing in would wait for an answer.
    QTimer closer;
    QObject::connect(&closer, &QTimer::timeout, []() {
        if (QWidget* dialog = QApplication::activeModalWidget())
            dialog->close();
    });
    closer.start(5);

    int missing = 0;
    auto settle = [](int ms) {
        QElapsedTimer clock;
        clock.start();
        while (clock.elapsed() < ms)
            QApplication::processEvents(QEventLoop::ExcludeUserInputEvents, 10);
        QApplication::sendPostedEvents(nullptr, QEvent::DeferredDelete);
    };
    auto picture = [&](const QString& name) {
        settle(700);     // pictures arrive from another thread and fade in
        const qreal ratio = window.devicePixelRatioF();      // QT_SCALE_FACTOR=1.5 shows what 150 % does to the letters
        QImage image((QSizeF(window.size()) * ratio).toSize(), QImage::Format_RGB32);
        image.setDevicePixelRatio(ratio);
        image.fill(QColor(0x1a, 0x1c, 0x22));
        QPainter painter(&image);
        window.render(&painter);
        painter.end();
        image.save(QDir(QString::fromLocal8Bit(argv[1])).filePath(name + QStringLiteral(".png")));
    };
    auto click = [&](const QString& name) {
        for (QAbstractButton* button : window.findChildren<QAbstractButton*>())
            if (button->isVisible() && (button->objectName() == name || button->accessibleName().startsWith(name) || button->text() == name))
                return button->click();
        qWarning("There is no %s", qPrintable(name));
        ++missing;
    };
    auto tabs = window.findChild<QTabBar*>(QStringLiteral("mainTabBar"));

    picture(QStringLiteral("game"));
    for (int i = 1; tabs && i < tabs->count(); ++i) {
        const QString title = tabs->tabText(i).toLower();
        // Skin starts Java, which this package does not have, and Packs lists what lies on this computer.
        if (title == QLatin1String("skin") || title == QLatin1String("packs"))
            continue;
        tabs->setCurrentIndex(i);
        picture(title);
    }
    tabs->setCurrentIndex(0);
    click(QStringLiteral("versionStrip"));
    picture(QStringLiteral("versions"));
    click(QStringLiteral("Minecraft 1.21,"));
    picture(QStringLiteral("versions-ready"));
    click(QStringLiteral("Minecraft 26.3,"));
    click(QStringLiteral("launchButton"));
    picture(QStringLiteral("versions-loading"));
    click(QStringLiteral("Done"));
    picture(QStringLiteral("game-loading"));
    return missing;
}
