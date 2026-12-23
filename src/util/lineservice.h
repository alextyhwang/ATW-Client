//
// A program without a window that the game asks things over standard input and output, one JSON object per line.
// It ends when the game closes the input, and finishes what its thread pool still does.
//

#ifndef ATW_UTIL_LINESERVICE_H
#define ATW_UTIL_LINESERVICE_H

#include <QByteArray>
#include <QJsonObject>

#include <functional>

namespace LineService {
// make runs once the application is there and returns what is called with every order.
int run(int argc, char* argv[], const std::function<std::function<void(const QJsonObject&)>()>& make);
void send(const QJsonObject& message);
}

#endif // ATW_UTIL_LINESERVICE_H
