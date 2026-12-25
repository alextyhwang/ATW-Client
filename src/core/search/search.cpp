#include "search.h"

#include <QFile>
#include <QHash>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QSet>

#include <algorithm>

namespace {
// A mistake is forgiven in a word of this many letters, and this many are looked for in the middle of another word.
constexpr int kForgiven = 5, kMiddle = 4;

bool startsAt(const QString& all, const QString& typed, int from) { return from <= all.size() && QStringView(all).mid(from).startsWith(typed); }

// "showBackgroundColors" and "Show background colors" as show, background, color.
QStringList parts(QString said) {
    static const QRegularExpression camel(QStringLiteral("([a-z0-9])([A-Z])")), other(QStringLiteral("[^a-z0-9]+"));
    QStringList parts;
    for (QString part : said.replace(camel, QStringLiteral("\\1 \\2")).toLower().split(other, Qt::SkipEmptyParts)) {
        const QChar before = part.size() > 1 ? part[part.size() - 2] : QChar();
        if (part.endsWith(QLatin1String("ies")) && part.size() > 4)
            part = part.chopped(3) + QLatin1Char('y');
        else if (part.endsWith(QLatin1String("xes")))
            part.chop(2);
        else if (part.size() > 3 && part.endsWith(QLatin1Char('s')) && before != QLatin1Char('s') && before != QLatin1Char('u') && before != QLatin1Char('i'))
            part.chop(1);
        parts << part;
    }
    return parts;
}
}

struct Search::Book {
    QHash<QString, QVector<Plain>> others, terms;
    // All of these words. One that is known here is no slip of another: "chams" is not "chats".
    QSet<QString> said;
};

Search::Plain::Plain(const QString& text) : said(text) {
    const QString plain = text.toLower().normalized(QString::NormalizationForm_D);
    bool inside = false;
    for (const QChar letter : plain) {
        if (letter.isLetter() || letter.isDigit()) {
            if (!inside)
                starts << int(all.size());
            all += letter;
            inside = true;
        // An accent stands behind its letter and ends no word; neither does an apostrophe.
        } else if (letter.category() != QChar::Mark_NonSpacing && letter != QLatin1Char('\'')) {
            inside = false;
        }
    }
}

// Begins, Name for somewhere else, or -1. In a sentence only the beginning of a word counts.
int Search::Plain::find(const QString& typed, bool sentence) const {
    for (int i = 0; i < starts.size(); ++i)
        if (startsAt(all, typed, starts[i]) && (!sentence || typed.size() <= end(i) - starts[i]))
            return sentence || starts[i] ? Name : Begins;
    if (!sentence && typed.size() >= kMiddle)
        for (int i = 0; i < starts.size(); ++i) {
            const int at = int(all.indexOf(typed, starts[i]));
            if (at >= 0 && at + typed.size() <= end(i))
                return Name;
        }
    return -1;
}

// The same with one letter wrong, missing or too many, or two that changed places.
int Search::Plain::guess(const QString& typed) const {
    for (int start : starts)
        if (nearly(typed, start))
            return start ? Name : Begins;
    return -1;
}

bool Search::Plain::nearly(const QString& typed, int from) const {
    int i = 0;
    while (i < typed.size() && from + i < all.size() && typed[i] == all[from + i])
        ++i;
    if (i == typed.size())
        return true;
    const int at = from + i;
    const QString rest = typed.mid(i + 1);
    if (startsAt(all, rest, at) || (at < all.size() && (startsAt(all, rest, at + 1) || startsAt(all, typed.mid(i), at + 1))))
        return true;
    return !rest.isEmpty() && at + 1 < all.size() && typed[i] == all[at + 1] && rest[0] == all[at] && startsAt(all, rest.mid(1), at + 2);
}

const Search::Book& Search::book() {
    static const Book book = [] {
        Book read;
        QFile file(QStringLiteral(":/res/search-words.json"));
        const QJsonObject all = file.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(file.readAll()).object() : QJsonObject();
        for (const QString& part : {QStringLiteral("mods"), QStringLiteral("settings"), QStringLiteral("terms")}) {
            const QJsonObject entries = all[part].toObject();
            for (auto each = entries.begin(); each != entries.end(); ++each) {
                QVector<Plain> words;
                for (const QString& word : each.value().toString().split(QStringLiteral(", "))) {
                    words << Plain(word);
                    read.said << words.last().all;
                }
                (part == QLatin1String("terms") ? read.terms : read.others).insert(part == QLatin1String("mods") ? QStringLiteral("mod:") + each.key() : each.key(), words);
            }
        }
        return read;
    }();
    return book;
}

// The words of its own id, "crosshair/scale", of every setting called so, "scale", and of its whole mod, "sound_changer/*". Those of terms
// come from the name and the id, because the id is English in every language.
Search::Others Search::others(const QString& id, const QString& name) {
    Others found{book().others.value(id), {}};
    if (id.isEmpty() || id.startsWith(QLatin1String("mod:")))
        return found;
    const int slash = int(id.indexOf(QLatin1Char('/'))), dot = int(id.indexOf(QLatin1Char('.')));
    if (slash >= 0)
        found.own << book().others.value(id.mid(slash + 1));
    found.own << book().others.value(id.left((slash >= 0 ? slash : dot) + 1) + QLatin1Char('*'));
    for (const QString& said : {name, id.mid(slash + 1)}) {
        const QStringList all = parts(said);
        for (int from = 0; from < all.size(); ++from)
            for (int count = 1; count <= 2 && from + count <= all.size(); ++count)
                for (const Plain& word : book().terms.value(all.mid(from, count).join(QLatin1Char(' '))))
                    if (std::none_of(found.terms.cbegin(), found.terms.cend(), [&word](const Plain& there) { return there.said == word.said; }))
                        found.terms << word;
    }
    return found;
}

Search::Search(const QString& typed, bool forgives) : forgives(forgives) {
    static const QRegularExpression space(QStringLiteral("\\s+"));
    // "hit-box" and "sneak/sprint" are one word each, as if they were written together.
    for (const QString& part : typed.split(space, Qt::SkipEmptyParts))
        if (const QString word = Plain(part).all; !word.isEmpty())
            words << word;
    whole = words.join(QString());
}

void Search::look(const QString& typed, const std::function<bool(const Search&)>& look) {
    const Search search(typed);
    if (!look(search) && search.whole.size() >= kForgiven && !book().said.contains(search.whole))
        look(Search(typed, true));
}

std::optional<Search::Hit> Search::fit(const QString& id, const QString& name, const QString& text) const {
    if (empty())
        return Hit();
    const Plain called(name), about(text);
    const Others known = others(id, name);
    const std::optional<Hit> together = one(whole, called, known, nullptr);
    if (words.size() == 1)
        return together ? together : one(whole, called, known, &about);
    Hit apart;
    int slip = 0;
    for (const QString& word : words) {
        const std::optional<Hit> hit = one(word, called, known, &about);
        if (!hit)
            return together;
        apart.rank = std::max(apart.rank, hit->rank / 4);
        slip |= hit->rank & 2;
        if (apart.also.isEmpty())
            apart.also = hit->also;
    }
    apart.rank = apart.rank * 4 + slip + 1;
    return together && together->rank <= apart.rank ? *together : apart;
}

std::optional<Search::Hit> Search::one(const QString& word, const Plain& name, const Others& others, const Plain* text) const {
    for (int slip = 0; slip < (forgives && word.size() >= kForgiven ? 2 : 1); ++slip) {
        if (const int at = slip ? name.guess(word) : name.find(word, false); at >= 0)
            return Hit{at * 4 + 2 * slip + (name.all != word), {}};
        for (int tier = Word; tier <= Term; ++tier) {
            const Plain* best = nullptr;
            for (const Plain& other : tier == Word ? others.own : others.terms)
                if ((slip ? other.guess(word) : other.find(word, false)) >= 0 && (!best || (other.all == word && best->all != word)))
                    best = &other;
            if (best)
                return Hit{tier * 4 + 2 * slip + (best->all != word), best->said};
        }
        if (!slip && text && text->find(word, true) >= 0)
            return Hit{Text * 4 + 1, {}};
    }
    return std::nullopt;
}
