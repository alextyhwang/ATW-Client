// Prototype of a cinematic start. See docs/research/cinematic-launch.md. Not part of ATW Client.
#include "packs.h"
#include "relief.h"
#include <QElapsedTimer>
#include <QGuiApplication>
#include <QOffscreenSurface>
#include <QPainter>
#include <QProcess>
#include <QScreen>
#include <QTextStream>
#include <QWindow>
#include <cstdio>
#ifdef Q_OS_WIN
#include <windows.h>
#include <psapi.h>
#endif

#undef near
#undef far
#include <QThread>

static QStringList args;
static QString opt(const char* name, const QString& otherwise = {}) { const int i = int(args.indexOf("--" + QString(name))); return i >= 0 && i + 1 < args.size() ? args[i + 1] : otherwise; }
static bool flag(const char* name) { return args.contains("--" + QString(name)); }

#include "recipe.h"
static double cpuSeconds() {
#ifdef Q_OS_WIN
    FILETIME a, b, k, u; GetProcessTimes(GetCurrentProcess(), &a, &b, &k, &u);
    auto s = [](FILETIME t) { return double((quint64(t.dwHighDateTime) << 32) | t.dwLowDateTime) / 1e7; };
    return s(k) + s(u);
#else
    timespec t; clock_gettime(CLOCK_PROCESS_CPUTIME_ID, &t); return double(t.tv_sec) + double(t.tv_nsec) / 1e9;
#endif
}
static double memoryMb(bool peak = false) {
#ifdef Q_OS_WIN
    PROCESS_MEMORY_COUNTERS_EX m{}; GetProcessMemoryInfo(GetCurrentProcess(), reinterpret_cast<PROCESS_MEMORY_COUNTERS*>(&m), sizeof m); return double(peak ? m.PeakWorkingSetSize : m.PrivateUsage) / 1048576;
#else
    QFile f("/proc/self/status"); if (!f.open(QIODevice::ReadOnly)) return 0;
    for (const QByteArray& l : f.readAll().split('\n')) if (l.startsWith(peak ? "VmHWM:" : "RssAnon:")) return l.mid(8).trimmed().split(' ')[0].toDouble() / 1024;
    return 0;
#endif
}
static QElapsedTimer born;
static void told(const char* what) { static double last = 0; const double now = double(born.nsecsElapsed()) / 1e6; std::printf("%8.1f ms  +%6.1f  %s\n", now, now - last, what); std::fflush(stdout); last = now; }

// The camera's way, one place per line, as passage.py writes it.
struct Way {
    std::vector<Pose> loop, end; int rate = 240;
    static std::vector<Pose> read(const QString& path) {
        std::vector<Pose> out; QFile f(path); if (!f.open(QIODevice::ReadOnly)) return out;
        for (const QByteArray& line : f.readAll().split('\n')) { const QList<QByteArray> n = line.simplified().split(' '); if (n.size() < 7) continue; Pose p; p.eye = QVector3D(float(n[0].toDouble() - 3792), float(n[1].toDouble() - 90), float(n[2].toDouble() - 4000)); p.yaw = n[3].toFloat(); p.pitch = n[4].toFloat(); p.roll = n[5].toFloat(); p.fov = n[6].toFloat(); out.push_back(p); }
        return out;
    }
    static Pose mix(const Pose& a, const Pose& b, float t) { Pose p; p.eye = a.eye + (b.eye - a.eye) * t; float y = std::remainder(b.yaw - a.yaw, 360.f); p.yaw = a.yaw + y * t; p.pitch = a.pitch + (b.pitch - a.pitch) * t; p.roll = a.roll + (b.roll - a.roll) * t; p.fov = a.fov + (b.fov - a.fov) * t; return p; }
    // Seconds since the start, with the loop left after "loops" rounds.
    Pose at(double t, int loops) const {
        double f = t * rate; const double all = double(loop.size()) * loops;
        if (f < 0) { const int n = int(loop.size()); f += n; }
        if (f < all) { f = std::fmod(f, double(loop.size())); const int i = int(f); const Pose& a = loop[size_t(i)]; Pose b = i + 1 < int(loop.size()) ? loop[size_t(i) + 1] : a; return mix(a, b, float(f - i)); }
        f = std::min(f - all, double(end.size() - 1)); const int i = int(f); return mix(end[size_t(i)], end[std::min(size_t(i) + 1, end.size() - 1)], float(f - i));
    }
    double seconds(int loops) const { return double(loop.size() * size_t(loops) + end.size()) / rate; }
};

struct Stage {
    World world; Assets assets; Light light; Painter painter; Way way; Mesh made;
    std::vector<Key> keys; std::vector<QImage> pictures; int loopKeys = 0;
    std::vector<float> along;           // of the way's places
    void files() {
        for (const QString& p : opt("pack").split(';', Qt::SkipEmptyParts)) assets.add(p);
        assets.add(opt("base"));
        assets.texture("minecraft:block/water_still"); assets.texture("minecraft:block/lava_still");
        const QString built = opt("scene");
        world.size(208 + 150, 84, 116);
        world.stamp(built + "/ice.vox", 208); world.stamp(built + "/passage.vox", 0);
        for (int y = 19; y <= 27; ++y) for (int z = 76; z <= 85; ++z) for (int x = 228; x <= 239; ++x) world.cells[world.at(x, y, z)] = 0;     // a pillar in the way
        told("blocks read");
        world.dress(assets);
        told("models and textures from client.jar");
        QFile f(opt("light"));
        if (flag("bake")) { light.bake(world, opt("rays", "96").toInt()); told("light baked"); if (f.open(QIODevice::WriteOnly)) f.write(light.pack()); f.close(); std::printf("light file %.2f MB, %zu blocks\n", double(f.size()) / 1048576, light.cubes.size() / 6); }
        else if (!f.open(QIODevice::ReadOnly) || !light.unpack(world, f.readAll())) qFatal("no light, use --bake");
        else told("light unpacked");
        way.loop = Way::read(opt("way") + "/loop.txt"); way.end = Way::read(opt("way") + "/ending.txt");
        std::vector<int> layers; for (size_t i = 0; i < assets.textures.size(); ++i) layers.push_back(int(i));
        made = mesh(world, light, layers, opt("threads", "0").toInt());
        told("mesh");
        std::printf("%zu quads, %zu water, %.1f MB, %zu textures\n", made.solid.size() / 4, made.water.size() / 4, double((made.solid.size() + made.water.size()) * sizeof(Vertex)) / 1048576, assets.textures.size());
        if (!opt("keys").isEmpty()) {
            const std::vector<Pose> all = Way::read(opt("keys") + "/keys.txt");
            const int every = opt("every", "2").toInt(); int number = 0, from = 0;
            for (size_t i = 0; i < all.size(); ++i) if (all[i].eye.x() < 208 - 60 - .01f) ++from;
            for (int i = 0; i < int(all.size()); ++i) {
                const bool looped = i < from;
                if ((looped ? i : i - from) % every && i + 1 != int(all.size())) continue;
                Key k; k.pose = all[size_t(i)]; k.file = QString("%1/color_%2.%3").arg(opt("keys")).arg(i + 1, 3, 10, QChar('0')).arg(opt("keytype", "png"));
                if (looped) ++loopKeys;
                keys.push_back(k); ++number;
            }
            for (const Key& k : keys) pictures.push_back(QImage(k.file).convertToFormat(QImage::Format_RGB32));
            told("pictures decoded");
            std::printf("%zu pictures, %d of them in the loop\n", keys.size(), loopKeys);
        }
    }
    void upload(GL* gl, int w, int h) {
        painter.start(gl); told("shaders");
        painter.resize(w, h);
        painter.textures(assets, 64); painter.load(made); painter.loadAir(light); told("uploaded");
        painter.shadows(world, opt("shadow", "3072").toInt());
        gl->glFinish(); told("shadow picture");
        painter.exposure = opt("exposure", "1.15").toFloat(); painter.taps = opt("taps", "8").toInt(); painter.steps = opt("steps", "20").toInt(); painter.thick = opt("thick", "0.020").toFloat();
        painter.fog = !flag("nofog"); painter.bloom = !flag("nobloom"); painter.reflect = !flag("nomirror");
    }
    // Which two pictures, and how far between them. In the loop the picture after the last is the first of the ending, which shows the same.
    float choose(const Pose& p, bool looping) {
        const int from = looping ? 0 : loopKeys, to = looping ? loopKeys : int(keys.size());
        auto place = [&](int i) { return keys[size_t(i)].pose.eye; };
        int a = from; float share = 0, best = 1e9f;
        for (int i = from; i < to; ++i) {
            const int j = i + 1 < int(keys.size()) ? i + 1 : i; if (looping && j == loopKeys) { const float l = place(i).x(); if (p.eye.x() < l) continue; }
            const QVector3D d = place(j) - place(i); const float l = d.lengthSquared(); const float t = l > 0 ? QVector3D::dotProduct(p.eye - place(i), d) / l : 0;
            const float u = qBound(0.f, t, 1.f), off = (p.eye - place(i) - d * u).length(); if (off < best - 1e-4f) { best = off; a = i; share = u; }
        }
        const int b = std::min(a + 1, int(keys.size()) - 1);
        // Two slots; a picture stays where it is while it is still wanted.
        for (int want : {a, b}) if (painter.slot[0].key != want && painter.slot[1].key != want) { const int other = want == a ? b : a; const int s = painter.slot[0].key == other ? 1 : 0; painter.put(s, want, keys[size_t(want)].pose, pictures[size_t(want)]); }
        if (painter.slot[1].key == a && a != b) { std::swap(painter.slot[0], painter.slot[1]); }
        if (flag("say")) std::printf("%.2f %d %d share %.2f slots %d %d\n", p.eye.x(), a, b, share, painter.slot[0].key, painter.slot[1].key);
        share = share * share * (3 - 2 * share);
        return share;
    }
    void draw(GL* gl, GLuint to, double t, double shutter, int loops) {
        const Pose now = way.at(t, loops); Pose was = way.at(std::max(0., t) - shutter, loops);
        if (was.eye.x() - now.eye.x() > 30) was.eye.setX(was.eye.x() - 64);
        float share = -1;
        if (!keys.empty()) share = choose(now, t * way.rate < double(way.loop.size()) * loops);
        Q_UNUSED(gl);
        painter.draw(world, now, was, to, float(t), flag("noblur") ? 0.f : 1.f, share);
    }
};

struct Timers {     // the card's own time for a picture
    using Gen = void(QOPENGLF_APIENTRYP)(GLsizei, GLuint*); using Begin = void(QOPENGLF_APIENTRYP)(GLenum, GLuint); using End = void(QOPENGLF_APIENTRYP)(GLenum); using Get = void(QOPENGLF_APIENTRYP)(GLuint, GLenum, GLuint64*);
    Begin begin; End end; Get get; GLuint id[4]; int n = 0; std::vector<double> ms;
    void start(QOpenGLContext* c) { reinterpret_cast<Gen>(c->getProcAddress("glGenQueries"))(4, id); begin = reinterpret_cast<Begin>(c->getProcAddress("glBeginQuery")); end = reinterpret_cast<End>(c->getProcAddress("glEndQuery")); get = reinterpret_cast<Get>(c->getProcAddress("glGetQueryObjectui64v")); }
    void open() { if (n >= 4) { GLuint64 v = 0; get(id[n % 4], 0x8866, &v); ms.push_back(double(v) / 1e6); } begin(GL_TIME_ELAPSED, id[n % 4]); }
    void close() { end(GL_TIME_ELAPSED); ++n; }
};
static void spread(const char* what, std::vector<double> v) { if (v.empty()) return; std::sort(v.begin(), v.end()); double s = 0; for (double x : v) s += x; std::printf("%s ms: mean %.2f  median %.2f  99%% %.2f  most %.2f\n", what, s / double(v.size()), v[v.size() / 2], v[v.size() * 99 / 100], v.back()); }

int main(int argc, char** argv) {
    born.start();
    QGuiApplication app(argc, argv);
    args = app.arguments();
    told("program");
    if (!opt("recipe").isEmpty()) { const QStringList z = opt("size", "640x360").split('x'); return Recipe::make(opt("base"), opt("recipe"), z[0].toInt(), z[1].toInt(), opt("fine", "2").toInt()) ? 0 : 1; }
    const QStringList wh = opt("size", "1920x1080").split('x');
    const int W = wh[0].toInt(), H = wh[1].toInt();
    QSurfaceFormat form; form.setVersion(3, 3); form.setProfile(QSurfaceFormat::CoreProfile); form.setSwapInterval(flag("novsync") ? 0 : 1); form.setDepthBufferSize(0);
    QOpenGLContext context; context.setFormat(form);
    if (!context.create()) qFatal("no OpenGL 3.3");
    told("graphics driver");
    std::unique_ptr<QWindow> window; QOffscreenSurface off; QSurface* surface = &off;
    if (flag("window")) { window = std::make_unique<QWindow>(); window->setSurfaceType(QSurface::OpenGLSurface); window->setFormat(form); window->setFlags(Qt::FramelessWindowHint); window->resize(W, H); window->show(); app.processEvents(); surface = window.get(); }
    else { off.setFormat(form); off.create(); }
    context.makeCurrent(surface);
    GL* gl = context.extraFunctions();
    std::printf("%s | %s\n", reinterpret_cast<const char*>(gl->glGetString(GL_RENDERER)), reinterpret_cast<const char*>(gl->glGetString(GL_VERSION)));
    told("window");
    if (!opt("packs").isEmpty()) {      // a preview: "one.zip;two.zip", each over the game's own; "-" is the game alone
        Painter p; p.start(gl); p.cold = false; p.fog = false; p.exposure = opt("exposure", "0.62").toFloat(); p.reflect = false; p.resize(W, H); Target to; to.make(gl, W, H, GL_RGBA8, false);
        PackScene s; s.build(opt("base"), flag("old")); told("scene");
        const QStringList all = opt("packs").split(';'); const int across = opt("across", "3").toInt(), rounds = opt("rounds", "2").toInt(); const double each = opt("each", "2.4").toDouble();
        QImage sheet(W * across, H * ((int(all.size()) + across - 1) / across), QImage::Format_RGB32); QPainter q(&sheet);
        QProcess ff; if (!opt("film").isEmpty()) { ff.setProcessChannelMode(QProcess::ForwardedChannels); ff.start("ffmpeg", QStringList{"-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", QString("%1x%2").arg(W).arg(H), "-r", "60", "-i", "-", "-c:v", "libx264", "-preset", "fast", "-crf", "17", "-pix_fmt", "yuv420p", opt("film")}); ff.waitForStarted(); }
        double clock = 0;
        for (int round = 0; round < rounds; ++round) for (int i = 0; i < all.size(); ++i) {
            QElapsedTimer t; t.start(); QImage over; const QStringList list = all[i] == "-" ? QStringList() : all[i].split('|');
            const PackScene::Cost c = s.show(p, list, opt("most", "128").toInt(), &over, W, H);
            p.shadows(s.world, 2048);
            auto picture = [&] { p.draw(s.world, s.pose(clock), s.pose(clock), to.frame, float(clock), 0); };
            picture(); gl->glFinish(); const double ms = double(t.nsecsElapsed()) / 1e6;
            std::printf("round %d  %6.1f ms  (open %.1f, models and pictures read %.1f, mesh %.1f, to the card %.1f, items %.1f)  %d textures of the pack, %d px  %s\n", round + 1, ms, c.open, c.models, c.mesh, c.upload, c.items, c.own, p.layerSize, qPrintable(all[i].section('/', -1)));
            const int frames = ff.state() == QProcess::Running && round + 1 == rounds ? int(each * 60) : 1;
            for (int f = 0; f < frames; ++f) {
                picture(); clock += 1 / 60. * (frames > 1);
                QImage im(W, H, QImage::Format_RGBA8888); gl->glBindFramebuffer(GL_FRAMEBUFFER, to.frame); gl->glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, im.bits());
                QImage done = im.mirrored().convertToFormat(QImage::Format_ARGB32_Premultiplied); { QPainter o(&done); o.drawImage(0, 0, over); }
                if (!f) q.drawImage(i % across * W, i / across * H, done);
                if (frames > 1) { ff.write(reinterpret_cast<const char*>(done.constBits()), done.sizeInBytes()); while (ff.bytesToWrite() > 0) ff.waitForBytesWritten(); }
            }
        }
        q.end(); sheet.save(opt("out")); if (ff.state() == QProcess::Running) { ff.closeWriteChannel(); ff.waitForFinished(-1); }
        std::printf("memory %.0f MB\n", memoryMb()); return 0;
    }
    if (!opt("relief").isEmpty()) {     // "name:fov:forward:side;...": pictures with depth
        Target to; to.make(gl, W, H, GL_RGBA8, true); Relief r; Timers timers; timers.start(&context); const double each = opt("each", "3.2").toDouble(); QStringList all = opt("relief").split(';');
        QProcess ff; if (!opt("film").isEmpty()) { ff.setProcessChannelMode(QProcess::ForwardedChannels); ff.start("ffmpeg", QStringList{"-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", QString("%1x%2").arg(W).arg(H), "-r", "60", "-i", "-", "-vf", "vflip", "-c:v", "libx264", "-preset", "fast", "-crf", "17", "-pix_fmt", "yuv420p", opt("film")}); ff.waitForStarted(); }
        QByteArray bytes(W * H * 4, 0);
        for (const QString& one : all) {
            const QStringList o = one.split(':'); QElapsedTimer t; t.start(); r.start(gl, opt("layers") + "/" + o[0], o[1].toFloat(), float(W) / float(H)); gl->glFinish(); std::printf("%s ready in %.0f ms\n", qPrintable(o[0]), double(t.nsecsElapsed()) / 1e6);
            const int n = ff.state() == QProcess::Running ? int(each * 60) : 400; const float ahead = o[2].toFloat(), side = o[3].toFloat();
            for (int i = 0; i < n; ++i) {
                const float x = std::min(1.f, float(i) / float(n) / .86f), k = 1 - std::pow(1 - x, 3.2f), left = 1 - k;
                timers.open(); r.draw(gl, to.frame, W, H, QVector3D(side * left, side * .15f * left, -ahead * left), -side * left * 1.2f, side * left * 1.0f, 1 - .10f * left, left < .035f); timers.close();
                if (ff.state() == QProcess::Running) { gl->glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, bytes.data()); ff.write(bytes); while (ff.bytesToWrite() > 0) ff.waitForBytesWritten(); } else gl->glFlush();
            }
        }
        if (ff.state() == QProcess::Running) { ff.closeWriteChannel(); ff.waitForFinished(-1); }
        spread("card", timers.ms); std::printf("memory %.0f MB\n", memoryMb()); return 0;
    }
    Stage stage; stage.files(); stage.upload(gl, W, H);
    Target out; out.make(gl, W, H, GL_RGBA8, false);
    const int loops = opt("loops", "1").toInt();

    if (!opt("shots").isEmpty()) {      // seconds, split by commas
        QImage sheet(W * 3, H * ((int(opt("shots").split(',').size()) + 2) / 3), QImage::Format_RGB32); QPainter p(&sheet); int n = 0;
        for (const QString& s : opt("shots").split(',')) {
            stage.draw(gl, out.frame, s.toDouble(), 1 / 120., loops);
            QImage i(W, H, QImage::Format_RGBA8888); gl->glBindFramebuffer(GL_FRAMEBUFFER, out.frame); gl->glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, i.bits());
            p.drawImage(n % 3 * W, n / 3 * H, i.mirrored()); ++n;
        }
        p.end(); sheet.save(opt("out")); told("pictures saved"); return 0;
    }
    if (!opt("film").isEmpty()) {
        QProcess ff; const int rate = opt("fps", "60").toInt();
        ff.setProcessChannelMode(QProcess::ForwardedChannels);
        ff.start(opt("ffmpeg", "ffmpeg"), QStringList{"-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", QString("%1x%2").arg(W).arg(H), "-r", QString::number(rate), "-i", "-", "-vf", "vflip"} + opt("encode", "-c:v libx264 -preset veryfast -crf 12 -pix_fmt yuv420p").split(' ') + QStringList{opt("film")});
        if (!ff.waitForStarted()) qFatal("no ffmpeg");
        const int n = int(stage.way.seconds(loops) * rate); QByteArray bytes(W * H * 4, 0);
        for (int i = 0; i < n; ++i) { stage.draw(gl, out.frame, double(i) / rate, .5 / rate, loops); gl->glBindFramebuffer(GL_FRAMEBUFFER, out.frame); gl->glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, bytes.data()); ff.write(bytes); while (ff.bytesToWrite() > 0) ff.waitForBytesWritten(); }
        ff.closeWriteChannel(); ff.waitForFinished(-1); told("film"); return 0;
    }
    // Measure: draw for some seconds, on the screen or beside it.
    Timers timers; timers.start(&context);
    const double seconds = opt("bench", "6").toDouble(); std::vector<double> gaps, work;
    stage.draw(gl, window ? context.defaultFramebufferObject() : out.frame, 0, 1 / 120., 1000); if (window) context.swapBuffers(window.get()); else gl->glFinish(); told("first picture");
    QElapsedTimer run; run.start(); const double cpu = cpuSeconds(); qint64 last = 0; int frames = 0; long long quads = 0;
    const double cap = opt("cap", "0").toDouble();
    while (run.nsecsElapsed() < seconds * 1e9) {
        const qint64 now = run.nsecsElapsed(); if (frames) gaps.push_back(double(now - last) / 1e6); last = now;
        timers.open(); stage.draw(gl, window ? context.defaultFramebufferObject() : out.frame, std::fmod(double(now) / 1e9, stage.way.seconds(1)), 1 / 120., 1); timers.close();
        work.push_back(double(run.nsecsElapsed() - now) / 1e6);
        if (window) { context.swapBuffers(window.get()); app.processEvents(); } else gl->glFlush();
        if (cap > 0) { const qint64 until = now + qint64(1e9 / cap); if (run.nsecsElapsed() < until) QThread::usleep(ulong((until - run.nsecsElapsed()) / 1000)); }
        ++frames; quads += stage.painter.drawn;
    }
    std::printf("%d pictures in %.1f s = %.0f a second, %lld quads each\n", frames, seconds, frames / seconds, quads / std::max(1, frames));
    spread("card", timers.ms); spread("own work", work); spread("between pictures", gaps);
    std::printf("processor %.0f %% of one core, memory %.0f MB (most %.0f)\n", (cpuSeconds() - cpu) / seconds * 100, memoryMb(), memoryMb(true));
    return 0;
}
