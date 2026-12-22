//
// Game settings - memory, JRE, Minecraft dir, JVM args.
//

#include "gamepage.h"

#include <QVBoxLayout>
#include <QLabel>
#include <QPushButton>
#include <QFileDialog>
#include <QGroupBox>
#include <QCheckBox>
#include <QAbstractItemView>
#include <QComboBox>
#include <QStyledItemDelegate>
#include <QEvent>

#include "gui/style/atwtheme.h"
#include "gui/style/accent.h"
#include "gui/widgets/accentpicker.h"
#include "gui/widgets/filechooser.h"
#include "gui/widgets/pixelslider.h"
#include "gui/widgets/pixeltoggle.h"
#include "gui/widgets/widgetutils.h"
#include <QDesktopServices>
#include <QUrl>
#include <QStandardPaths>

#include "config/accentsetting.h"
#include "core/versions/gameversions.h"
#include "util/fs.h"
#include "util/uisounds.h"

#include "util/systemmemory.h"

using namespace AtwTheme;

static QString memoryLabelText(int mib) {
    return QString::number(mib / 1024.0, 'f', 1) + QStringLiteral("GB");
}

GamePage::GamePage(Config& config, QWidget *parent) : ConfigurationPage(config, parent) {
    // Figma card content: groups 14 px apart; each label block is 24 px.
    QVBoxLayout* mainLayout = new QVBoxLayout();
    mainLayout->setSpacing(Metrics::GroupGap);
    mainLayout->setContentsMargins(0, 0, 0, 0);

    // Not in the Figma frame: the first row picks the Minecraft version. Its options, worlds and
    // packs are its own, so changing it here changes what the Mods and Packs tabs show.
    version = new QComboBox();
    version->setAccessibleName(QStringLiteral("Minecraft Version"));
    version->setMinimumWidth(190);
    version->setMaxVisibleItems(12);
    // Opens below the field as a scrolling list instead of over it.
    version->setItemDelegate(new QStyledItemDelegate(version));   // the style's own one ignores the row height
    version->setStyleSheet(QStringLiteral("QComboBox { combobox-popup: 0; } QComboBox QAbstractItemView::item { min-height: 24px; padding-left: 4px; }"));
    version->view()->setVerticalScrollBarPolicy(Qt::ScrollBarAlwaysOn);
    version->setCursor(Qt::PointingHandCursor);
    for (const GameVersions::Version& each : GameVersions::all()) {
        version->addItem(each.id + (each.hasMods() ? QString() : QStringLiteral("  (no ATW mods)")), each.id);
        version->setItemData(version->count() - 1, each.classic() ? QStringLiteral("The original ATW Client, with every mod")
                             : !each.hasMods() ? QStringLiteral("Lunar as it is. The ATW mods and menus don't exist for this version")
                             : each.vulkan ? QStringLiteral("Minecraft's own Vulkan renderer") : QStringLiteral("Minecraft's own OpenGL renderer"), Qt::ToolTipRole);
    }
    // Scrolling the page must not change the version under the pointer.
    version->setFocusPolicy(Qt::StrongFocus);
    version->installEventFilter(this);
    connect(version, qOverload<int>(&QComboBox::activated), this, [this](int) {
        UiSounds::play(UiSounds::Cue::Tick);
        this->config.gameVersion = version->currentData().toString();
        this->config.save();
        showVersion();
        emit versionPicked();
    });
    QHBoxLayout* versionLayout = new QHBoxLayout();
    versionLayout->setSpacing(0);
    versionLayout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Minecraft Version"), Metrics::ToggleHeight));
    versionLayout->addStretch();
    versionLayout->addWidget(version, 0, Qt::AlignVCenter);
    mainLayout->addLayout(versionLayout);

    unsigned long long systemMemory = Atw::systemMemoryBytes();
    size_t mibMemory = (size_t)(systemMemory / 1024 / 1024);
    // Fixed 512 MiB steps; RAM/16 steps produced odd sizes such as 4067 MiB.
    size_t pageStep = 512;

    QHBoxLayout* memLabelLayout = new QHBoxLayout();
    memLabelLayout->setSpacing(0);
    QLabel* memoryLabel = WidgetUtils::fieldLabel(QStringLiteral("Memory"));
    QLabel* memoryValLabel = WidgetUtils::fieldValue();
    memLabelLayout->addWidget(memoryLabel);
    memLabelLayout->addStretch();
    memLabelLayout->addWidget(memoryValLabel);

    memorySlider = new PixelSlider();
    memorySlider->setMinimum(1024);
    memorySlider->setMaximum(mibMemory);
    memorySlider->setPageStep(pageStep);
    memorySlider->setSingleStep(256);
    memorySlider->setAccessibleName(QStringLiteral("Memory"));

    connect(memorySlider, &QSlider::valueChanged, [this, memoryValLabel](int val){
        // One tick for each half gigabyte the thumb passes.
        if (memorySlider->isSliderDown() && val / 512 != memoryNotch)
            UiSounds::play(UiSounds::Cue::Tick);
        memoryNotch = val / 512;
        memoryValLabel->setText(memoryLabelText(val));
    });

    QVBoxLayout* memorySliderContainer = new QVBoxLayout();
    memorySliderContainer->setSpacing(0);
    memorySliderContainer->addLayout(memLabelLayout);
    memorySliderContainer->addWidget(memorySlider);

    jrePath = new FileChooser(QFileDialog::ExistingFile);
    jrePath->setPlaceholderText(QStringLiteral("Bundled Java runtime"));
    jrePath->setAccessibleLabel(QStringLiteral("JRE Path"));
    QVBoxLayout* jreContainer = WidgetUtils::fieldGroup(WidgetUtils::fieldLabel(QStringLiteral("JRE Path")), jrePath);

    minecraftPathChooser = new FileChooser(QFileDialog::Directory);
    minecraftPathChooser->setPlaceholderText(QStringLiteral("Default Minecraft folder"));
    minecraftPathChooser->setAccessibleLabel(QStringLiteral("Minecraft Path"));
    QVBoxLayout* minecraftContainer =
        WidgetUtils::fieldGroup(WidgetUtils::fieldLabel(QStringLiteral("Minecraft Path")), minecraftPathChooser);

#ifdef ATW_TEST_PORTABLE
    javaProfile = new QComboBox();
    javaProfile->addItem(QStringLiteral("Stable G1, recommended"), QStringLiteral("stable-g1"));
    javaProfile->addItem(QStringLiteral("GraalVM experimental"), QStringLiteral("graal-experimental"));
    javaProfile->addItem(QStringLiteral("Low-pause experimental (Java 21+)"), QStringLiteral("low-pause"));
    QVBoxLayout* profileContainer =
        WidgetUtils::fieldGroup(WidgetUtils::fieldLabel(QStringLiteral("Java Profile")), javaProfile);

    QHBoxLayout* largePagesLayout = new QHBoxLayout();
    largePagesLayout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Use Large Pages"), Metrics::ToggleHeight));
    useLargePages = new PixelToggle();
    useLargePages->setAccessibleName(QStringLiteral("Use Large Pages"));
    largePagesLayout->addStretch();
    largePagesLayout->addWidget(useLargePages);

    QHBoxLayout* gpuReminderLayout = new QHBoxLayout();
    gpuReminderLayout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Discrete GPU Reminder"), Metrics::ToggleHeight));
    showGpuReminder = new PixelToggle();
    showGpuReminder->setAccessibleName(QStringLiteral("Discrete GPU Reminder"));
    gpuReminderLayout->addStretch();
    gpuReminderLayout->addWidget(showGpuReminder);
#endif

    jvmArgs = new QPlainTextEdit();
    jvmArgs->setObjectName(QStringLiteral("jvmArgs"));
    jvmArgs->setAccessibleName(QStringLiteral("Custom JVM Arguments"));
    jvmArgs->setTabChangesFocus(true);
    // Figma box is 126 px. The rows added below it take their height from here,
    // down to two lines of text, before the page needs to scroll.
    jvmArgs->setMinimumHeight(48);
    jvmArgs->setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Expanding);
    QVBoxLayout* jvmArgsGroup =
        WidgetUtils::fieldGroup(WidgetUtils::fieldLabel(QStringLiteral("Custom JVM Arguments")), jvmArgs);
    jvmArgsGroup->setStretch(1, 1);

    QHBoxLayout* toggleLayout = new QHBoxLayout();
    toggleLayout->setSpacing(0);
    toggleLayout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Launcher Open after Launch"), Metrics::ToggleHeight));
    closeOnLaunch = new PixelToggle();
    closeOnLaunch->setAccessibleName(QStringLiteral("Launcher Open after Launch"));
    closeOnLaunch->setChecked(!config.closeOnLaunch); // Note: we should probably map this properly
    toggleLayout->addStretch();
    toggleLayout->addWidget(closeOnLaunch, 0, Qt::AlignVCenter);

    // Not in the Figma frame: the accent row takes its height from the JVM box.
    QHBoxLayout* accentLayout = new QHBoxLayout();
    accentLayout->setSpacing(0);
    AccentPicker* accentPicker = new AccentPicker(AccentPicker::Layout::Row);
    accentLayout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Accent Color"), accentPicker->sizeHint().height()));
    accentLayout->addStretch();
    accentLayout->addWidget(accentPicker, 0, Qt::AlignVCenter);
    connect(accentPicker, &AccentPicker::picked, this, [this](const QString& id) {
        if (!AccentController::instance()->choose(id))
            emit accentSaveFailed();
    });

    // Also not in the Figma frame. Kept in config/theme.json because the game reads it too.
    QHBoxLayout* soundLayout = new QHBoxLayout();
    soundLayout->setSpacing(0);
    soundLayout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Interface Sounds"), Metrics::ToggleHeight));
    PixelToggle* sounds = new PixelToggle();
    sounds->setAccessibleName(QStringLiteral("Interface Sounds"));
    sounds->setChecked(AccentSetting::sounds());
    soundLayout->addStretch();
    soundLayout->addWidget(sounds, 0, Qt::AlignVCenter);
    connect(sounds, &QAbstractButton::toggled, this, [](bool on) {
        AccentSetting::saveSounds(on);
        if (on)
            UiSounds::play(UiSounds::Cue::On);
    });

    mainLayout->addLayout(memorySliderContainer);
    mainLayout->addLayout(minecraftContainer);
    mainLayout->addLayout(jreContainer);
#ifdef ATW_TEST_PORTABLE
    mainLayout->addLayout(profileContainer);
    mainLayout->addLayout(largePagesLayout);
    mainLayout->addLayout(gpuReminderLayout);
#endif
    mainLayout->addLayout(jvmArgsGroup, 1);
    mainLayout->addLayout(accentLayout);
    mainLayout->addLayout(soundLayout);
    mainLayout->addLayout(toggleLayout);

    setLayout(mainLayout);
}

// The folder and Java chosen here belong to 1.8.9; the other versions bring their own.
void GamePage::showVersion() {
    const bool classic = GameVersions::find(config.gameVersion).classic();
    for (QWidget* field : {static_cast<QWidget*>(jrePath), static_cast<QWidget*>(minecraftPathChooser)}) {
        field->setEnabled(classic);
        field->setToolTip(classic ? QString() : QStringLiteral("Used by Minecraft 1.8.9 only"));
    }
}

bool GamePage::eventFilter(QObject* watched, QEvent* event) {
    if (watched == version && event->type() == QEvent::Wheel) {
        event->ignore();
        return true;
    }
    return ConfigurationPage::eventFilter(watched, event);
}

QString GamePage::title() {
    return QStringLiteral("Game");
}

QIcon GamePage::icon() {
    return QIcon(":/res/icons/minecraft.svg");
}

void GamePage::apply() {
    config.keepMemorySame = true;
    int mem = memorySlider->value();
    config.initialMemory = mem;
    config.maximumMemory = mem;

    QString jrePathStr = jrePath->getPath().trimmed();
    config.useCustomJre = !jrePathStr.isEmpty();
    config.customJrePath = jrePathStr;

    QString mcPath = minecraftPathChooser->getPath().trimmed();
    config.useCustomMinecraftDir = !mcPath.isEmpty();
    config.customMinecraftDir = mcPath;

    config.jvmArgs = jvmArgs->toPlainText();
#ifdef ATW_TEST_PORTABLE
    config.javaOptimizationProfile = javaProfile->currentData().toString();
    config.useLargePages = useLargePages->isChecked();
    config.showGpuReminder = showGpuReminder->isChecked();
#endif
    config.closeOnLaunch = !closeOnLaunch->isChecked();
}

void GamePage::load() {
    // A version that is not in this package any more falls back to 1.8.9.
    config.gameVersion = GameVersions::find(config.gameVersion).id;
    version->setCurrentIndex(qMax(0, version->findData(config.gameVersion)));
    showVersion();
    memorySlider->setValue(config.maximumMemory);
    jrePath->setPath(config.customJrePath);
    minecraftPathChooser->setPath(config.customMinecraftDir);
    jvmArgs->setPlainText(config.jvmArgs);
#ifdef ATW_TEST_PORTABLE
    int profileIndex = javaProfile->findData(config.javaOptimizationProfile);
    javaProfile->setCurrentIndex(profileIndex >= 0 ? profileIndex : 0);
    useLargePages->setChecked(config.useLargePages);
    showGpuReminder->setChecked(config.showGpuReminder);
#endif
    closeOnLaunch->setChecked(!config.closeOnLaunch);
}

QString GamePage::memoryText() const {
    return memoryLabelText(memorySlider->value());
}

QString GamePage::description() {
    return QStringLiteral("Memory, Java, and game directory settings.");
}
