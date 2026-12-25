#include "valuefield.h"

#include <QKeyEvent>
#include <QRegularExpression>

#include "gui/style/atwtheme.h"

ValueField::ValueField(QWidget* parent) : QLineEdit(parent) {
    setObjectName(QStringLiteral("value"));
    setAlignment(Qt::AlignRight | Qt::AlignVCenter);
    setFixedSize(96, AtwTheme::Metrics::LabelBlock);
    setToolTip(QStringLiteral("Type a number"));
    setContextMenuPolicy(Qt::NoContextMenu);
}

void ValueField::setValue(const QString& words) {
    value = words;
    if (!hasFocus())
        setText(words);
}

void ValueField::take() {
    static const QRegularExpression number(QStringLiteral("^([0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)\\s*([a-z%]*)$"));
    const QString typed = text().trimmed().toLower();
    const auto match = number.match(typed);
    if (match.hasMatch() && text() != value)
        emit entered(match.captured(1).replace(QLatin1Char(','), QLatin1Char('.')).toDouble(), match.captured(2));
    setText(value);
}

void ValueField::focusInEvent(QFocusEvent* event) {
    QLineEdit::focusInEvent(event);
    selectAll();
}

void ValueField::focusOutEvent(QFocusEvent* event) {
    QLineEdit::focusOutEvent(event);
    take();
    deselect();
}

void ValueField::mousePressEvent(QMouseEvent* event) {
    // The first click only opens it, with everything selected.
    const bool open = hasFocus() && property("open").toBool();
    setProperty("open", true);
    if (open)
        QLineEdit::mousePressEvent(event);
    else {
        setFocus(Qt::MouseFocusReason);
        selectAll();
    }
}

void ValueField::keyPressEvent(QKeyEvent* event) {
    if (event->key() == Qt::Key_Escape)
        setText(value);
    else if (event->key() == Qt::Key_Return || event->key() == Qt::Key_Enter)
        take();
    else {
        QLineEdit::keyPressEvent(event);
        return;
    }
    clearFocus();
    event->accept();
}
