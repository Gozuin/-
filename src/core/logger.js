/**
 * logger.js — 分级日志：控制台 + 内存缓冲 + 落盘 + 一键复制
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
// 日志目录：统一写 SD 卡，打包后 APK 内部不可写
var LOG_DIR = (function () {
    try {
        var sd = files.getSdcardPath();
        if (sd) { return sd + "/少女庭园日志"; }
    } catch (e) { }
    return ROOT + "/logs";
})();
var MAX_MEMORY = 800;

var _lines = [];          // {t, level, msg}
var _listeners = [];
var _currentFile = null;
var _fileReady = false;

function pad(n, w) {
    var s = "" + n;
    while (s.length < (w || 2)) { s = "0" + s; }
    return s;
}

function stamp() {
    var d = new Date();
    return pad(d.getHours()) + ":" + pad(d.getMinutes()) + ":" + pad(d.getSeconds());
}

function dateStamp() {
    var d = new Date();
    return d.getFullYear() + pad(d.getMonth() + 1) + pad(d.getDate()) + "_" +
        pad(d.getHours()) + pad(d.getMinutes()) + pad(d.getSeconds());
}

function ensureFile() {
    if (_fileReady) { return _currentFile; }
    try {
        files.ensureDir(LOG_DIR + "/");
        _currentFile = LOG_DIR + "/run_" + dateStamp() + ".log";
        _fileReady = true;
    } catch (e) {
        _fileReady = false;
    }
    return _currentFile;
}

function emit(level, msg) {
    var line = { t: stamp(), level: level, msg: "" + msg };
    _lines.push(line);
    if (_lines.length > MAX_MEMORY) { _lines.shift(); }

    // 控制台
    try {
        if (level === "ERROR") { console.error("[" + line.t + "] " + msg); }
        else if (level === "WARN") { console.warn("[" + line.t + "] " + msg); }
        else { console.info("[" + line.t + "] " + msg); }
    } catch (e) { }

    // 落盘：先尝试同步（脚本线程可用）；UI 线程不允许阻塞 IO，再退回异步
    var written = false;
    try {
        var f = ensureFile();
        if (f) {
            files.append(f, "[" + line.t + "][" + level + "] " + msg + "\n");
            written = true;
        }
    } catch (e) { }

    if (!written) {
        try {
            setTimeout(function () {
                try {
                    var f2 = ensureFile();
                    if (f2) {
                        files.append(f2, "[" + line.t + "][" + level + "] " + msg + "\n");
                    }
                } catch (e2) { }
            }, 0);
        } catch (e3) { }
    }

    // UI 订阅
    for (var i = 0; i < _listeners.length; i++) {
        try { _listeners[i](line); } catch (e) { }
    }
}

function info(msg) { emit("INFO", msg); }
function warn(msg) { emit("WARN", msg); }
function error(msg) { emit("ERROR", msg); }

function clear() {
    _lines = [];
    for (var i = 0; i < _listeners.length; i++) {
        try { _listeners[i](null); } catch (e) { }
    }
}

function all() { return _lines.slice(); }

function asText() {
    var out = [];
    for (var i = 0; i < _lines.length; i++) {
        var l = _lines[i];
        out.push("[" + l.t + "][" + l.level + "] " + l.msg);
    }
    return out.join("\n");
}

/** 复制全部日志到剪贴板 */
function copyAll() {
    var txt = asText();
    try {
        setClip(txt);
        info("日志已复制到剪贴板（" + _lines.length + " 行）");
        return true;
    } catch (e) {
        error("复制失败: " + e);
        return false;
    }
}

function onChange(fn) {
    _listeners.push(fn);
}

/** 出错时自动截图存证 */
function snapshot(tag) {
    try {
        files.ensureDir(LOG_DIR + "/");
        var p = LOG_DIR + "/err_" + dateStamp() + "_" + (tag || "err") + ".png";
        var img = images.captureScreen();
        images.save(img, p);
        try { img.recycle(); } catch (e) { }
        return p;
    } catch (e) {
        return null;
    }
}

module.exports = {
    ROOT: ROOT,
    LOG_DIR: LOG_DIR,
    info: info,
    warn: warn,
    error: error,
    clear: clear,
    all: all,
    asText: asText,
    copyAll: copyAll,
    onChange: onChange,
    snapshot: snapshot
};
