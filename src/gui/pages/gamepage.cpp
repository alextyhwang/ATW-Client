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
#include <QFileInfo>
#include <QComboBox>

#include "gui/style/atwtheme.h"
#include "gui/style/accent.h"
#include "gui/widgets/accentpicker.h"
#include "gui/widgets/filechooser.h"
#include "gui/widgets/pixelslider.h"
#include "gui/widgets/pixeltoggle.h"
#include "gui/widgets/valuefield.h"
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

    unsigned long long systemMemory = Atw::systemMemoryBytes();
    size_t mibMemory = (size_t)(systemMemory / 1024 / 1024);
    // Fixed 512 MiB steps; RAM/16 steps produced odd sizes such as 4067 MiB.
    size_t pageStep = 512;

    QHBoxLayout* memLabelLayout = new QHBoxLayout();
    memLabelLayout->setSpacing(0);
    QLabel* memoryLabel = WidgetUtils::fieldLabel(QStringLiteral("Memory"));
    ValueField* memoryValue = new ValueField();
    memoryValue->setAccessibleName(QStringLiteral("Memory in gigabytes"));
    memLabelLayout->addWidget(memoryLabel);
    memLabelLayout->addStretch();
    memLabelLayout->addWidget(memoryValue);

    memorySlider = new PixelSlider();
    memorySlider->setMinimum(1024);
    memorySlider->setMaximum(mibMemory);
    memorySlider->setPageStep(pageStep);
    memorySlider->setSingleStep(256);
    memorySlider->setAccessibleName(QStringLiteral("Memory"));

    connect(memorySlider, &QSlider::valueChanged, [this, memoryValue](int val){
        // One tick for each half gigabyte the thumb passes.
        if (memorySlider->isSliderDown() && val / 512 != memoryNotch)
            UiSounds::play(UiSounds::Cue::Tick);
        memoryNotch = val / 512;
        memoryValue->setValue(memoryLabelText(val));
    });
    connect(memoryValue, &ValueField::entered, this, [this](double number, const QString& unit) {
        memorySlider->setValue(qRound(qBound(0., unit.startsWith(QLatin1Char('m')) ? number : number * 1024, 1e9)));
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
    // Beside the label, so the page still fits without scrolling.
    QPushButton* import = new QPushButton(QStringLiteral("Import from Minecraft or Lunar"));
    import->setObjectName(QStringLiteral("quiet"));
    import->setToolTip(QStringLiteral("Options, key binds, servers, packs, Lunar profiles and worlds"));
    import->setCursor(Qt::PointingHandCursor);
    connect(import, &QAbstractButton::clicked, this, &GamePage::importRequested);
    QHBoxLayout* minecraftLabel = new QHBoxLayout();
    minecraftLabel->setSpacing(0);
    minecraftLabel->addWidget(WidgetUtils::fieldLabel(QStringLiteral("Minecraft Path")));
    minecraftLabel->addStretch();
    minecraftLabel->addWidget(import, 0, Qt::AlignTop);
    QVBoxLayout* minecraftContainer = new QVBoxLayout();
    minecraftContainer->setSpacing(0);
    minecraftContainer->addLayout(minecraftLabel);
    minecraftContainer->addWidget(minecraftPathChooser);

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
    toggleLayout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Hide Launcher While Playing"), Metrics::ToggleHeight));
    closeOnLaunch = new PixelToggle();
    closeOnLaunch->setAccessibleName(QStringLiteral("Hide Launcher While Playing"));
    closeOnLaunch->setChecked(config.closeOnLaunch);
    toggleLayout->addStretch();
    toggleLayout->addWidget(closeOnLaunch, 0, Qt::AlignVCenter);

    // Only where a package brings it: 1.8.9 on a Mac. Shared with the game's own Settings, so it is saved at once and not with this page.
    metalLayout = nullptr;
#ifdef Q_OS_MACOS
    if (QFileInfo::exists(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("runtime/metal189"), QStringLiteral("atwgl.jar")))) {
        metalLayout = new QHBoxLayout();
        metalLayout->setSpacing(0);
        metalLayout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Metal for 1.8.9 (new)"), Metrics::ToggleHeight));
        PixelToggle* metal = new PixelToggle();
        metal->setAccessibleName(QStringLiteral("Metal for 1.8.9"));
        metal->setChecked(AccentSetting::metal());
        connect(metal, &QCheckBox::toggled, this, [metal](bool on) {
            if (AccentSetting::metal() != on && !AccentSetting::saveMetal(on))
                metal->setChecked(!on);
        });
        metalLayout->addStretch();
        metalLayout->addWidget(metal, 0, Qt::AlignVCenter);
    }
#endif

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

    // The system protects the sign-in. A master password is for players who want one, or share their Windows account.
    QHBoxLayout* passwordLayout = new QHBoxLayout();
    passwordLayout->setSpacing(0);
    passwordLayout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Master Password"), Metrics::ToggleHeight));
    masterPassword = new PixelToggle();
    masterPassword->setAccessibleName(QStringLiteral("Master Password"));
    protection = WidgetUtils::fieldValue();
    changePassword = new QPushButton(QStringLiteral("Change"));
    changePassword->setObjectName(QStringLiteral("quiet"));
    changePassword->setAccessibleName(QStringLiteral("Change the master password"));
    changePassword->setCursor(Qt::PointingHandCursor);
    // The row stays as high as the other switches; the page has no height to spare.
    protection->setFixedHeight(Metrics::ToggleHeight);
    changePassword->setFixedHeight(Metrics::ToggleHeight);
    passwordLayout->addStretch();
    passwordLayout->addWidget(protection, 0, Qt::AlignVCenter);
    passwordLayout->addSpacing(12);
    passwordLayout->addWidget(changePassword, 0, Qt::AlignVCenter);
    passwordLayout->addSpacing(12);
    passwordLayout->addWidget(masterPassword, 0, Qt::AlignVCenter);
    // The switch shows what is, once the question was answered.
    auto ask = [this](bool wanted) {
        masterPassword->setEnabled(false);
        changePassword->setEnabled(false);
        wanted ? emit passwordRequested() : emit passwordDropped();
    };
    connect(masterPassword, &QAbstractButton::clicked, this, ask);
    connect(changePassword, &QAbstractButton::clicked, this, [ask]() { ask(true); });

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
    if (metalLayout)
        mainLayout->addLayout(metalLayout);
    mainLayout->addLayout(passwordLayout);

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

void GamePage::showProtection(bool signedIn, bool password) {
    masterPassword->setEnabled(signedIn);
    masterPassword->setChecked(password);
    protection->setText(!signedIn ? QStringLiteral("Sign in first") : password ? QStringLiteral("Opens on any computer") : QStringLiteral("Opens only here"));
    changePassword->setVisible(signedIn && password);
    changePassword->setEnabled(true);
    masterPassword->setToolTip(!signedIn || password ? QString() : QStringLiteral("With a password your sign-in opens on any computer"));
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
    config.closeOnLaunch = closeOnLaunch->isChecked();
}

void GamePage::load() {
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
    closeOnLaunch->setChecked(config.closeOnLaunch);
}

QString GamePage::memoryText() const {
    return memoryLabelText(memorySlider->value());
}

QString GamePage::description() {
    return QStringLiteral("Memory, Java, and game directory settings.");
}
