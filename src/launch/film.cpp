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

#include "buildconfig.h"
#include "config/accentsetting.h"
#include "core/look/scenes.h"
#include "core/versions/gameversions.h"
#include "launch/filmplayer.h"
#include "util/fs.h"

namespace {
constexpr double kFast = 1.5, kSlow = .6;       // the same calm flight all the way
constexpr double kRush = 2., kLongest = 5.;     // only for a menu that is there so much too soon that it would wait longer than this many seconds
constexpr double kRoom = 1.;                    // never slower in a room: only the endings have more than 60 pictures a second
constexpr double kGlide = .25;                  // in an ending, for a menu that comes much later than thought: its 240 pictures are 60 new ones a second then
constexpr double kDrift = 16., kCreep = .04;     // that glide becomes slower in the last seconds of film, by this time constant, and never stands still
constexpr double kLast = 1.95;                  // seconds of film that are left when the menu comes as thought
constexpr double kTurns = .55, kTurnsNow = .4;  // how gently the speed changes, before the menu is there and after
constexpr double kPatience = 7.;                // no player waits longer than this for the camera
constexpr double kSpawnFast = 3.2, kSpawnPatience = .55;
constexpr double kMoving = .6;                  // seconds after the click until the film moves
constexpr double kEase = .97;                  // as much film as fills the time at about its own speed
// A first start; rather too short, because a slow camera is better than a menu that waits.
#ifdef Q_OS_WIN
constexpr double kUnknown = 12., kUnknownNewer = 18.;
#else
constexpr double kUnknown = 12., kUnknownNewer = 12.;
#endif

QByteArray noted(const QString& name) {
    QFile file(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp/launch-show"), name));
    return file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray();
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
        if (start.toDouble() > plan.start && start.toDouble() < plan.end - kLast && QFileInfo::exists(plan.picture(start.toDouble())))
            plan.starts << start.toDouble();
    const bool joins = plan.spawn > 0 && AccentSetting::joinsHypixel();
    plan.begin(guess(gameVersion).whole() + (joins ? noted(QStringLiteral("joined-") + gameVersion).trimmed().toDouble() : 0), joins);
    return plan.valid() && !plan.files(0).isEmpty() && QFileInfo::exists(plan.cover()) ? plan : FilmPlan();
}

StartGuess FilmPlan::guess(const QString& gameVersion) {
    QByteArray earlier = noted(QStringLiteral("start-") + gameVersion);
    // From before v10 only the time of the last start is known.
    if (const QByteArray last = noted(QStringLiteral("whole-") + gameVersion).trimmed(); earlier.isEmpty() && last.toDouble() > 0)
        earlier = "build " + BuildConfig::VERSION_TAG.toUtf8() + "\nwhole " + last;
    const bool classic = gameVersion == QLatin1String(GameVersions::kClassic);
    return StartGuess(earlier, BuildConfig::VERSION_TAG.toUtf8(), classic ? kUnknown : kUnknownNewer, classic);
}

void FilmPlan::begin(double seconds, bool joins) {
    const double wanted = std::max(1., (seconds - kMoving) * kEase + kLast);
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

bool FilmPace::tooFar() const { return hurried && (atSpawn() ? rest(0) / kSpawnFast > kSpawnPatience : rest(0) / kRush > kPatience); }

double FilmPace::settled() const {
    const double over = hurried && inEnding() && !atSpawn() ? std::min(1., std::max(0., 1 - (goalEnd - place) / kStill)) : 0;
    return over * over * (3 - 2 * over);
}

int FilmPace::detail() const {
    // A little ahead of the need: the reader has some pictures already.
    const double slowest = std::min(rate, wanted);
    return !inEnding() || slowest >= 1.3 ? 0 : slowest >= .62 ? 1 : 2;
}

void FilmPace::step(double dt) {
    if (arrived() || dt <= 0)
        return;
    left = std::max(0., left - dt);
    // As many rooms as bring the speed closest to normal.
    // Near the gap it stays with what it wanted: the pictures of the other way would not be there in time.
    if (hurried || room < 0) {
        more = 0;
    } else if (roomEnd() - place > 1.6) {
        double best = 1e9;
        for (int n = 0; n < 40; ++n) {
            const double off = std::abs(std::log(std::max(.05, (rest(n) - kLast) / std::max(.6, left))));
            if (off >= best)
                break;
            best = off;
            more = n;
        }
    }
    const double way = rest(0), even = (rest(more) - kLast) / std::max(.6, left);
    if (hurried && atSpawn()) {
        wanted = std::min(kSpawnFast, std::max(2., way / .25));
    } else if (hurried) {
        // Never faster than the flight is, however much is left: a menu that waits a second longer is better than a rush.
        wanted = std::max(.95, std::min(std::min(kRush, std::max(kFast, way / kLongest)), way / 1.3));
    } else if (room >= 0) {
        wanted = std::min(kFast, std::max(kRoom, even));
    } else {
        // Slow, but not slower, as long as the menu can come any moment; the glide is for one that is long overdue.
        // After a few seconds of gliding it stays with that: faster and slower again for a menu that still does not come would only look nervous.
        const bool glides = even < kSlow * .6 && (glided > 4 || way - kLast >= kSlow * 1.2);
        glided += glides ? dt : 0;
        wanted = glides ? std::max(kCreep, std::min(std::max(kGlide, even), way / kDrift)) : std::min(std::min(kFast, std::max(kSlow, even)), std::max(std::min(kCreep, (way - .1) / 5), (way - .6) / 1.3));
    }
    const double most = hurried ? atSpawn() ? 40. : 1.6 : .9, pull = (wanted - rate) / (hurried ? atSpawn() ? .08 : kTurnsNow : kTurns);
    rate = std::max(.004, rate + std::min(most, std::max(-most, pull)) * dt);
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
        place = std::min(place, hurried ? goalEnd : goalEnd - .1);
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

void Film::expect(double seconds) {
    if (player)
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
double Film::left() const { return player ? player->lands.load() : 0; }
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
