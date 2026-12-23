//
// Interface sounds and a small mixer for them. See uisounds.h.
//

#include "uisounds.h"

#include <QAbstractButton>
#include <QApplication>
#include <QCheckBox>
#include <QEvent>
#include <QFile>
#include <QMouseEvent>
#include <QTabBar>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstdlib>
#include <map>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "config/accentsetting.h"

#ifdef Q_OS_WIN
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <mmsystem.h>
#endif

#define STB_VORBIS_NO_STDIO
#define STB_VORBIS_NO_PUSHDATA_API
#define STB_VORBIS_HEADER_ONLY
#include "../../third_party/stb_vorbis.c"
#undef STB_VORBIS_HEADER_ONLY

namespace {
using Clock = std::chrono::steady_clock;
constexpr int kRate = 48000, kBlock = 480, kBlocks = 5;

struct Voice {
    std::string name;
    Clock::time_point start;    // when it should be heard, even if decoding takes longer
    float left, right;
    double step = 1;            // playback speed, for other notes from one sample
    int fadeIn = 0;             // frames
    bool loop = false;
    double at = 0;
    long long wait = -1;        // frames until it starts, set once mixing begins
    long long played = 0;
    int fadeOut = -1;           // frames left once it is told to end
};

struct Mixer {
    std::mutex mutex;
    std::condition_variable wake;
    std::map<std::string, std::vector<float>> samples;  // stereo, interleaved
    std::vector<Voice> voices;
    bool decoded = false, running = false;
};

// Kept until the process ends: a sound may still be playing then.
Mixer& mixer() {
    static Mixer& instance = *new Mixer;
    return instance;
}

#ifdef Q_OS_WIN
// Adds every voice to one block. Returns false when nothing is left to play.
bool mix(Mixer& m, std::vector<float>& out) {
    std::fill(out.begin(), out.end(), 0.f);
    const auto now = Clock::now();
    for (Voice& v : m.voices) {
        const std::vector<float>& in = m.samples[v.name];
        const long long frames = (long long)(in.size() / 2);
        if (v.wait < 0) {
            const double late = std::chrono::duration<double>(now - v.start).count();
            v.wait = std::max(0LL, (long long)(-late * kRate));
            // A late start skips ahead, so later sounds stay on time with the picture.
            v.at = std::max(0., std::min(late, 0.25) * kRate - kBlock) * v.step;
        }
        for (int i = 0; i < kBlock; ++i) {
            if (v.wait > 0) {
                --v.wait;
                continue;
            }
            if (v.loop && v.at >= frames)
                v.at -= frames;
            const long long a = (long long)v.at, b = v.loop ? (a + 1) % std::max(1LL, frames) : a + 1;
            if (a >= frames || b >= frames || v.fadeOut == 0) {
                v.fadeOut = 0;
                break;
            }
            float gain = v.fadeIn && v.played < v.fadeIn ? float(v.played) / v.fadeIn : 1.f;
            if (v.fadeOut > 0)
                gain *= float(v.fadeOut--) / (kRate * UiSounds::kFadeMs / 1000);
            const float part = float(v.at - a);
            out[i * 2] += (in[a * 2] + (in[b * 2] - in[a * 2]) * part) * v.left * gain * gain;
            out[i * 2 + 1] += (in[a * 2 + 1] + (in[b * 2 + 1] - in[a * 2 + 1]) * part) * v.right * gain * gain;
            v.at += v.step;
            ++v.played;
        }
    }
    m.voices.erase(std::remove_if(m.voices.begin(), m.voices.end(), [](const Voice& v) { return v.fadeOut == 0; }), m.voices.end());
    return !m.voices.empty();
}

// One output for everything. It closes again after a second of silence.
void run() {
    Mixer& m = mixer();
    std::vector<float> sum(kBlock * 2);
    std::vector<short> pcm[kBlocks];
    WAVEHDR headers[kBlocks]{};
    for (;;) {
        {
            std::unique_lock<std::mutex> lock(m.mutex);
            m.wake.wait(lock, [&m]() { return m.decoded && !m.voices.empty(); });
        }
        WAVEFORMATEX format{WAVE_FORMAT_PCM, 2, kRate, kRate * 4, 4, 16, 0};
        const HANDLE done = CreateEventW(nullptr, FALSE, FALSE, nullptr);
        HWAVEOUT device = nullptr;
        if (waveOutOpen(&device, WAVE_MAPPER, &format, DWORD_PTR(done), 0, CALLBACK_EVENT) != MMSYSERR_NOERROR) {
            CloseHandle(done);
            std::lock_guard<std::mutex> lock(m.mutex);
            m.voices.clear();
            continue;
        }
        for (int i = 0; i < kBlocks; ++i) {
            pcm[i].assign(kBlock * 2, 0);
            headers[i] = WAVEHDR{};
            headers[i].lpData = reinterpret_cast<LPSTR>(pcm[i].data());
            headers[i].dwBufferLength = DWORD(pcm[i].size() * 2);
            waveOutPrepareHeader(device, &headers[i], sizeof(WAVEHDR));
            headers[i].dwFlags |= WHDR_DONE;
        }
        bool lost = false;      // headphones pulled out: open whatever is there now
        for (int silent = 0; silent < kRate / kBlock && !lost;) {
            for (int i = 0; i < kBlocks && !lost; ++i) {
                if (!(headers[i].dwFlags & WHDR_DONE))
                    continue;
                {
                    std::lock_guard<std::mutex> lock(m.mutex);
                    silent = mix(m, sum) ? 0 : silent + 1;
                }
                for (size_t k = 0; k < sum.size(); ++k)
                    pcm[i][k] = short(32000 * std::tanh(sum[k]));
                headers[i].dwFlags &= ~DWORD(WHDR_DONE);
                lost = waveOutWrite(device, &headers[i], sizeof(WAVEHDR)) != MMSYSERR_NOERROR;
            }
            WaitForSingleObject(done, 20);
        }
        waveOutReset(device);
        for (WAVEHDR& header : headers)
            waveOutUnprepareHeader(device, &header, sizeof(WAVEHDR));
        waveOutClose(device);
        CloseHandle(done);
    }
}
#endif

void start(const char* name, int delayMs = 0, float gain = 1, float side = 0, double step = 1, bool loop = false, int fadeInMs = 0) {
#ifdef Q_OS_WIN
    if (!AccentSetting::sounds())
        return;
    Mixer& m = mixer();
    Voice voice;
    voice.name = name;
    voice.start = Clock::now() + std::chrono::milliseconds(delayMs);
    voice.left = gain * std::min(1.f, 1 - side);
    voice.right = gain * std::min(1.f, 1 + side);
    voice.step = step;
    voice.loop = loop;
    voice.fadeIn = fadeInMs * kRate / 1000;
    std::lock_guard<std::mutex> lock(m.mutex);
    m.voices.push_back(voice);
    if (!m.running) {
        m.running = true;
        std::thread(run).detach();
    }
    m.wake.notify_one();
#else
    Q_UNUSED(name); Q_UNUSED(delayMs); Q_UNUSED(gain); Q_UNUSED(side); Q_UNUSED(step); Q_UNUSED(loop); Q_UNUSED(fadeInMs);
#endif
}

class ClickFilter : public QObject {
public:
    using QObject::QObject;

protected:
    bool eventFilter(QObject* target, QEvent* event) override {
        if (event->type() != QEvent::MouseButtonPress || static_cast<QMouseEvent*>(event)->button() != Qt::LeftButton)
            return false;
        if (auto* tabs = qobject_cast<QTabBar*>(target)) {
            if (tabs->tabAt(static_cast<QMouseEvent*>(event)->position().toPoint()) >= 0)
                UiSounds::play(UiSounds::Cue::Tab);
        } else if (auto* button = qobject_cast<QAbstractButton*>(target)) {
            if (!button->isEnabled())
                return false;
            if (button->objectName() == QLatin1String("launchButton"))
                UiSounds::play(UiSounds::Cue::Launch);
            else if (qobject_cast<QCheckBox*>(button))
                UiSounds::play(button->isChecked() ? UiSounds::Cue::Off : UiSounds::Cue::On);
            else
                UiSounds::play(UiSounds::Cue::Click);
        }
        return false;
    }
};
}

namespace {
void decode(std::vector<const char*> names) {
#ifdef Q_OS_WIN
    std::thread([names]() {
        std::map<std::string, std::vector<float>> found;
        for (const char* name : names) {
            QFile file(QStringLiteral(":/res/sounds/%1.ogg").arg(QLatin1String(name)));
            if (!file.open(QIODevice::ReadOnly))
                continue;
            const QByteArray ogg = file.readAll();
            int channels = 0, rate = 0;
            short* pcm = nullptr;
            const int frames = stb_vorbis_decode_memory(reinterpret_cast<const unsigned char*>(ogg.constData()), ogg.size(), &channels, &rate, &pcm);
            std::vector<float>& out = found[name];
            if (frames > 0 && channels == 2 && rate == kRate) {
                out.resize(size_t(frames) * 2);
                for (size_t i = 0; i < out.size(); ++i)
                    out[i] = pcm[i] / 32768.f;
            }
            std::free(pcm);
        }
        Mixer& m = mixer();
        std::lock_guard<std::mutex> lock(m.mutex);
        m.samples.swap(found);
        m.decoded = true;
        m.wake.notify_one();
    }).detach();
#else
    Q_UNUSED(names);
#endif
}
}

void UiSounds::prepare() {
    decode({"hello", "click", "tab", "on", "off", "tick", "press", "grow", "letters", "square", "loading"});
}

void UiSounds::playClosing() {
    decode({"close"});
    start("close");
}

void UiSounds::play(Cue cue) {
    switch (cue) {
    case Cue::Hello: return start("hello");
    case Cue::Click: return start("click");
    case Cue::Launch: return start("press");
    case Cue::Tab: return start("tab");
    case Cue::On: return start("on");
    case Cue::Off: return start("off");
    case Cue::Tick: return start("tick");
    }
}

void UiSounds::playOpening(bool fromIcon) {
    if (fromIcon)
        start("press");
    start("grow", fromIcon ? 20 : 170);
    start("letters", fromIcon ? 620 : 150);
    start("loading", fromIcon ? 700 : 300, 1, 0, 1, true, 1800);
}

void UiSounds::playSquare(float side) {
    // Steps from A5 along D major pentatonic; the sample itself is A5.
    static const int tune[] = {-7, 0, -3, 2, -5, 0, 5, -3, 2, 7, 0, 5, 2, 9, 5, 7};
    static int next = 0;
    start("square", 0, next % 2 ? .75f : 1.f, side * .6f, std::pow(2., tune[next % 16] / 12.));
    ++next;
}

void UiSounds::endLoading() {
    Mixer& m = mixer();
    std::lock_guard<std::mutex> lock(m.mutex);
    for (Voice& voice : m.voices)
        if (voice.loop && voice.fadeOut < 0)
            voice.fadeOut = kRate * kFadeMs / 1000;
}

void UiSounds::attachToApplication() {
    qApp->installEventFilter(new ClickFilter(qApp));
}

// The decoder, last because it defines one-letter macros.
#if defined(__GNUC__)
#pragma GCC diagnostic ignored "-Wall"
#pragma GCC diagnostic ignored "-Wextra"
#endif
#include "../../third_party/stb_vorbis.c"
