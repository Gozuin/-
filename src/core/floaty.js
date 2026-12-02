/**
 * floaty.js — 悬浮球（系统级，切到桌面也可见）
 * 单击 = 开始 / 暂停；长按 = 停止；可拖动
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

var Log = require(BASE + "/core/logger.js");

var _win = null;
var _posX = -1, _posY = -1;   // 当前悬浮球坐标（拖动后以此为准）
var _view = null;
var _onTap = null;
var _onLong = null;
var _orientTimer = null;
var _lastOrient = -1;

var BALL_DP = 56;      // 悬浮球直径（dp）
var EDGE_MARGIN = 8;   // 距屏幕边缘（dp）

/** 当前方向：1 竖屏 / 2 横屏 */
function currentOrientation() {
    try {
        return context.getResources().getConfiguration().orientation;
    } catch (e) {
        return device.width <= device.height ? 1 : 2;
    }
}

/** 把球贴到屏幕右侧垂直居中偏上，按 dp->px 精确换算 */
function reposition() {
    if (!_win) { return; }
    try {
        var density = (device.density && device.density > 0) ? device.density : 3;
        var ballPx = Math.round(BALL_DP * density);
        var marginPx = Math.round(EDGE_MARGIN * density);

        var sw, sh;
        if (currentOrientation() === 2) {
            sh = Math.min(device.width, device.height) || 1080;
            sw = Math.max(device.width, device.height) || 2400;
        } else {
            sw = Math.min(device.width, device.height) || 1080;
            sh = Math.max(device.width, device.height) || 2400;
        }

        var defX = Math.max(0, sw - ballPx - marginPx);
        var defY = Math.round(sh * 0.40) - Math.round(ballPx / 2);
        if (defY < 0) { defY = 0; }

        // 已经拖动过就保持用户位置，只做越界校正
        var x, y;
        if (_posX >= 0 && _posY >= 0) {
            x = _posX; y = _posY;
        } else {
            x = defX; y = defY;
        }
        if (x < 0) { x = 0; }
        if (y < 0) { y = 0; }
        if (x > sw - ballPx) { x = Math.max(0, sw - ballPx); }
        if (y > sh - ballPx) { y = Math.max(0, sh - ballPx); }

        _posX = x; _posY = y;
        try {
            ui.run(function () {
                try { _win.setPosition(x, y); } catch (e) { }
            });
        } catch (e) { }
    } catch (e) {
        Log.warn("悬浮球定位失败: " + e);
    }
}

/** 横竖屏切换时自动重新定位（游戏是横屏，切过去必须跳到横屏坐标） */
function startOrientationWatch() {
    if (_orientTimer) { return; }
    _lastOrient = currentOrientation();
    _orientTimer = setInterval(function () {
        try {
            if (!_win) { return; }
            var cur = currentOrientation();
            if (cur !== _lastOrient) {
                _lastOrient = cur;
                reposition();
            }
        } catch (e) { }
    }, 1000);
}

function stopOrientationWatch() {
    if (_orientTimer) {
        try { clearInterval(_orientTimer); } catch (e) { }
        _orientTimer = null;
    }
}

function hasPermission() {
    try { return floaty.checkPermission(); } catch (e) { return false; }
}

function requestPermission() {
    try {
        floaty.requestPermission();
        return true;
    } catch (e) {
        Log.error("申请悬浮窗权限失败: " + e);
        return false;
    }
}

/**
 * @param opts {onTap, onLongPress}
 */
function show(opts) {
    opts = opts || {};
    _onTap = opts.onTap || function () { };
    _onLong = opts.onLongPress || function () { };

    if (_win) { return true; }
    if (!hasPermission()) {
        requestPermission();
        sleep(800);
        if (!hasPermission()) {
            Log.warn("没有悬浮窗权限，悬浮球未启用");
            return false;
        }
    }

    // 圆形头像球（图标已预处理成圆形 PNG，透明底）
    var iconPath = BASE + "/assets/floaty_icon.png";
    var xml =
        '<frame clickable="true">' +
        '  <img id="icon" src="file://' + iconPath + '"' +
        '       w="56" h="56" scaleType="fitXY"' +
        '       clickable="true" longClickable="true"/>' +
        '</frame>';

    _win = floaty.rawWindow(xml);
    reposition();

    _view = null;
    try { _view = _win.icon; } catch (e) { }
    if (!_view) {
        try { _view = _win.getRootView(); } catch (e) { }
    }
    if (!_view) {
        Log.warn("悬浮球视图获取失败");
        return false;
    }

    try {
        Log.info("[ball] view=" + _view.getClass().getSimpleName() +
                 " clickable=" + _view.isClickable() + " size=" +
                 _view.getWidth() + "x" + _view.getHeight());
    } catch (e) { }

    startOrientationWatch();

    var downX = 0, downY = 0, winX = 0, winY = 0, moved = false, downAt = 0;

    try {
        _win.setTouchable(true);
        Log.info("[ball] setTouchable(true) ok");
    } catch (e) {
        Log.warn("[ball] setTouchable FAIL " + e);
    }

    _view.setOnTouchListener(function (v, event) {
        switch (event.getAction()) {
            case event.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                if (_posX >= 0 && _posY >= 0) {
                    winX = _posX; winY = _posY;
                } else {
                    try { winX = _win.getX(); winY = _win.getY(); } catch (e) { }
                }
                moved = false;
                downAt = Date.now();
                Log.info("[ball] DOWN raw=" + Math.round(downX) + "," + Math.round(downY) + " win=" + winX + "," + winY);
                return true;
            case event.ACTION_MOVE:
                var dx = event.getRawX() - downX;
                var dy = event.getRawY() - downY;
                if (Math.abs(dx) > 12 || Math.abs(dy) > 12) { moved = true; }
                if (moved) {
                    var nx = Math.round(winX + dx);
                    var ny = Math.round(winY + dy);
                    _posX = nx;
                    _posY = ny;
                    Log.info("[ball] MOVE -> " + nx + "," + ny);
                    try {
                        ui.run(function () {
                            try {
                                _win.setPosition(nx, ny);
                                var gx = -1, gy = -1;
                                try { gx = _win.getX(); gy = _win.getY(); } catch (e2) { }
                                Log.info("[ball] setPosition done, now=" + gx + "," + gy);
                            } catch (e) {
                                Log.warn("[ball] setPosition FAIL " + e);
                            }
                        });
                    } catch (e) { }
                }
                return true;
            case event.ACTION_UP:
                var held = Date.now() - downAt;
                Log.info("[ball] UP moved=" + moved + " held=" + held);
                if (!moved) {
                    if (held > 800) {
                        try { _onLong(); } catch (e) { }
                    } else {
                        try { _onTap(); } catch (e) { }
                    }
                }
                return true;
        }
        return true;
    });

    return true;
}

/** 更新状态外观：idle / running / paused */
function setState(state) {
    if (!_view) { return; }
    var alpha = 1.0;
    if (state === "idle") { alpha = 0.55; }
    else if (state === "paused") { alpha = 0.85; }
    else { alpha = 1.0; }
    try {
        ui.run(function () {
            try { _view.setAlpha(alpha); } catch (e) { }
        });
    } catch (e) { }
}

/** 兼容旧接口 */
function setLabel(txt) {
    setState(txt === "▶" ? "paused" : "running");
}

function hide() {
    stopOrientationWatch();
    try {
        if (_win) { _win.close(); }
    } catch (e) { }
    _win = null;
    _view = null;
}

function isShowing() {
    return _win !== null;
}

module.exports = {
    hasPermission: hasPermission,
    requestPermission: requestPermission,
    show: show,
    hide: hide,
    setLabel: setLabel,
    setState: setState,
    reposition: reposition,
    isShowing: isShowing
};
