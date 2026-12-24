// What the made-up store has and how fast it is, for setup_test.cpp.
#pragma once

#include <QSet>
#include <QStringList>

struct MadeUpStore {
    static double megabytesPerSecond;   // 0 stands still
    static double size;                 // of each version, in megabytes
    static QStringList queue;
    static QSet<QString> here;
    static bool fails;                  // the next one stops on its way
};
