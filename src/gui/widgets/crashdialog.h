//
// "Minecraft stopped": what probably did it, one line of what to do, and ways to go on. The words come
// from launch/crashreport.*; launch/crashhelp.* decides whether to show it.
//

#ifndef ATW_GUI_CRASHDIALOG_H
#define ATW_GUI_CRASHDIALOG_H

#include <QPixmap>

#include <functional>

#include "setupdialog.h"

class CrashDialog : public SetupDialog {
    Q_OBJECT
public:
    enum class Answer { Close, Again, Without, OnlyOurs };

    struct Words {
        QString sentence, advice;
        QString mod, about;         // the mod it speaks of, empty if none
        QPixmap icon;
        int without = 0;            // how many mods "Start without it" switches off
        bool onlyOurs = false;      // offer a start with ATW's mods only
    };

    // report makes the cleaned text; switchOff turns the mods off and says whether that worked.
    CrashDialog(const Words& words, std::function<QString()> report, std::function<bool()> switchOff, QWidget* parent = nullptr);

    Answer answer() const { return chosen; }

protected:
    void showEvent(QShowEvent* event) override;

private:
    void choose(Answer answer);

    Answer chosen = Answer::Close;
};

#endif // ATW_GUI_CRASHDIALOG_H
