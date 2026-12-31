#pragma once
#include <algorithm>
#include "RnAmlView.h"
#include "RnJava.h"
#include "CatalogStrings.h"

namespace catalog {

struct Colors {
    int primary, selected, ink, onPrimary, surface, container, outline, muted;
};

class Preview : public rnui::View {
    using Object = rnui::java::Object;
    const Colors p;
    const int id;
    Object pen, ring, density;

public:
    Preview(Colors colors, int id) : p(colors), id(id) {}

    void OnAttached() override {
        using rnui::java::New;
        using rnui::java::Static;
        pen = New("android.graphics.Paint", {1}); // 开启抗锯齿
        pen.Call("setStrokeCap", {Static("android.graphics.Paint$Cap", "#ROUND")});
        pen.Call("setTextAlign", {Static("android.graphics.Paint$Align", "#CENTER")});
        pen.Call("setTypeface", {Static("android.graphics.Typeface", "#DEFAULT_BOLD")});
        if (id < 0) {
            // 保留原始浮点密度，避免转为整数后丢失小数部分。
            density = AndroidView().Call("getResources").Call("getDisplayMetrics").Call("#density");
        } else if (id == 7) {
            // 进度环单独描边，底板仍使用填充画笔。
            ring = New("android.graphics.Paint", {pen});
            ring.Call("setStyle", {Static("android.graphics.Paint$Style", "#STROKE")});
            ring.Call("setStrokeWidth", {5.f});
        }
    }

    void OnDetached() override {
        pen = {};
        ring = {};
        density = {};
    }

    void OnDraw(const Object& canvas, int width) override {
        const int height = AndroidView().Call("getHeight").Int();
        canvas.Call("save");
        canvas.Call("translate", {width / 2.f, height / 2.f});
        // 图标按 dp 绘制，目录缩略图按短边映射到 126 单位的正方形。
        if (id < 0) {
            canvas.Call("scale", {density, density});
        } else {
            const float s = std::min(width, height) / 126.f;
            canvas.Call("scale", {s, s});
        }

        auto rect = [&](int color, float x, float y, float w, float h, float r) {
            pen.Call("setColor", {color});
            canvas.Call("drawRoundRect", {x, y, x + w, y + h, r, r, pen});
        };
        auto line = [&](int color, float x, float y, float u, float v) {
            pen.Call("setColor", {color});
            pen.Call("setStrokeWidth", {2.f});
            canvas.Call("drawLine", {x, y, u, v, pen});
        };
        auto dot = [&](int color, float x, float y, float r) {
            pen.Call("setColor", {color});
            canvas.Call("drawCircle", {x, y, r, pen});
        };
        auto label = [&](int color, const char* str, float size, float x, float y) {
            pen.Call("setColor", {color});
            pen.Call("setTextSize", {size});
            canvas.Call("drawText", {str, x, y, pen});
        };

        const int a = p.primary, b = p.selected, ink = p.ink, white = p.onPrimary, bg = p.surface;
        if (id >= 0) rect(p.container, -49, -49, 98, 98, 16);
        // 非负编号与原目录的条目顺序一致。
        switch (id) {
            case -1: // 返回
                line(white, -8, 0, 9, 0);
                line(white, -8, 0, -1, -7);
                line(white, -8, 0, -1, 7);
                break;
            case -2: // 调色板
                dot(white, 0, 0, 10);
                dot(a, 5, 6, 5);
                dot(a, -6, 0, 1.5f);
                dot(a, -3, -5, 1.5f);
                dot(a, 3, -5, 1.5f);
                dot(a, 6, 0, 1.5f);
                break;
            case -3: // 更多
                for (int y = -6; y <= 6; y += 6) dot(white, 0, y, 1.8f);
                break;
            case -4: // 向右箭头
                line(p.muted, -2, -5, 3, 0);
                line(p.muted, 3, 0, -2, 5);
                break;
            case 0: // 按钮
                rect(a, -35, -14, 70, 28, 14);
                label(white, s::items[s::BUTTON].title.c_str(), 12, 0, 4);
                break;
            case 1: // 浮动操作按钮
                rect(b, -24, -24, 48, 48, 15);
                line(a, -9, 0, 9, 0);
                line(a, 0, -9, 0, 9);
                break;
            case 2: // 卡片
                rect(b, -35, -30, 70, 60, 9);
                rect(bg, -35, 3, 70, 27, 8);
                dot(a, 17, -14, 7);
                rect(ink, -28, 11, 33, 4, 2);
                rect(p.outline, -28, 20, 48, 3, 2);
                break;
            case 3: // 复选框
                rect(p.outline, -29, -10, 20, 20, 4);
                rect(p.container, -27, -8, 16, 16, 2);
                rect(a, 9, -10, 20, 20, 4);
                line(white, 13, 0, 17, 4);
                line(white, 17, 4, 25, -5);
                break;
            case 4: // 开关
                rect(a, -26, -15, 52, 30, 15);
                dot(white, 11, 0, 11);
                break;
            case 5: // 单选按钮
                for (int x : {-19, 19}) {
                    dot(x < 0 ? p.outline : a, x, 0, 11);
                    dot(p.container, x, 0, 8.5f);
                }
                dot(a, 19, 0, 5.5f);
                break;
            case 6: // 滑动条
                rect(b, -38, -3, 76, 6, 3);
                rect(a, -38, -3, 48, 6, 3);
                rect(a, 7, -14, 6, 28, 3);
                break;
            case 7: // 进度指示器
                ring.Call("setColor", {b});
                canvas.Call("drawCircle", {0.f, 0.f, 21.f, ring});
                ring.Call("setColor", {a});
                canvas.Call("drawArc", {-21.f, -21.f, 21.f, 21.f, -90.f, 232.f, false, ring});
                break;
            case 8: // 输入框
                rect(a, -39, -17, 78, 34, 6);
                rect(bg, -37, -15, 74, 30, 4);
                label(ink, "Aa", 14, -23, 5);
                line(a, -12, -7, -12, 7);
                break;
            case 9: // 对话框
                rect(bg, -36, -30, 72, 60, 12);
                rect(ink, -26, -19, 30, 5, 2);
                rect(p.outline, -26, -7, 50, 3, 2);
                rect(p.outline, -26, 0, 42, 3, 2);
                rect(a, 5, 12, 21, 8, 4);
                break;
            case 10: // 标签
                rect(b, -39, -12, 36, 24, 8);
                rect(bg, 3, -12, 36, 24, 8);
                line(a, -27, 0, -23, 4);
                line(a, -23, 4, -15, -4);
                line(p.outline, 14, 0, 28, 0);
                break;
            case 11: // 选项卡
                rect(bg, -42, -16, 84, 32, 5);
                rect(a, -34, -2, 25, 4, 2);
                rect(p.outline, 9, -2, 25, 4, 2);
                rect(a, -35, 13, 27, 3, 2);
                break;
            case 12: // 列表
            case 13: // 菜单
                if (id == 13) rect(bg, -36, -32, 72, 64, 8);
                for (int y = -18; y <= 18; y += 18) {
                    dot(a, -22, y, 5);
                    rect(p.muted, -10, y - 2, y == 0 ? 26 : 36, 4, 2);
                }
                break;
            case 14: // 消息条
                rect(ink, -42, -14, 84, 28, 6);
                rect(bg, -34, -2, 34, 4, 2);
                label(bg, s::undo.c_str(), 9, 23, 3);
                break;
            case 15: // 文字样式
                label(a, "Aa", 38, 0, 12);
                break;
        }
        canvas.Call("restore");
    }
};

} // namespace catalog
