// A made-up player and cape, drawn here: the shape ATW Rebrand would tell the launcher, and pictures for it.
#pragma once

#include <QImage>
#include <QPainter>

#include <algorithm>
#include <array>

#include "core/look/lookclient.h"

namespace Person {

// A box of the player: its place, its size, and where its pictures are in a skin.
inline void box(QVector<LookSide>& to, float x, float y, float z, float w, float h, float d, float u, float v, float more) {
    const float l = x - more, t = y - more, b = z - more, r = x + w + more, o = y + h + more, f = z + d + more;
    const auto side = [&](std::array<std::array<float, 3>, 4> c, float a0, float b0, float a1, float b1, float nx, float ny, float nz) {
        LookSide each;
        const float us[] = {a0, a1, a1, a0}, vs[] = {b0, b0, b1, b1};
        const float normal[] = {nx, ny, nz};
        std::copy(normal, normal + 3, each.normal);
        for (int i = 0; i < 4; ++i) {
            std::copy(c[i].begin(), c[i].end(), each.corner[i]);
            each.corner[i][3] = us[i];
            each.corner[i][4] = vs[i];
        }
        to << each;
    };
    side({{{l, t, f}, {r, t, f}, {r, o, f}, {l, o, f}}}, u + d, v + d, u + d + w, v + d + h, 0, 0, 1);
    side({{{r, t, f}, {r, t, b}, {r, o, b}, {r, o, f}}}, u + d + w, v + d, u + 2 * d + w, v + d + h, 1, 0, 0);
    side({{{l, t, b}, {l, t, f}, {l, o, f}, {l, o, b}}}, u, v + d, u + d, v + d + h, -1, 0, 0);
    side({{{r, t, b}, {l, t, b}, {l, o, b}, {r, o, b}}}, u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h, 0, 0, -1);
    side({{{l, t, b}, {r, t, b}, {r, t, f}, {l, t, f}}}, u + d, v, u + d + w, v + d, 0, -1, 0);
}

inline LookModel model() {
    LookModel model;
    for (auto* sides : {&model.classic, &model.classicOuter, &model.slim, &model.slimOuter}) {
        const bool outer = sides == &model.classicOuter || sides == &model.slimOuter, slim = sides == &model.slim || sides == &model.slimOuter;
        const float more = outer ? 0.25f : 0, arm = slim ? 3 : 4;
        box(*sides, -4, 0, -4, 8, 8, 8, outer ? 32 : 0, 0, outer ? 0.5f : 0);
        box(*sides, -4, 8, -2, 8, 12, 4, 16, outer ? 32 : 16, more);
        box(*sides, -4 - arm, 8, -2, arm, 12, 4, 40, outer ? 32 : 16, more);
        box(*sides, 4, 8, -2, arm, 12, 4, outer ? 48 : 32, 48, more);
        box(*sides, -4, 20, -2, 4, 12, 4, 0, outer ? 32 : 16, more);
        box(*sides, 0, 20, -2, 4, 12, 4, outer ? 0 : 16, 48, more);
    }
    box(model.cape, -5, 8, -3, 10, 16, 1, 0, 0, 0);
    // The outside of a cape is the front of its picture, and it hangs behind the player.
    std::swap(model.cape[0], model.cape[3]);
    for (LookSide* each : {&model.cape[0], &model.cape[3]})
        for (auto& corner : each->corner)
            corner[3] = corner[3] > 11.5f ? corner[3] - 11 : corner[3] + 11;
    return model;
}

inline QImage skin(const QColor& shirt, const QColor& trousers) {
    QImage image(64, 64, QImage::Format_ARGB32);
    image.fill(Qt::transparent);
    QPainter painter(&image);
    const QColor face(0xD9, 0xA4, 0x7C), hair(0x5A, 0x38, 0x25);
    for (const auto& [at, color] : {std::pair{QRect(0, 0, 32, 16), face}, {QRect(0, 0, 32, 10), hair}, {QRect(24, 8, 8, 8), hair}, {QRect(16, 16, 24, 16), shirt},
                                    {QRect(40, 16, 16, 16), shirt}, {QRect(32, 48, 16, 16), shirt}, {QRect(0, 16, 16, 16), trousers}, {QRect(16, 48, 16, 16), trousers},
                                    {QRect(10, 12, 2, 1), QColor(Qt::white)}, {QRect(13, 12, 2, 1), QColor(Qt::white)}, {QRect(40, 29, 16, 3), face}, {QRect(32, 61, 16, 3), face}})
        painter.fillRect(at, color);
    return image;
}

// As a tile shows it.
inline QImage front(const QImage& skin, bool slim) {
    QImage image(16, 32, QImage::Format_ARGB32);
    image.fill(Qt::transparent);
    QPainter painter(&image);
    const int arm = slim ? 3 : 4;
    painter.drawImage(4, 0, skin, 8, 8, 8, 8);
    painter.drawImage(4, 8, skin, 20, 20, 8, 12);
    painter.drawImage(4 - arm, 8, skin, 44, 20, arm, 12);
    painter.drawImage(12, 8, skin, 36, 52, arm, 12);
    painter.drawImage(4, 20, skin, 4, 20, 4, 12);
    painter.drawImage(8, 20, skin, 20, 52, 4, 12);
    return image;
}

inline QImage cape(const QColor& color) {
    QImage image(64, 32, QImage::Format_ARGB32);
    image.fill(Qt::transparent);
    QPainter painter(&image);
    painter.fillRect(0, 0, 22, 17, color);
    painter.fillRect(4, 8, 4, 6, QColor(0xF2, 0xDE, 0x9B));
    return image;
}

} // namespace Person
