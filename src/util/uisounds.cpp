//
// Interface sounds and a small mixer for them. See uisounds.h.
//

#include "uisounds.h"

#include <QAbstractButton>
#include <QApplication>
#include <QCheckBox>
#include <QCryptographicHash>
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
#include "util/fs.h"

#ifdef Q_OS_WIN
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <mmsystem.h>
#elif defined(Q_OS_LINUX)
#include <QLibrary>
#elif defined(Q_OS_MACOS)
#include <AudioToolbox/AudioToolbox.h>
#endif
#if defined(Q_OS_WIN) || defined(Q_OS_LINUX) || defined(Q_OS_MACOS)
#define ATW_HAS_SOUNDS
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

using Sample = std::vector<float>;  // stereo, interleaved
using Samples = std::map<std::string, Sample>;

struct Mixer {
    std::mutex mutex;
    std::condition_variable wake;
    Samples samples;
    std::vector<Voice> voices;
    bool decoded = false, running = false, retryClick = false;
};

// Kept until the process ends: a sound may still be playing then.
Mixer& mixer() {
    static Mixer& instance = *new Mixer;
    return instance;
}

#ifdef ATW_HAS_SOUNDS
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
            // Keep the opening in sync, but never skip the attack of a short button sound.
            if (frames > kRate / 2)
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

short level(float sum) { return short(32000 * std::tanh(sum)); }
#endif

#ifdef Q_OS_LINUX
// PulseAudio, which PipeWire answers for as well, or else ALSA. Whichever is there is loaded when the first sound plays.
class Output {
public:
    Output() {
        struct { int format; unsigned rate; unsigned char channels; } spec{3, unsigned(kRate), 2};         // 16 bit, little endian
        struct { unsigned most, length, before, least, record; } buffer{~0u, unsigned(kBlock * kBlocks * 4), unsigned(kBlock * 4), unsigned(kBlock * 4), ~0u};
        QLibrary pulse(QStringLiteral("pulse-simple"), 0), alsa(QStringLiteral("asound"), 2);
        pulse.setLoadHints(QLibrary::PreventUnloadHint);
        alsa.setLoadHints(QLibrary::PreventUnloadHint);
        if (pulse.load()) {
            using Open = void* (*)(const char*, const char*, int, const char*, const char*, const void*, const void*, const void*, int*);
            const auto open = reinterpret_cast<Open>(pulse.resolve("pa_simple_new"));
            pulseWrite = reinterpret_cast<decltype(pulseWrite)>(pulse.resolve("pa_simple_write"));
            closeIt = reinterpret_cast<decltype(closeIt)>(pulse.resolve("pa_simple_free"));
            int error = 0;
            if (open && pulseWrite && closeIt && (device = open(nullptr, "ATW Client", 1, nullptr, "Sounds", &spec, nullptr, &buffer, &error)))
                return;
        }
        pulseWrite = nullptr;
        if (alsa.load()) {
            const auto open = reinterpret_cast<int (*)(void**, const char*, int, int)>(alsa.resolve("snd_pcm_open"));
            const auto set = reinterpret_cast<int (*)(void*, int, int, unsigned, unsigned, int, unsigned)>(alsa.resolve("snd_pcm_set_params"));
            alsaWrite = reinterpret_cast<decltype(alsaWrite)>(alsa.resolve("snd_pcm_writei"));
            recover = reinterpret_cast<decltype(recover)>(alsa.resolve("snd_pcm_recover"));
            closeIt = reinterpret_cast<decltype(closeIt)>(alsa.resolve("snd_pcm_close"));
            if (open && set && alsaWrite && recover && closeIt && open(&device, "default", 0, 0) >= 0 && set(device, 2, 3, 2, unsigned(kRate), 1, 50000) < 0) {
                closeIt(device);
                device = nullptr;
            }
        }
    }
    ~Output() {
        if (device)
            closeIt(device);
    }
    bool good() const { return device != nullptr; }
    // Waits until there is room.
    bool write(const std::vector<short>& block) {
        if (pulseWrite)
            return pulseWrite(device, block.data(), block.size() * sizeof(short), nullptr) >= 0;
        const long done = alsaWrite(device, block.data(), kBlock);
        return done >= 0 || recover(device, int(done), 1) >= 0;
    }

private:
    void* device = nullptr;
    int (*pulseWrite)(void*, const void*, size_t, int*) = nullptr;
    long (*alsaWrite)(void*, const void*, unsigned long) = nullptr;
    int (*recover)(void*, int, int) = nullptr;
    int (*closeIt)(void*) = nullptr;
};
#endif

#ifdef Q_OS_MACOS
// A queue to whatever the Mac plays on. It follows by itself when headphones come or go.
class Output {
public:
    Output() {
        AudioStreamBasicDescription format{};
        format.mSampleRate = kRate;
        format.mFormatID = kAudioFormatLinearPCM;
        format.mFormatFlags = kAudioFormatFlagIsSignedInteger | kAudioFormatFlagIsPacked;
        format.mBytesPerPacket = format.mBytesPerFrame = 4;
        format.mFramesPerPacket = 1;
        format.mChannelsPerFrame = 2;
        format.mBitsPerChannel = 16;
        const auto played = [](void* self, AudioQueueRef, AudioQueueBufferRef buffer) { static_cast<Output*>(self)->give(buffer); };
        if (AudioQueueNewOutput(&format, played, this, nullptr, nullptr, 0, &queue) != noErr) {
            queue = nullptr;
            return;
        }
        for (int i = 0; i < kBlocks; ++i)
            if (AudioQueueBufferRef buffer = nullptr; AudioQueueAllocateBuffer(queue, kBlock * 4, &buffer) == noErr)
                empty.push_back(buffer);
    }
    ~Output() {
        if (queue)
            AudioQueueDispose(queue, true);
    }
    bool good() const { return queue != nullptr; }
    // Waits until there is room.
    bool write(const std::vector<short>& block) {
        AudioQueueBufferRef buffer = nullptr;
        {
            std::unique_lock<std::mutex> lock(mutex);
            if (!room.wait_for(lock, std::chrono::seconds(2), [this]() { return !empty.empty(); }))
                return false;
            buffer = empty.back();
            empty.pop_back();
        }
        buffer->mAudioDataByteSize = UInt32(block.size() * sizeof(short));
        std::copy(block.begin(), block.end(), static_cast<short*>(buffer->mAudioData));
        if (AudioQueueEnqueueBuffer(queue, buffer, 0, nullptr) != noErr)
            return false;
        if (!started)
            started = AudioQueueStart(queue, nullptr) == noErr;
        return started;
    }

private:
    void give(AudioQueueBufferRef buffer) {
        std::lock_guard<std::mutex> lock(mutex);
        empty.push_back(buffer);
        room.notify_one();
    }

    AudioQueueRef queue = nullptr;
    bool started = false;
    std::mutex mutex;
    std::condition_variable room;
    std::vector<AudioQueueBufferRef> empty;
};
#endif

void waitForVoices(Mixer& m);

#ifndef Q_OS_WIN
void run() {
    Mixer& m = mixer();
    std::vector<float> sum(kBlock * 2);
    std::vector<short> pcm(kBlock * 2);
    for (;;) {
        waitForVoices(m);
        Output output;
        bool good = output.good();
        for (int silent = 0; good && silent < kRate / kBlock;) {
            {
                std::lock_guard<std::mutex> lock(m.mutex);
                silent = mix(m, sum) ? 0 : silent + 1;
            }
            std::transform(sum.begin(), sum.end(), pcm.begin(), level);
            good = output.write(pcm);
        }
        if (!output.good()) {
            std::lock_guard<std::mutex> lock(m.mutex);
            m.voices.clear();
        }
    }
}
#else
// One output for everything. It closes again after a second of silence.
void run() {
    Mixer& m = mixer();
    std::vector<float> sum(kBlock * 2);
    std::vector<short> pcm[kBlocks];
    WAVEHDR headers[kBlocks]{};
    for (;;) {
        waitForVoices(m);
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
                    pcm[i][k] = level(sum[k]);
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
#ifdef ATW_HAS_SOUNDS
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
#ifdef ATW_HAS_SOUNDS
Sample decodeOgg(const QByteArray& ogg) {
    int channels = 0, rate = 0;
    short* pcm = nullptr;
    const int frames = stb_vorbis_decode_memory(reinterpret_cast<const unsigned char*>(ogg.constData()), ogg.size(), &channels, &rate, &pcm);
    Sample out;
    if (frames > 0 && (channels == 1 || channels == 2) && rate > 0) {
        const int count = int(std::round(double(frames) * kRate / rate));
        out.resize(size_t(count) * 2);
        if (rate == kRate && channels == 2) {
            for (size_t i = 0; i < out.size(); ++i)
                out[i] = pcm[i] / 32768.f;
        } else {
            // A windowed sinc keeps the sharp edge of the 44.1 kHz click.
            constexpr double pi = 3.141592653589793;
            const double cutoff = std::min(1., double(kRate) / rate);
            for (int i = 0; i < count; ++i) {
                const double pos = double(i) * rate / kRate;
                double left = 0, right = 0, weight = 0;
                for (int j = std::max(0, int(pos) - 11); j <= std::min(frames - 1, int(pos) + 12); ++j) {
                    const double x = pi * (pos - j);
                    const double w = (x == 0 ? cutoff : std::sin(x * cutoff) / x) * (.5 + .5 * std::cos(x / 12));
                    left += w * pcm[j * channels];
                    right += w * pcm[j * channels + channels - 1];
                    weight += w;
                }
                out[2 * i] = float(left / (32768 * weight));
                out[2 * i + 1] = float(right / (32768 * weight));
            }
        }
    }
    std::free(pcm);
    return out;
}

Sample bundled(const char* name) {
    QFile file(QStringLiteral(":/res/sounds/%1.ogg").arg(QLatin1String(name)));
    return file.open(QIODevice::ReadOnly) ? decodeOgg(file.readAll()) : Sample{};
}

Sample gameClick() {
    const QByteArray hash("2fe092579d9637e2d160319820ee08e60a237bb7");
    const QString root = FS::getPackageRoot();
    for (const auto& folder : {QStringLiteral("data/lunar/shared/assets/objects/2f/"),
                               QStringLiteral("data/home/AppData/Roaming/.minecraft/lunarclient/assets/objects/2f/")}) {
        QFile file(FS::combinePaths(root, folder + QString::fromLatin1(hash)));
        if (!file.open(QIODevice::ReadOnly) || file.size() != 7046)
            continue;
        const QByteArray ogg = file.readAll();
        if (QCryptographicHash::hash(ogg, QCryptographicHash::Sha1).toHex() == hash)
            return decodeOgg(ogg);
    }
    return {};
}

void buttons(Samples& sounds, Sample base, bool installed) {
    if (base.empty())
        return;
    // The original has a quiet lead-in. Keep it on the plain click only.
    const int first = installed ? 65 * kRate / 1000 : 0;
    auto tap = [&](const char* name, int atMs, double speed, float gain, int ms, float filter) {
        Sample& out = sounds[name];
        const int start = atMs * kRate / 1000, length = ms * kRate / 1000;
        out.resize(2 * (start + length));
        float low[2]{};
        for (int i = 0; i < length; ++i) {
            const double pos = first + i * speed;
            const int frame = int(pos);
            if (frame + 1 >= int(base.size() / 2))
                break;
            const float part = float(pos - frame);
            const float fade = std::min(1.f, float(length - 1 - i) / (kRate / 125));
            for (int c = 0; c < 2; ++c) {
                const int j = frame * 2 + c;
                const float value = base[j] + part * (base[j + 2] - base[j]);
                low[c] += filter * (value - low[c]);
                out[2 * (start + i) + c] += low[c] * gain * fade;
            }
        }
    };
    tap("tab",   0, 1.06, .19f,  65, .60f);
    tap("on",    0,  .88, .13f,  40, .53f);
    tap("on",   46, 1.08, .16f,  53, .53f);
    tap("off",   0, 1.04, .13f,  40, .53f);
    tap("off",  46,  .84, .15f,  58, .53f);
    tap("tick",  0,  .96, .07f,  21, .28f);
    tap("press", 0,  .77, .27f, 140, .65f);
    for (float& value : base)
        value *= .25f;
    sounds["click"] = std::move(base);
}

// Check again only when the audio device wakes after a second of silence.
// No voice is mid-click, and disk access stays off the window thread.
void waitForVoices(Mixer& m) {
    std::unique_lock<std::mutex> lock(m.mutex);
    m.wake.wait(lock, [&m]() { return m.decoded && !m.voices.empty(); });
    if (!m.retryClick)
        return;
    lock.unlock();
    Sample base = gameClick();
    if (base.empty())
        return;
    Samples fresh;
    buttons(fresh, std::move(base), true);
    lock.lock();
    for (auto& entry : fresh)
        m.samples[entry.first].swap(entry.second);
    m.retryClick = false;
}
#endif

void decode(std::vector<const char*> names, bool withButtons = false) {
#ifdef ATW_HAS_SOUNDS
    std::thread([names, withButtons]() {
        Samples found;
        bool installed = false;
        if (withButtons) {
            Sample base = gameClick();
            installed = !base.empty();
            buttons(found, installed ? std::move(base) : bundled("click"), installed);
        }
        for (const char* name : names)
            found[name] = bundled(name);
        Mixer& m = mixer();
        std::lock_guard<std::mutex> lock(m.mutex);
        m.retryClick = withButtons && !installed;
        m.samples.swap(found);
        m.decoded = true;
        m.wake.notify_one();
    }).detach();
#else
    Q_UNUSED(names); Q_UNUSED(withButtons);
#endif
}
}

void UiSounds::prepare() {
    decode({"hello", "techno", "grow", "letters", "square", "ready", "loading"}, true);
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
    case Cue::Techno: return start("techno");
    case Cue::Grow: return start("grow");
    case Cue::Letters: return start("letters");
    case Cue::Ready: return start("ready");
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
