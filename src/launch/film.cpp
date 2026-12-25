//
// Where the film is and how fast it goes. See film.h; playing it is in filmplayer.*, film_win.cpp and film_mac.mm.
//

#include "film.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRect>

#include <algorithm>
#include <cmath>

#include "config/accentsetting.h"
#include "core/look/scenes.h"
#include "core/versions/gameversions.h"
#include "launch/filmplayer.h"
#include "util/fs.h"

namespace {
constexpr double kSlow = .55, kFast = 1.3;      // still looks like the same calm flight
constexpr double kDrift = .06;                  // in the ending: it never stands still before the game is there
constexpr double kKeep = 4.2;                   // seconds at the end that are flown only once the menu is there, a good second of real time
constexpr double kTunnel = 2.;                  // seconds of the ending before the last scene can be seen
constexpr double kPatience = 4.;                // no player waits longer than this for the camera
constexpr double kSpawnFast = 3.2, kSpawnPatience = .55;
constexpr double kMoving = .92;                 // seconds after the click until the film moves
constexpr double kUnknown = 16., kUnknownNewer = 27.;    // a first start

double lastTime(const QString& name) {
    QFile file(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp/launch-show/")) + name);
    return file.open(QIODevice::ReadOnly) ? file.readAll().trimmed().toDouble() : 0;
}
}

FilmPlan FilmPlan::of(const QString& gameVersion) {
    FilmPlan plan;
    const QString base = Scenes::base(gameVersion);
    // The player's own menu picture would not be where the film ends.
    if (base.isEmpty() || Scenes::file(gameVersion, Scenes::Kind::Home) != base + QStringLiteral(".jpg"))
        return plan;
    plan.name = QFileInfo(base + QStringLiteral(".jpg")).completeBaseName();
    plan.folder = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/film"));
    QFile file(plan.folder + QLatin1Char('/') + plan.name + QStringLiteral(".json"));
    if (!file.open(QIODevice::ReadOnly))
        return FilmPlan();
    const QJsonObject json = QJsonDocument::fromJson(file.readAll()).object();
    plan.start = json[QStringLiteral("start")].toDouble();
    plan.ending = json[QStringLiteral("ending")].toDouble();
    plan.end = json[QStringLiteral("end")].toDouble();
    plan.spawn = json[QStringLiteral("spawn")].toDouble();
    plan.spawnEnd = json[QStringLiteral("spawnEnd")].toDouble();
    if (plan.spawn < plan.end || plan.spawnEnd <= plan.spawn)
        plan.spawn = plan.spawnEnd = 0;
    for (const QJsonValue& room : json[QStringLiteral("rooms")].toArray())
        plan.rooms << room.toDouble();
    plan.starts << plan.start;
    for (const QJsonValue& start : json[QStringLiteral("starts")].toArray())
        if (start.toDouble() > plan.start && start.toDouble() < plan.end - kKeep && QFileInfo::exists(plan.picture(start.toDouble())))
            plan.starts << start.toDouble();
    const double last = lastTime(QStringLiteral("whole-") + gameVersion);
    const bool joins = plan.spawn > 0 && AccentSetting::joinsHypixel();
    plan.begin((last > 0 ? last : gameVersion == QLatin1String(GameVersions::kClassic) ? kUnknown : kUnknownNewer) + (joins ? lastTime(QStringLiteral("joined-") + gameVersion) : 0), joins);
    return plan.valid() && !plan.files(0).isEmpty() && QFileInfo::exists(plan.cover()) ? plan : FilmPlan();
}

void FilmPlan::begin(double seconds, bool joins) {
    const double wanted = std::max(1., seconds - kMoving + kKeep);
    double best = 1e9;
    for (const double each : std::as_const(starts)) {
        if (joins && each >= ending)
            continue;
        // From the first room the film can go straight to the ending.
        const double way = (rooms.size() > 1 && each < rooms[1] ? rooms[1] - each : each < ending ? ending - each : 0) + end - std::max(each, ending);
        if (const double off = std::abs(std::log(way / wanted)); off < best) {
            best = off;
            start = each;
        }
    }
}

QStringList FilmPlan::files(int height) const {
    QVector<int> sizes;
    const QDir place(folder);
    for (const QString& each : place.entryList({name + QStringLiteral("-*.film")}, QDir::Files)) {
        const int size = each.mid(name.size() + 1).chopped(5).toInt();
        if (size > 0 && !sizes.contains(size))
            sizes << size;
    }
    std::sort(sizes.begin(), sizes.end());
    int pick = 0;
    // A window a little larger than a film does not need the next one.
    while (pick + 1 < sizes.size() && sizes[pick] < height * .95)
        ++pick;
    QStringList files;
    for (; pick >= 0 && pick < sizes.size(); --pick)
        files << place.filePath(QStringLiteral("%1-%2.film").arg(name).arg(sizes[pick]));
    return files;
}

QString FilmPlan::cover() const { return picture(start); }

QString FilmPlan::picture(double at) const {
    return folder + QLatin1Char('/') + name + (at == starts.first() ? QString() : QLatin1Char('-') + QString::number(at)) + QStringLiteral(".jpg");
}

// ---- Pace ----

FilmPace::FilmPace(const FilmPlan& plan) : goal(plan.ending), goalEnd(plan.end), plan(plan), place(plan.start) {
    if (place >= plan.ending)
        room = -1;
    else
        while (room + 1 < plan.rooms.size() && place >= plan.rooms[room + 1])
            ++room;
}

void FilmPace::finale(bool spawn) {
    if (room < 0 || (spawn && !plan.spawn))
        return;
    goal = spawn ? plan.spawn : plan.ending;
    goalEnd = spawn ? plan.spawnEnd : plan.end;
}

double FilmPace::roomEnd() const { return room < 0 ? goalEnd : room + 1 < plan.rooms.size() ? plan.rooms[room + 1] : plan.ending; }

double FilmPace::rest(int more) const {
    double sum = roomEnd() - place;
    if (room < 0)
        return sum;
    for (int i = 1; i <= more; ++i) {
        const int next = (room + i) % int(plan.rooms.size());
        sum += (next + 1 < plan.rooms.size() ? plan.rooms[next + 1] : plan.ending) - plan.rooms[next];
    }
    return sum + goalEnd - goal;
}

bool FilmPace::tooFar() const { return hurried && (atSpawn() ? rest(0) / kSpawnFast > kSpawnPatience : length > kPatience); }

double FilmPace::settled() const {
    const double over = hurried && inEnding() && !atSpawn() ? std::min(1., std::max(0., 1 - (goalEnd - place) / kStill)) : 0;
    return over * over * (3 - 2 * over);
}

// Longer for a longer way, but not as much longer: the menu is waiting. The curve is fastest in its middle.
void FilmPace::hurry(double most) {
    if (hurried)
        return;
    hurried = true;
    more = 0;
    fastest = std::max(1.5, most);
    whole = rest(0);
    first = rate;
    length = std::max(.55 * std::sqrt(whole), 1.5 * whole / fastest);
}

void FilmPace::step(double dt) {
    if (arrived() || dt <= 0)
        return;
    left = std::max(0., left - dt);
    if (hurried && !atSpawn()) {
        // From the speed it has to the film's own, which slows down by itself at the end.
        const auto way = [&](double seconds) {
            const double u = std::min(1., seconds / length), a = std::min(3., first * length / whole), b = std::min(1., .8 * length / whole);
            return whole * ((((a + b - 2) * u + 3 - 2 * a - b) * u + a) * u);
        };
        const double before = way(flown);
        flown += dt;
        rate = flown < length ? (way(flown) - before) / dt : rest(0) / dt;
    }
    // As many rooms as bring the speed closest to normal.
    // Near the gap it stays with what it wanted: the pictures of the other way would not be there in time.
    if (hurried || room < 0) {
        more = 0;
    } else if (roomEnd() - place > 1.6) {
        double best = 1e9;
        for (int n = 0; n < 40; ++n) {
            const double off = std::abs(std::log(rest(n) / std::max(.5, left)));
            if (off >= best)
                break;
            best = off;
            more = n;
        }
    }
    const double wanted = (rest(more) - kKeep) / std::max(.4, left);
    // However long the game takes, more than a second of the last stretch stays.
    const double drift = (known ? kDrift : kDrift / 4) * std::min(1., std::max(.08, (goalEnd - kKeep / 2 - place) / (kKeep / 2)));
    double target = std::min(kFast, std::max(room < 0 ? kDrift : kSlow, wanted));
    if (hurried)                    // to the spawn
        target = std::min(kSpawnFast, std::max(2., rest(0) / .25));
    else if (room < 0)              // the closer to the last stretch, the less of the way is given away
        target = std::min(target, std::max(drift, ((known ? goalEnd - kKeep : std::max(goal + kTunnel, goalEnd - kKeep - .35 * left)) - place) / 1.2));
    if (!hurried || atSpawn())
        rate += (target - rate) * (1 - std::exp(-dt / (hurried ? .08 : .7)));
    place += rate * dt;
    if (room >= 0 && place >= roomEnd()) {
        const double over = place - roomEnd();
        if (!more) {
            // The last room runs into the first ending by itself; all else is a jump.
            jumped += room + 1 < plan.rooms.size() || atSpawn();
            room = -1;
            place = goal + over;
        } else if (room + 1 < plan.rooms.size()) {
            ++room;
        } else {
            room = 0;
            ++jumped;
            place = plan.rooms[0] + over;
        }
    }
    if (room < 0)
        place = std::min(place, hurried ? goalEnd : goalEnd - kStill);
}

// ---- The player of this system ----

#if !defined(Q_OS_WIN) && !defined(Q_OS_MACOS)
// Linux keeps the picture in squares: the package brings no decoder for H.265, and the system's own ones are another for every maker.
std::unique_ptr<FilmPlayer> FilmPlayer::make() { return nullptr; }
#endif

Film::Film() = default;
Film::~Film() { close(); }

bool Film::open(const FilmPlan& plan, quintptr parent, const QRect& place, const QImage& last) {
    close();
    if (!plan.valid() || last.isNull() || place.isEmpty() || !(player = FilmPlayer::make()))
        return false;
    player->plan = plan;
    player->last = last;
    player->width = place.width();
    player->height = place.height();
    if (!player->attach(parent, place)) {
        player.reset();
        return false;
    }
    player->thread = std::thread([p = player.get()] { p->run(); });
    return true;
}

bool Film::ready() const { return player && player->isReady && !player->hasFailed; }
bool Film::failed() const { return !player || player->hasFailed; }

void Film::show() {
    if (!player || player->visible)
        return;
    player->appear();
    player->visible = true;
}

void Film::overlay(int layer, const QImage& image, const QPoint& at) {
    if (!player || layer < 0 || layer >= kLayers)
        return;
    std::lock_guard<std::mutex> hold(player->lock);
    player->over[layer] = {image, at, true};
}

void Film::expect(double seconds, bool sure) {
    if (!player)
        return;
    player->sure = sure;
    player->expected = std::max(0., seconds);
}
void Film::hurry() { if (player) player->hurried = true; }
void Film::finale(bool atSpawn) { if (player) player->toSpawn = atSpawn; }

QImage Film::seen() const {
    if (!player)
        return {};
    std::lock_guard<std::mutex> hold(player->lock);
    return player->kept;
}
bool Film::arrived() const { return player && player->hasArrived; }
QString Film::report() const { return player ? player->report() : QString(); }

void Film::hide() {
    if (!player)
        return;
    player->stop = true;
    player->vanish();
}

void Film::close() {
    if (!player)
        return;
    player->stop = true;
    if (player->thread.joinable())
        player->thread.join();
    player->detach();
    player.reset();
}
