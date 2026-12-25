// The launcher's search has to answer scripts/tests/search/questions.json as the game's does (SearchTest.java).
//   search_test QUESTIONS
#include "core/search/search.h"

#include <QElapsedTimer>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QTextStream>

#include <algorithm>

int main(int argc, char** argv) {
    QTextStream out(stdout);
    QFile file(QString::fromLocal8Bit(argc > 1 ? argv[1] : ""));
    if (!file.open(QIODevice::ReadOnly))
        return 2;
    const QJsonObject all = QJsonDocument::fromJson(file.readAll()).object(), questions = all[QStringLiteral("questions")].toObject();
    const QJsonArray things = all[QStringLiteral("things")].toArray();
    int failures = questions.size() > 50 ? 0 : 1;
    QElapsedTimer time;
    time.start();
    for (auto each = questions.begin(); each != questions.end(); ++each) {
        QVector<QPair<int, QString>> hits;
        Search::look(each.key(), [&](const Search& search) {
            for (const QJsonValue& thing : things)
                if (const auto hit = search.fit(thing[0].toString(), thing[1].toString(), thing[2].toString()))
                    hits.append({hit->rank, hit->also.isEmpty() ? thing[0].toString() : thing[0].toString() + QStringLiteral(": ") + hit->also});
            return !hits.isEmpty();
        });
        std::stable_sort(hits.begin(), hits.end(), [](const auto& a, const auto& b) { return a.first < b.first; });
        QStringList found, wanted;
        for (const auto& hit : hits)
            found << hit.second;
        for (const QJsonValue& answer : each.value().toArray())
            wanted << answer.toString();
        if (found == wanted)
            continue;
        ++failures;
        out << "FAIL \"" << each.key() << "\"\n  here " << found.join(QStringLiteral(", ")) << "\n  game " << wanted.join(QStringLiteral(", ")) << Qt::endl;
    }
    out << questions.size() << " questions about " << things.size() << " things in " << time.elapsed() << " ms, " << failures << " failed" << Qt::endl;
    return failures ? 1 : 0;
}
