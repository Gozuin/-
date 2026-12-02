/**
 * enhance.js — 强化（调装）模块
 *
 * 流程：
 *   ① 切大分类 tab（类型装备 / 采掘 / 圣遗物）
 *   ② 切子 tab（物理型 / EN型 / 敏捷型）
 *   ③ 拉满购买倍率（×1 → ×10 → MAX）
 *   ④ 依次处理三个目标项目：找「最大强化」点一次
 *   ⑤ 点「完成」
 *   ⑥ 确认弹窗 → 点 OK
 */
"use strict";

var BASE = (function () {
    if (typeof global !== "undefined" && global.APP_BASE) { return global.APP_BASE; }
    try {
        var c = files.cwd();
        if (files.exists(c + "/MazeExplorer/core/config.js")) { return c + "/MazeExplorer"; }
        if (files.exists(c + "/core/config.js")) { return c; }
    } catch (e) { }
    return "/storage/emulated/0/脚本/MazeExplorer";
})();

var Vision = require(BASE + "/core/vision.js");
var Log = require(BASE + "/core/logger.js");
var Config = require(BASE + "/core/config.js");

/* ---------------- OCR 封装 ---------------- */

var _ocrCache = null;
var _ocrAt = 0;

/** 对指定区域做 OCR，返回 [{text, cx, cy, left, top, right, bottom}] */
function ocrRegion(region) {
    // ocr.detect 会回收传入的图像对象，所以：
    //   1) 只用一次性截图，绝不碰 Vision 缓存
    //   2) detect 之后不再对该图像做任何操作（包括 recycle）
    //   3) region 过滤在 OCR 结果坐标上做，不裁剪图像
    var img = null;
    try {
        img = images.captureScreen();
    } catch (e) {
        Log.error("OCR 截图失败: " + e);
        return [];
    }
    if (!img) { return []; }

    var raw = null;
    try {
        raw = ocr.detect(img);
    } catch (e) {
        Log.error("OCR 失败: " + e);
        try { img.recycle(); } catch (e2) { }
        return [];
    }
    // 到这里 img 已被 ocr.detect 回收，禁止再访问

    if (!raw) { return []; }

    var bx = 0, by = 0, bw = 0, bh = 0, useRegion = false;
    if (region) {
        try {
            var r = Vision.scaleRegion(region);
            bx = r.x; by = r.y; bw = r.width; bh = r.height;
            useRegion = true;
        } catch (e) { }
    }

    var out = [];
    for (var i = 0; i < raw.length; i++) {
        var it = raw[i];
        var b = it.bounds;
        if (!b) { continue; }
        if (useRegion) {
            var cx0 = (b.left + b.right) / 2;
            var cy0 = (b.top + b.bottom) / 2;
            if (cx0 < bx || cx0 > bx + bw || cy0 < by || cy0 > by + bh) { continue; }
        }
        out.push({
            text: "" + it.text,
            conf: it.confidence,
            left: b.left, top: b.top, right: b.right, bottom: b.bottom,
            cx: Math.round((b.left + b.right) / 2),
            cy: Math.round((b.top + b.bottom) / 2)
        });
    }
    return out;
}

/** 在文本列表里按关键词组找（全部关键词都命中才算） */
function matchKeywords(list, keywords) {
    var hits = [];
    for (var i = 0; i < list.length; i++) {
        var t = list[i].text;
        var ok = true;
        for (var k = 0; k < keywords.length; k++) {
            if (t.indexOf(keywords[k]) < 0) { ok = false; break; }
        }
        if (ok) { hits.push(list[i]); }
    }
    return hits;
}

function matchText(list, exact) {
    for (var i = 0; i < list.length; i++) {
        if (list[i].text.indexOf(exact) >= 0) { return list[i]; }
    }
    return null;
}

/* ---------------- 界面识别 ---------------- */

/** 是否处于强化（调装）界面 */
function detect() {
    var th = 0.86;
    if (Vision.find("enhance/rate_max", { threshold: th })) { return true; }
    if (Vision.find("enhance/rate_x10", { threshold: th })) { return true; }
    if (Vision.find("enhance/rate_x1", { threshold: th })) { return true; }
    if (Vision.find("enhance/btn_max_enhance", { threshold: th })) { return true; }
    return false;
}

/* ---------------- 购买倍率 ---------------- */

function currentRate() {
    if (Vision.find("enhance/rate_max", { threshold: 0.88 })) { return "MAX"; }
    if (Vision.find("enhance/rate_x10", { threshold: 0.88 })) { return "x10"; }
    if (Vision.find("enhance/rate_x1", { threshold: 0.88 })) { return "x1"; }
    return "unknown";
}

function pumpRate() {
    var guard = 0;
    while (guard++ < 6) {
        var st = currentRate();
        if (st === "MAX") {
            Log.info("购买倍率已是 MAX");
            return true;
        }
        if (st === "unknown") {
            Log.warn("无法识别购买倍率状态，跳过");
            return false;
        }
        // 点击「购买倍率」整行的中点（模板宽度覆盖到按钮）
        var m = Vision.find("enhance/rate_" + (st === "x1" ? "x1" : "x10"), { threshold: 0.88 });
        if (!m) { break; }
        // 倍率按钮在模板右侧，点模板右端
        Vision.clickPoint(m.x + m.w + 40, m.y + Math.round(m.h / 2));
        Log.info("购买倍率 " + st + " → 点击升档");
        sleep(700);
    }
    return currentRate() === "MAX";
}

/* ---------------- 分类切换 ---------------- */

function switchTab(group) {
    var list = ocrRegion({ x: 0, y: 150, width: 500, height: 930 });
    var hit = matchText(list, group);
    if (!hit) {
        Log.warn("未找到分类 tab: " + group);
        return false;
    }
    Vision.clickPoint(hit.cx, hit.cy);
    Log.info("切换分类 -> " + group);
    sleep(1200);
    return true;
}

function switchSubTab(sub) {
    var list = ocrRegion({ x: 400, y: 100, width: 1600, height: 200 });
    var hit = matchText(list, sub);
    if (!hit) {
        Log.warn("未找到子 tab: " + sub);
        return false;
    }
    Vision.clickPoint(hit.cx, hit.cy);
    Log.info("切换子分类 -> " + sub);
    sleep(1000);
    return true;
}

/* ---------------- 单项强化 ---------------- */

/**
 * 强化一个项目：找到名称 -> 找同行的「最大强化」按钮 -> 点一次
 */
function enhanceOne(entry) {
    if (!entry) { return false; }
    var keywords = entry.item.match;

    // OCR 项目列表区（右侧卡片区）
    var list = ocrRegion({ x: 400, y: 180, width: 2000, height: 620 });
    var hits = matchKeywords(list, keywords);
    if (!hits.length) {
        Log.warn("未找到项目: " + entry.item.label + "（关键词 " + keywords.join("+") + "）");
        return false;
    }
    var nameHit = hits[0];

    // 找所有「最大强化」按钮
    var btns = Vision.findAll("enhance/btn_max_enhance", { threshold: 0.85, max: 20, force: true });
    if (!btns.length) {
        Log.warn("屏幕上没有「最大强化」按钮");
        return false;
    }

    // 配对：按钮中心在名称右侧，且纵向距离最近
    var best = null, bestScore = 1e9;
    for (var i = 0; i < btns.length; i++) {
        var b = btns[i];
        var bx = b.x + Math.round(b.w / 2);
        var by = b.y + Math.round(b.h / 2);
        var dy = Math.abs(by - nameHit.cy);
        var dx = bx - nameHit.cx;
        if (dx <= 0) { continue; }            // 按钮必须在名称右侧
        if (dy > 150) { continue; }           // 同一行
        var score = dy * 2 + Math.abs(dx - 300) * 0.2;
        if (score < bestScore) { bestScore = score; best = b; }
    }

    if (!best) {
        Log.warn("项目 " + entry.item.label + " 没有可用的「最大强化」按钮（可能已满级）");
        return false;
    }

    Vision.clickMatch(best);
    Log.info("强化 " + entry.group + (entry.sub ? (">" + entry.sub) : "") + " > " + entry.item.label);
    sleep(900);
    return true;
}

/* ---------------- 完成 & 确认 ---------------- */

function finish() {
    // 「完成」按钮：用 OCR 找文字（位置不固定）
    var list = ocrRegion({ x: 1500, y: 900, width: 900, height: 180 });
    var hit = matchText(list, "完成");
    if (hit) {
        Vision.clickPoint(hit.cx, hit.cy);
        Log.info("点击「完成」");
        sleep(1200);
    } else {
        Log.warn("未找到「完成」按钮");
    }
}

function confirmDialog() {
    var ok = Vision.find("enhance/btn_ok_confirm", { threshold: 0.86, force: true });
    if (ok) {
        Vision.clickMatch(ok);
        Log.info("确认弹窗 -> OK");
        sleep(1200);
        return true;
    }
    return false;
}

/* ---------------- 主流程 ---------------- */

function run(ctx) {
    Log.info("--- 强化开始 ---");

    // 读取三个目标
    var ids = Config.get("enhanceSlots") || [];
    var targets = [];
    for (var i = 0; i < ids.length; i++) {
        var e = Config.findItem(ids[i]);
        if (e) { targets.push(e); }
    }
    if (!targets.length) {
        Log.warn("未配置强化目标，跳过强化");
        return;
    }
    Log.info("目标: " + targets.map(function (t) {
        return t.group + (t.sub ? (">" + t.sub) : "") + ">" + t.item.label;
    }).join(" | "));

    for (var t = 0; t < targets.length; t++) {
        var target = targets[t];

        // 切分类
        switchTab(target.group);
        if (target.sub) { switchSubTab(target.sub); }

        // 拉满倍率（每个分类只需一次，但重复调用无害）
        pumpRate();

        // 强化
        enhanceOne(target);

        // 兜底：有可能还在确认弹窗
        confirmDialog();
    }

    finish();
    sleep(600);
    confirmDialog();

    Log.info("--- 强化结束 ---");
}

module.exports = {
    detect: detect,
    run: run,
    pumpRate: pumpRate,
    switchTab: switchTab,
    switchSubTab: switchSubTab,
    enhanceOne: enhanceOne,
    finish: finish,
    confirmDialog: confirmDialog,
    ocrRegion: ocrRegion
};
