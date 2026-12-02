/**
 * vision.js — 图像识别核心
 * 统一封装：截图缓存、模板匹配、缩放适配、点击
 */
"use strict";

var ROOT = (function () {
    if (typeof global !== "undefined" && global.APP_BASE) { return global.APP_BASE; }
    try {
        var c = files.cwd();
        if (files.exists(c + "/MazeExplorer/core/config.js")) { return c + "/MazeExplorer"; }
        if (files.exists(c + "/core/config.js")) { return c; }
    } catch (e) { }
    return "/storage/emulated/0/脚本/MazeExplorer";
})();
var BASE_W = 2400;      // 素材基准宽度
var BASE_H = 1080;      // 素材基准高度
var DEFAULT_THRESHOLD = 0.80;

var _screen = null;     // 当前缓存截图
var _screenAt = 0;      // 截图时间戳
var _tplCache = {};     // 模板缓存 { name: {img, w, h, scale} }

function log(msg) {
    try { console.verbose("[vision] " + msg); } catch (e) { }
}

/** 截屏并缓存（同一帧内复用）
 *  不再自动 recycle 旧图：调用方可能持有引用，回收会导致
 *  "java.lang.IllegalStateException: 图像资源已被回收"
 *  旧图交给 JVM GC 处理，只在 releaseScreen() 时显式回收。
 */
function capture(force) {
    var now = Date.now();
    if (!force && _screen && (now - _screenAt) < 1200) {
        // 缓存对象也必须校验：方向切换后旧对象会失效
        try {
            _screen.getWidth();
            return _screen;
        } catch (e) {
            log("截图缓存已失效，丢弃");
            _screen = null;
        }
    }

    var img = null;
    try {
        img = images.captureScreen();
        img.getWidth();   // 触发一次访问，失效会立刻抛异常
    } catch (e) {
        log("截图失败，尝试重连: " + e);
        try {
            // 方向切换 / 会话中断后重新建立 MediaProjection
            images.requestScreenCapture();
            sleep(300);
            img = images.captureScreen();
            img.getWidth();
        } catch (e2) {
            log("重连后仍失败: " + e2);
            img = null;
        }
    }

    if (!img) { return _screen; }

    _screen = img;
    _screenAt = now;
    return _screen;
}

function releaseScreen() {
    try { if (_screen) { _screen.recycle(); } } catch (e) { }
    _screen = null;
    _screenAt = 0;
}

/** 当前截图的宽高 */
function screenSize() {
    var img = capture();
    return { w: img.getWidth(), h: img.getHeight() };
}

/**
 * 按名称加载模板（自动按当前截图与基准的比例缩放）
 * name 形如 "levels/BATTLE"、"buttons/btn_skip"
 */
function loadTemplate(name) {
    var key = name;
    if (_tplCache[key]) { return _tplCache[key]; }

    var path = ROOT + "/assets/" + name + ".jpg";
    var img = null;
    // 打包环境下文件在 APK assets 里，files.exists 可能不可靠，直接尝试读取
    try {
        img = images.read(path);
    } catch (e) {
        log("模板读取失败: " + path + " -> " + e);
        return null;
    }
    if (!img) {
        log("模板不存在或无法解码: " + path);
        return null;
    }

    var entry = { img: img, path: path, baseW: img.getWidth(), baseH: img.getHeight(), scale: 1 };
    _tplCache[key] = entry;
    return entry;
}

/** 按当前屏幕比例缩放模板，返回可用于匹配的 Image */
function scaledTemplate(name) {
    var t = loadTemplate(name);
    if (!t) { return null; }

    // 模板对象也可能失效（例如系统回收了底层位图），校验后失效则重载
    try {
        t.img.getWidth();
    } catch (e0) {
        log("模板已失效，重新加载 " + name);
        delete _tplCache[key];
        var t2 = loadTemplate(name);
        if (!t2) { return null; }
        t = t2;
    }

    var ss = screenSize();
    var scale = ss.w / BASE_W;
    if (Math.abs(scale - 1) < 0.02) {
        return t.img;
    }
    try {
        if (t.scaled) { t.scaled.getWidth(); }
    } catch (e9) {
        t.scaled = null;
        t.scale = 0;
    }
    if (Math.abs(t.scale - scale) < 0.02 && t.scaled) {
        return t.scaled;
    }
    var w = Math.round(t.baseW * scale);
    var h = Math.round(t.baseH * scale);
    if (w < 2 || h < 2) { return t.img; }
    try {
        t.scaled = images.scale(t.img, w / t.baseW, h / t.baseH);
        t.scale = scale;
        return t.scaled;
    } catch (e) {
        log("模板缩放失败 " + name + ": " + e);
        return t.img;
    }
}

/** 归一化 region：传入基准坐标，自动换算到当前分辨率 */
function scaleRegion(region) {
    if (!region) { return null; }
    var ss = screenSize();
    var k = ss.w / BASE_W;
    return {
        x: Math.round(region.x * k),
        y: Math.round(region.y * k),
        width: Math.round(region.width * k),
        height: Math.round(region.height * k)
    };
}

/**
 * 查找全部匹配
 * @param name 模板名
 * @param opt {threshold, region, max, force}
 * @return [{x,y,w,h,sim}]  —— x,y 为匹配区左上角
 */
function findAll(name, opt) {
    opt = opt || {};
    var img = capture(opt.force);
    var tpl = scaledTemplate(name);
    if (!tpl) { return []; }

    var options = {
        threshold: opt.threshold === undefined ? DEFAULT_THRESHOLD : opt.threshold,
        max: opt.max || 20
    };
    var region = scaleRegion(opt.region);
    if (region) { options.region = region; }

    var result = [];
    try {
        var m = images.matchTemplate(img, tpl, options);
        var list = m.matches || [];
        for (var i = 0; i < list.length; i++) {
            var it = list[i];
            var p = it.point || it;
            result.push({
                x: Math.round(p.x),
                y: Math.round(p.y),
                w: tpl.getWidth(),
                h: tpl.getHeight(),
                sim: it.similarity === undefined ? 1 : it.similarity
            });
        }
    } catch (e) {
        log("findAll 失败 " + name + ": " + e);
    }
    return result;
}

/** 查找第一个匹配 */
function find(name, opt) {
    var list = findAll(name, opt);
    return list.length ? list[0] : null;
}

/** 是否存在 */
function exists(name, opt) {
    return find(name, opt) !== null;
}

/** 点击一个匹配结果（点中心） */
function clickMatch(m) {
    if (!m) { return false; }
    var cx = m.x + Math.round(m.w / 2);
    var cy = m.y + Math.round(m.h / 2);
    return clickPoint(cx, cy);
}

/** 点击坐标 */
function clickPoint(x, y) {
    try {
        return click(Math.round(x), Math.round(y));
    } catch (e) {
        log("click 失败 (" + x + "," + y + "): " + e);
        return false;
    }
}

/** 长按 */
function longPress(x, y, ms) {
    try {
        press(Math.round(x), Math.round(y), ms || 800);
        return true;
    } catch (e) {
        return false;
    }
}

/** 查找并点击 */
function tapTemplate(name, opt) {
    var m = find(name, opt);
    if (!m) { return false; }
    return clickMatch(m);
}

/** 等待某个模板出现 */
function waitFor(name, timeoutMs, opt) {
    var deadline = Date.now() + (timeoutMs || 5000);
    while (Date.now() < deadline) {
        var m = find(name, Object.assign({}, opt, { force: true }));
        if (m) { return m; }
        sleep(200);
    }
    return null;
}

/** 计算匹配区域内某比例的像素统计（用于亮度/饱和/青色占比判断） */
function regionStats(match, box, filterFn) {
    // box: {l,t,r,b} 相对匹配框的 0~1 比例，默认全框
    box = box || { l: 0, t: 0, r: 1, b: 1 };
    var img = capture();
    var x1 = match.x + Math.round(match.w * box.l);
    var y1 = match.y + Math.round(match.h * box.t);
    var x2 = match.x + Math.round(match.w * box.r);
    var y2 = match.y + Math.round(match.h * box.b);

    var total = 0, hit = 0;
    var step = 3;
    for (var y = y1; y < y2; y += step) {
        for (var x = x1; x < x2; x += step) {
            var c = null;
            try { c = images.pixel(img, x, y); } catch (e) { continue; }
            total++;
            if (filterFn(c)) { hit++; }
        }
    }
    return { total: total, hit: hit, ratio: total ? (hit / total) : 0 };
}

/** 亮青色判定（用于区分可选/已走过/未解锁节点） */
function isBrightCyan(c) {
    var r = colors.red(c), g = colors.green(c), b = colors.blue(c);
    return b > 200 && g > 170 && r < 160 && (b - r) > 70;
}

/** 灰度判定 */
function isGray(c) {
    var r = colors.red(c), g = colors.green(c), b = colors.blue(c);
    var mx = Math.max(r, Math.max(g, b));
    var mn = Math.min(r, Math.min(g, b));
    return mx === 0 ? true : ((mx - mn) / mx) < 0.18;
}

/**
 * 区域平均饱和度/亮度（用来判断关卡卡片是否"未解锁灰度"）
 * 实测：可选/已走过 S≈140-150，未解锁 S≈25
 */
function regionColorStats(match, box) {
    box = box || { l: 0, t: 1.1, r: 1.6, b: 3.0 };
    var img = capture();
    var x1 = match.x + Math.round(match.w * box.l);
    var y1 = match.y + Math.round(match.h * box.t);
    var x2 = match.x + Math.round(match.w * box.r);
    var y2 = match.y + Math.round(match.h * box.b);

    var ss = screenSize();
    if (x1 < 0) { x1 = 0; }
    if (y1 < 0) { y1 = 0; }
    if (x2 > ss.w) { x2 = ss.w; }
    if (y2 > ss.h) { y2 = ss.h; }
    if (x2 <= x1 || y2 <= y1) { return { s: 0, v: 0, n: 0 }; }

    var n = 0, sumS = 0, sumV = 0;
    for (var y = y1; y < y2; y += 4) {
        for (var x = x1; x < x2; x += 4) {
            var c = null;
            try { c = images.pixel(img, x, y); } catch (e) { continue; }
            var r = colors.red(c), g = colors.green(c), b = colors.blue(c);
            var mx = Math.max(r, Math.max(g, b));
            var mn = Math.min(r, Math.min(g, b));
            sumS += mx > 0 ? ((mx - mn) / mx) * 255 : 0;
            sumV += mx;
            n++;
        }
    }
    return {
        s: n ? sumS / n : 0,
        v: n ? sumV / n : 0,
        n: n
    };
}

module.exports = {
    ROOT: ROOT,
    BASE_W: BASE_W,
    BASE_H: BASE_H,
    capture: capture,
    releaseScreen: releaseScreen,
    screenSize: screenSize,
    loadTemplate: loadTemplate,
    findAll: findAll,
    find: find,
    exists: exists,
    clickMatch: clickMatch,
    clickPoint: clickPoint,
    longPress: longPress,
    tapTemplate: tapTemplate,
    waitFor: waitFor,
    regionStats: regionStats,
    regionColorStats: regionColorStats,
    isBrightCyan: isBrightCyan,
    isGray: isGray,
    scaleRegion: scaleRegion
};
