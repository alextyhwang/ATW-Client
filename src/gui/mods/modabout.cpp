#include "modabout.h"

#include <QHBoxLayout>
#include <QLabel>
#include <QLineEdit>
#include <QPainter>
#include <QPushButton>
#include <QScrollArea>
#include <QVBoxLayout>

namespace {
constexpr int kIcon = 48;   // as in the list

QLabel* text(const QString& words, const char* style) {
    QLabel* label = new QLabel(words);
    label->setObjectName(QLatin1String(style));
    label->setTextFormat(Qt::PlainText);
    label->setWordWrap(true);
    return label;
}

// As wide as the page, in its own proportions.
class Picture : public QWidget {
public:
    explicit Picture(const QString& file) : picture(file) {
        QSizePolicy policy(QSizePolicy::Expanding, QSizePolicy::Preferred);
        policy.setHeightForWidth(true);
        setSizePolicy(policy);
    }

    bool hasHeightForWidth() const override { return true; }
    int heightForWidth(int width) const override { return picture.isNull() ? 0 : width * picture.height() / picture.width(); }
    QSize sizeHint() const override { return {320, heightForWidth(320)}; }

protected:
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        painter.setRenderHint(QPainter::SmoothPixmapTransform);
        painter.drawPixmap(rect(), picture);
    }

private:
    QPixmap picture;
};
}

ModAbout::ModAbout(QWidget* parent) : QWidget(parent) {
    icon = new QLabel();
    icon->setFixedSize(kIcon, kIcon);
    name = text(QString(), "modName");
    line = text(QString(), "setupStatus");
    back = new QPushButton(QStringLiteral("Back"));
    back->setCursor(Qt::PointingHandCursor);
    connect(back, &QPushButton::clicked, this, &ModAbout::closed);
    remove = new QPushButton(QStringLiteral("Remove"));
    remove->setCursor(Qt::PointingHandCursor);
    connect(remove, &QPushButton::clicked, this, &ModAbout::removed);

    QVBoxLayout* words = new QVBoxLayout();
    words->setSpacing(5);
    words->addStretch();
    words->addWidget(name);
    words->addWidget(line);
    words->addStretch();
    QHBoxLayout* header = new QHBoxLayout();
    header->setSpacing(14);
    header->addWidget(icon);
    header->addLayout(words, 1);
    header->addWidget(remove, 0, Qt::AlignVCenter);
    header->addWidget(back, 0, Qt::AlignVCenter);

    scroll = new QScrollArea();
    scroll->setWidgetResizable(true);
    scroll->setFrameShape(QFrame::NoFrame);
    scroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    scroll->setObjectName(QStringLiteral("modAbout"));

    QVBoxLayout* layout = new QVBoxLayout(this);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->setSpacing(12);
    layout->addLayout(header);
    layout->addWidget(scroll, 1);
}

void ModAbout::show(const QPixmap& picture, const ModTexts::Text& about, const Own& own) {
    icon->setPixmap(picture.scaled(kIcon, kIcon));
    name->setText(about.name);
    line->setText(about.line);
    remove->setVisible(own.removable);

    QWidget* page = new QWidget();
    page->setObjectName(QStringLiteral("modAboutPage"));
    QVBoxLayout* layout = new QVBoxLayout(page);
    layout->setContentsMargins(0, 0, 8, 0);
    layout->setSpacing(5);
    if (!about.picture.isEmpty()) {
        layout->addWidget(new Picture(about.picture));
        layout->addSpacing(9);
    }
    for (const ModTexts::Part& part : about.parts) {
        if (!part.head.isEmpty())
            layout->addWidget(text(part.head, "setupStatus"));
        layout->addWidget(text(part.text, "modText"));
        layout->addSpacing(9);
    }
    if (own.agent) {
        layout->addWidget(text(QStringLiteral("Option"), "setupStatus"));
        QLineEdit* option = new QLineEdit(own.option);
        option->setPlaceholderText(QStringLiteral("None"));
        option->setAccessibleName(QStringLiteral("Option"));
        connect(option, &QLineEdit::textEdited, this, &ModAbout::optionChanged);
        layout->addWidget(option);
    }
    layout->addStretch();
    scroll->setWidget(page);    // deletes the one before
    QWidget::show();
    back->setFocus(Qt::OtherFocusReason);
}
