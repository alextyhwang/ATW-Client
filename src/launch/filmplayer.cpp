#include "filmplayer.h"

#include <QFile>
#ifdef ATW_TESTING
#include <QDateTime>
#include <QThreadPool>
#endif

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>

namespace {
constexpr size_t kAhead = 24;       // pictures waiting, 0.4 s: Java keeps the processor from the reader now and then
constexpr size_t kReady = 8;        // and as many where it may go on later
}

// ---- The file ----

bool Reel::load(const QString& path) {
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly))
        return false;
    all = file.readAll();
    if (size_t(all.size()) < sizeof head)
        return false;
    memcpy(&head, all.constData(), sizeof head);
    if ((memcmp(head.name, "ATWFILM1", 8) && memcmp(head.name, "ATWFILM2", 8)) || head.table > quint32(all.size()) - sizeof head || !head.width || !head.height || !head.rate || !head.places || head.places > 16)
        return false;
    table = qUncompress(reinterpret_cast<const uchar*>(all.constData()) + sizeof head, int(head.table));
    data = all.constData() + sizeof head + head.table;
    const quint64 size = quint64(all.constData() + all.size() - data);
    if (!head.count || quint64(table.size()) != head.count * sizeof(ReelEntry))
        return false;
    numbers.clear();
    layers.clear();
    // The two highest bits of a number say the layer.
    auto* const entries = reinterpret_cast<ReelEntry*>(table.data());
    for (quint32 i = 0; i < head.count; ++i) {
        layers.push_back(quint8(entries[i].number >> 30));
        entries[i].number &= 0x3fffffff;
        if (quint64(entry(i)->at) + entry(i)->size > size || (entry(i)->about.place & 127) >= head.places)
            return false;
        numbers.emplace_back(entry(i)->number, layers.back());
    }
    std::sort(numbers.begin(), numbers.end());
    const auto same = [](const auto& a, const auto& b) { return a.first == b.first; };
    const auto check = std::lower_bound(numbers.begin(), numbers.end(), std::make_pair(head.check, quint8(0)));
    return std::adjacent_find(numbers.begin(), numbers.end(), same) == numbers.end() && check != numbers.end() && check->first == head.check && !check->second;
}

quint32 Reel::before(quint32 number) const {
    quint32 found = 0;
    for (quint32 i = 0; i < head.count; ++i)
        if (entry(i)->about.begins() && entry(i)->number <= number)
            found = i;
    return found;
}

double FilmPlayer::now() { return std::chrono::duration<double>(std::chrono::steady_clock::now().time_since_epoch()).count(); }

bool FilmPlayer::say(const char* what, qint64 result) {
    std::lock_guard<std::mutex> hold(lock);
    said = QStringLiteral("no film: %1 (%2)").arg(QLatin1String(what)).arg(quint32(result), 8, 16, QLatin1Char('0'));
    return false;
}

// What is in the picture right now, for the window that takes over.
void FilmPlayer::keep(const QImage& image) {
    std::lock_guard<std::mutex> hold(lock);
    kept = image;
}

#ifdef ATW_TESTING
void FilmPlayer::filmIt(const QImage& image, const std::vector<Scene>& scenes) const {
    const Scene& one = scenes.front();
    const QString name = QStringLiteral("%1/%2-%3.jpg").arg(out).arg(QDateTime::currentMSecsSinceEpoch()).arg(one.first.at + one.between * (one.second.at - one.first.at), 0, 'f', 3);
    QThreadPool::globalInstance()->start([image, name]() { image.save(name, "JPG", 90); });
}
#endif

QString FilmPlayer::report() {
    std::lock_guard<std::mutex> hold(lock);
    return said + (shown ? QStringLiteral(", %1 pictures at %2 a second, %3 late, longest %4 ms at %7 (reading %5, showing %6)").arg(shown).arg(qRound(1 / period)).arg(late).arg(qRound(longest * 1000)).arg(qRound(reading * 1000)).arg(qRound(showing * 1000)).arg(longestAt) : QString());
}

// ---- Reading ----

// One more picture. False at the end, or when it does not work.
bool FilmPlayer::read(Tape& from, Picture& p) {
    while (!from.stop) {
        while (from.turn < reel->numbers.size() && reel->numbers[from.turn].second > from.wanted(reel->numbers[from.turn].first))
            ++from.turn;
        if (from.turn >= reel->numbers.size())
            return false;
        from.show = reel->numbers[from.turn].first;
        const auto ready = from.early.find(from.show);
        if (ready != from.early.end()) {
            p.at = from.show / double(reel->head.rate);
            p.image = ready->second;
            from.early.erase(ready);
            ++from.turn;
            return true;
        }
        if (from.at >= reel->head.count)
            return false;
        const int layer = reel->layers[from.at];
        const ReelEntry& next = *reel->entry(from.at++);
        // Another detail begins behind a picture of the lowest layer: all that is shown before that is on its way already.
        if (const int detail = from.detail; !layer && detail != (from.layers.empty() ? 0 : from.layers.back().second))
            from.layers.emplace_back(next.number + 1, detail);
        if (layer <= from.wanted(next.number) && !decode(from, next))
            return false;
    }
    return false;
}

void FilmPlayer::turnTo(Tape& tape, quint32 number) const {
    tape.turn = size_t(std::lower_bound(reel->numbers.begin(), reel->numbers.end(), std::make_pair(number, quint8(0))) - reel->numbers.begin());
    tape.show = tape.turn < reel->numbers.size() ? reel->numbers[tape.turn].first : 0;
    tape.at = reel->before(tape.show);
}

FilmPlayer::TapeRef FilmPlayer::play(double from, int detail) {
    TapeRef to = blank();
    to->ahead = kReady;
    turnTo(*to, quint32(std::lround(from * reel->head.rate)));
    to->detail = detail;
    if (detail)
        to->layers.emplace_back(0, detail);
    readers.emplace_back([this, to] {
        beginThread(false);
        bool good = open(*to);
        while (good) {
            Picture p;
            good = read(*to, p);
            std::unique_lock<std::mutex> hold(to->lock);
            if (good)
                to->pictures.push_back(std::move(p));
            to->more.notify_all();
            to->room.wait(hold, [&] { return to->stop || !good || to->pictures.size() < to->ahead; });
            good = good && !to->stop;
        }
        {
            std::lock_guard<std::mutex> hold(to->lock);
            to->ended = true;
            if (to->stop)
                to->pictures.clear();
        }
        to->more.notify_all();
        shut(*to);
        to->early.clear();
        endThread(false);
    });
    return to;
}

// This one is seen now: its full reserve.
void FilmPlayer::ahead(const TapeRef& which) {
    if (!which)
        return;
    std::lock_guard<std::mutex> hold(which->lock);
    which->ahead = kAhead;
    which->room.notify_all();
}

void FilmPlayer::end(TapeRef& which) {
    if (which) {
        std::lock_guard<std::mutex> hold(which->lock);
        which->stop = true;
        which->pictures.clear();
    }
    if (which)
        which->room.notify_all();
    which.reset();
}

// Waits until so many pictures are there. False when they never will be.
bool FilmPlayer::waitFor(const TapeRef& which, size_t count) {
    std::unique_lock<std::mutex> hold(which->lock);
    which->more.wait_for(hold, std::chrono::seconds(3), [&] { return which->ended || which->pictures.size() >= count; });
    return which->pictures.size() >= count;
}

// The pictures around a place. False when there is nothing (any more).
bool FilmPlayer::around(const TapeRef& from, double place, Scene& scene) {
    std::unique_lock<std::mutex> hold(from->lock);
    auto& all = from->pictures;
    from->spare.insert(from->spare.end(), from->drawn.begin(), from->drawn.end());     // can be written over now
    from->drawn.clear();
    for (;;) {
        while (all.size() > 1 && all[1].at <= place) {
            from->drawn.push_back(all.front().image);
            scene.passed.push_back(all.front());
            all.pop_front();
            from->room.notify_all();
        }
        if (from->ended || all.size() > 1 || stop || from->more.wait_for(hold, std::chrono::milliseconds(400)) == std::cv_status::timeout)
            break;
    }
    if (all.empty())
        return false;
    scene.tape = from.get();
    scene.first = all[0];
    scene.second = all.size() > 1 ? all[1] : all[0];
    const double gap = scene.second.at - scene.first.at;
    scene.between = gap > 0 ? float(std::min(1., std::max(0., (place - scene.first.at) / gap))) : 0.f;
    return true;
}

// The first pictures tell how fast this computer is: too close to the film's own pace is too slow beside a starting game.
bool FilmPlayer::quick(const QString& path) {
    speed = 0;
    auto file = std::make_shared<Reel>();
    if (!file->load(path))
        return say("the file cannot be read");
    reel = file;
    filmWidth = file->head.width;
    filmHeight = file->head.height;
    const TapeRef trial = blank();
    Picture p;
    // From the check picture's group on, up to it. The first ones wake the card up and do not count.
    turnTo(*trial, file->entry(file->before(file->head.check))->number);
    if (!open(*trial))
        return false;
    double from = 0;
    bool good = true, there = false;
    int seen = 0, counted = 0;
    do {
        if (seen++ == 6) {
            finish();
            from = now();
        }
        counted += from > 0;
        good = !stop && read(*trial, p);
        there = good && std::lround(p.at * file->head.rate) >= qint64(file->head.check);
        if (good && !there) {
            std::lock_guard<std::mutex> hold(trial->lock);
            trial->spare.push_back(p.image);
        }
    } while (good && !there);
    if (good) {
        finish();
        speed = from > 0 ? counted / std::max(1e-4, now() - from) / 60 : 0;
        // Decoding is exact, so a picture is either the one pack.py saw or wrong.
        const QByteArray looks = print(p);
        good = !looks.isEmpty() && (looks == QByteArray::fromRawData(file->head.print, 16) || say("this graphics card decodes it wrong"));
    }
    shut(*trial);
    return good;
}

// ---- The film's thread ----

void FilmPlayer::run() {
    beginThread(true);
    const bool works = film();
    end(tape);
    end(next);
    end(old);
    for (std::thread& reader : readers)
        reader.join();
    readers.clear();
    hasFailed = !works;
    endThread(true);
}

bool FilmPlayer::film() {
    if (!start())
        return false;
    // The best file this card decodes with ease.
    bool found = false;
    for (const QString& each : plan.files(height))
        // Something else may have used the card just then: up to three tries.
        for (int tries = 0; tries < 3 && !found && !stop && quick(each); ++tries)
            found = speed >= 1.5;
    if (!found)
        return stop ? false : speed > 0 ? say("decoding is too slow") : false;
    // Again from its first picture. Where it may go on after this room waits beside it.
    FilmPace pace(plan);
    tape = play(plan.start, std::min(1, pace.detail()));
    next = play(nextAt = pace.other(), 0);
    // Seen only with its reserve full: starting two decoders beside Java takes a while, and the first pictures would wait for it.
    ahead(tape);
    if (!waitFor(tape, kAhead) || !waitFor(next, kReady))
        return !stop && said.isEmpty() ? say("its first pictures took too long") : false;
    if (!prepare())
        return false;
    meetMonitor();
    fill(kFinal, last, QPoint());
    {
        std::lock_guard<std::mutex> hold(lock);
        said = QStringLiteral("film %1 x %2, H.265 decoded by the graphics card, %3 times as fast as needed").arg(filmWidth).arg(filmHeight).arg(speed, 0, 'f', 1);
    }
    isReady = true;
    double clock = now();
    int jumps = 0;
    bool seen = false;
    int counted = 0, slow = 0;
    double spent = 0;
    const double whole = period;
    while (!stop) {
        // Whole steps of the monitor, not the measured time: that wavers by a few milliseconds while Java starts, and the camera would too.
        const double t = now();
        if (t < clock + period - .0015)
            std::this_thread::sleep_for(std::chrono::duration<double>(clock + period - .001 - t));
        const double real = now() - clock, steps = std::max(1., std::round(real / period));
        clock += steps * period + (real - steps * period) * .05;
        if (seen) {
            late += steps > 1;
            if (real > longest) {
                longest = real;
                longestAt = shown;
            }
            spent += real;
            slow += steps > 1;
            if (++counted == 40) {
                // The monitor is slower than it says, such as while saving power, or the game has the card for itself just now: the real pace, and then the full one again.
                if (slow > 16)
                    period = spent / counted;
                else if (period > whole * 1.2 && !slow)
                    period = std::max(whole, period / 1.5);
                counted = slow = 0;
                spent = 0;
            }
        }
        const double dt = seen ? std::min(.1, steps * period) : 0;
        seen = visible;
        if (expected >= 0)
            pace.expect(expected.exchange(-1));
        pace.finale(toSpawn);
        if (hurried)
            pace.hurry();
        const double before = pace.at();
        pace.step(dt);
        lands = pace.lands();
        // Too far from the spawn: the game itself comes next, from any picture. Never so to the menu: two views do not fade into each other.
        const bool enough = seen && pace.tooFar();
        if (pace.jumps() != jumps) {
            jumps = pace.jumps();
            end(old);
            old = tape;
            oldPlace = before;
            oldLeft = 1;
            tape = next;
            next = nullptr;
            ahead(tape);
        }
        if (old) {
            // Both fly on through the same gap while one gives way to the other.
            oldPlace += pace.speed() * dt;
            if ((oldLeft -= dt * std::max(1., pace.speed()) / .45) <= 0)     // the gap is over sooner when it flies faster
                end(old);
        }
        if (!pace.inEnding() && (!next || nextAt != pace.other())) {
            end(next);
            next = play(nextAt = pace.other(), 0);
        }
        // As many pictures as 60 new ones a second need, and no more than half of what the card can do beside a starting game.
        int detail = pace.detail();
        while (detail && pace.speed() * (1 << detail) > speed * .5)
            --detail;
        tape->detail = detail;
        {
            std::lock_guard<std::mutex> hold(lock);
            for (int i = 0; i < Film::kLayers; ++i)
                if (over[i].changed) {
                    fill(i, over[i].image, over[i].at);
                    over[i].changed = false;
                }
        }
        const bool there = seen && !hasArrived && (enough || pace.arrived());
        double from = now();
        std::vector<Scene> scenes(1);
        if (!around(tape, pace.at(), scenes[0])) {
            if (stop)
                break;
            return say("the film stopped");
        }
        if (seen)
            reading = std::max(reading, now() - from);
        Scene leaving;
        if (old && around(old, oldPlace, leaving)) {
            leaving.solid = float(oldLeft);
            scenes.push_back(leaving);
        }
        from = now();
        if (enough && !pace.atSpawn()) {
            draw(scenes, 0, true);
            return say("this card is too slow for the way that is left");
        }
        // Faster than the film the camera would jump from one picture to the next: the mean of those it passed, as a real one sees them.
        if (const std::vector<Picture> passed = std::move(scenes[0].passed); passed.size() > 1) {
            const Scene last = scenes[0];
            const size_t count = std::min(passed.size(), size_t(kBlur));
            std::vector<Scene> blurred;
            for (size_t i = 0; i < count; ++i) {
                Scene one = last;
                one.first = one.second = passed[passed.size() - 1 - i * passed.size() / count];
                one.between = 0;
                one.solid = 1.f / float(i + 1);
                blurred.push_back(one);
            }
            scenes.erase(scenes.begin());
            scenes.insert(scenes.begin(), blurred.begin(), blurred.end());
        }
        if (!draw(scenes, there && !pace.atSpawn() ? 1.f : float(pace.settled()), there))
            return false;
        if (seen)
            showing = std::max(showing, now() - from);
        ++shown;
        if (there)
            hasArrived = true;
    }
    return true;
}
