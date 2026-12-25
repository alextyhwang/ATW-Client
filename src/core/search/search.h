//
// One search for mods and packs: what a player typed, and how well a name fits it. The other words a thing is known by are in
// res/search-words.json. Search.java in weave-mods/atw-rebrand is the same for the game; change both, and
// scripts/tests/search/questions.json holds them to the same answers.
//

#ifndef ATW_CORE_SEARCH_SEARCH_H
#define ATW_CORE_SEARCH_SEARCH_H

#include <QString>
#include <QStringList>
#include <QVector>

#include <functional>
#include <optional>

class Search {
public:
    // From the best to the least. The rank of a hit is four times this, and a little more for a guess or a part.
    enum Tier { Begins, Name, Word, Term, Text };

    struct Hit {
        int rank = 0;       // the lowest first
        QString also;       // the other word that was meant, or empty when the name says it
    };

    explicit Search(const QString& typed, bool forgives = false);

    bool empty() const { return words.isEmpty(); }

    // How well this fits. Everything fits an empty search. The id of a mod begins with "mod:"; text is what it says about itself.
    std::optional<Hit> fit(const QString& id, const QString& name, const QString& text) const;

    // Looks once, and once more forgiving one mistake when nothing was found. look answers whether it found something.
    static void look(const QString& typed, const std::function<bool(const Search&)>& look);

private:
    // Letters and digits of a text without spaces and signs, and where its words begin.
    struct Plain {
        Plain() = default;
        explicit Plain(const QString& said);
        int end(int word) const { return word + 1 < starts.size() ? starts[word + 1] : int(all.size()); }
        int find(const QString& typed, bool sentence) const;
        int guess(const QString& typed) const;
        bool nearly(const QString& typed, int from) const;

        QString said, all;
        QVector<int> starts;
    };
    struct Others { QVector<Plain> own, terms; };
    struct Book;

    static const Book& book();
    static Others others(const QString& id, const QString& name);
    std::optional<Hit> one(const QString& word, const Plain& name, const Others& others, const Plain* text) const;

    QStringList words;
    QString whole;
    bool forgives;
};

#endif // ATW_CORE_SEARCH_SEARCH_H
