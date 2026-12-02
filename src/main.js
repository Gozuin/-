"ui";
/**
 * main.js — 应用入口与界面
 */
"use strict";

/* ---------- 项目根目录解析（兼容开发环境与打包环境） ---------- */
var BASE = (function () {
    // 1) 按脚本源路径推断（打包环境返回 APK 内路径，开发环境返回磁盘路径）
    try {
        var m = engines.myEngine();
        var s = "";
        try { s = "" + m.getSourcePath(); } catch (e2) { }
        if (!s || s === "null" || s === "undefined") {
            try { s = "" + m.getSourceUri(); } catch (e2) { }
        }
        if (s && s !== "null" && s !== "undefined") {
            var i = s.lastIndexOf("/");
            if (i > 0) {
                var d = s.substring(0, i);
                if (files.exists(d + "/core/config.js")) { return d; }
            }
        }
    } catch (e3) { }

    // 2) 按工作目录推断
    try {
        var cwd = files.cwd();
        if (files.exists(cwd + "/MazeExplorer/core/config.js")) { return cwd + "/MazeExplorer"; }
        if (files.exists(cwd + "/core/config.js")) { return cwd; }
    } catch (e4) { }

    // 3) 兜底：开发机固定路径
    return "/storage/emulated/0/脚本/MazeExplorer";
})();

if (typeof global !== "undefined") { global.APP_BASE = BASE; }

var Config = require(BASE + "/core/config.js");
var Log = require(BASE + "/core/logger.js");
var Vision = require(BASE + "/core/vision.js");
var Floaty = require(BASE + "/core/floaty.js");
var Maze = require(BASE + "/modules/mazeExplore.js");

/* ================= 权限 ================= */

function permAccessibility() {
    try { return auto.service != null; } catch (e) { return false; }
}

function permOverlay() {
    return Floaty.hasPermission();
}

var _captureOk = false;

/** 异步探测截图是否真的可用（放到工作线程，避免 UI 线程阻塞） */
function probeCapture(done) {
    threads.start(function () {
        var ok = false, info = "";
        try {
            var im = images.captureScreen();
            info = im.getWidth() + "x" + im.getHeight();
            try { im.recycle(); } catch (e) { }
            ok = true;
        } catch (e) {
            info = "" + e;
        }
        _captureOk = ok;
        if (ok) {
            Log.info("截图可用，画面 " + info);
        } else {
            Log.warn("截图不可用: " + info);
        }
        try { ui.run(refreshPerm); } catch (e) { }
        if (done) { try { done(ok, info); } catch (e) { } }
    });
}

function permCapture(request) {
    if (!request) { return _captureOk; }
    // 按"横屏尺寸"申请：游戏是横屏，截图必须给出 2400x1080 的画布
    try {
        var sw = Math.max(device.width, device.height) || 2400;
        var sh = Math.min(device.width, device.height) || 1080;
        images.requestScreenCaptureAsync(sw, sh);
        Log.info("已发起截图授权（申请 " + sw + "x" + sh + "），请在系统弹窗点「允许」/「开始录制」");
        setTimeout(function () { probeCapture(); }, 2500);
    } catch (e) {
        Log.error("申请截图权限异常: " + e);
    }
    return _captureOk;
}

/** 实际校验一次截图是否真的能拿到画面 */
function verifyCapture() {
    try {
        var img = images.captureScreen();
        var w = img.getWidth(), h = img.getHeight();
        img.recycle();
        _captureOk = true;
        return { ok: true, w: w, h: h };
    } catch (e) {
        _captureOk = false;
        return { ok: false, err: "" + e };
    }
}

function openAccessibilitySettings() {
    try {
        app.startActivity({
            action: "android.settings.ACCESSIBILITY_SETTINGS"
        });
    } catch (e) {
        Log.error("打开无障碍设置失败: " + e);
    }
}

/* ================= 布局 ================= */

ui.layout(
    '<vertical bg="#101418">' +

    /* ---------- 顶栏 ---------- */
    '  <horizontal gravity="center_vertical" padding="14 12 14 8" bg="#161C22">' +
    '    <text text="少女庭园自动化脚本" textColor="#E8F0F8" textSize="18sp" textStyle="bold"/>' +
    '    <text id="statusDot" text="●" textColor="#5A6A7A" textSize="14sp" margin="10 0 0 0"/>' +
    '    <text id="statusText" text="空闲" textColor="#8FA3B8" textSize="12sp" margin="4 0 0 0"/>' +
    '  </horizontal>' +

    /* ---------- 主体 ---------- */
    '  <frame layout_weight="1">' +

    /* 首页 */
    '    <vertical id="pageHome" padding="12">' +
    '      <text text="任务" textColor="#8FA3B8" textSize="12sp" margin="4 4 0 6"/>' +
    '      <horizontal>' +
    '        <button id="btnStart" text="开始" w="0" layout_weight="1" bg="#1E88E5" textColor="#FFFFFF"/>' +
    '        <button id="btnPause" text="暂停" w="0" layout_weight="1" margin="8 0 0 0"/>' +
    '        <button id="btnStop" text="停止" w="0" layout_weight="1" margin="8 0 0 0"/>' +
    '      </horizontal>' +
    '      <text id="roundText" text="未运行" textColor="#C8D6E4" textSize="13sp" margin="4 12 0 2"/>' +
    '      <text text="快捷入口" textColor="#8FA3B8" textSize="12sp" margin="4 12 0 6"/>' +
    '      <horizontal>' +
    '        <button id="btnTask" text="配置" w="0" layout_weight="1"/>' +
    '        <button id="btnSettings" text="设置" w="0" layout_weight="1" margin="8 0 0 0"/>' +
    '        <button id="btnPerm" text="权限" w="0" layout_weight="1" margin="8 0 0 0"/>' +
    '        <button id="btnLogs" text="日志" w="0" layout_weight="1" margin="8 0 0 0"/>' +
    '      </horizontal>' +
    '      <text text="最近日志" textColor="#8FA3B8" textSize="12sp" margin="4 14 0 6"/>' +
    '      <scroll layout_weight="1" bg="#0C1014" padding="8" marginTop="0">' +
    '        <text id="logPreview" text="" textColor="#93A4B6" textSize="11sp" typeface="monospace"/>' +
    '      </scroll>' +
    '      <img id="welcomeArt" w="260" h="52" scaleType="fitCenter" gravity="center" margin="0 14 0 4"/>' +
    '    </vertical>' +

    /* 任务配置 */
    '    <vertical id="pageTask" padding="12" visibility="gone">' +
    '      <text text="强化目标（按顺序执行）" textColor="#E8F0F8" textSize="14sp"/>' +
    '      <text text="选三项，游戏结束一轮后会依次强化" textColor="#66788A" textSize="11sp" margin="0 2 0 8"/>' +
    '      <button id="slot1" text="目标 1" textSize="13sp"/>' +
    '      <button id="slot2" text="目标 2" textSize="13sp" margin="0 6 0 0"/>' +
    '      <button id="slot3" text="目标 3" textSize="13sp" margin="0 6 0 0"/>' +
    '      <text text="打几遍（0 = 无限）" textColor="#E8F0F8" textSize="14sp" margin="0 14 0 6"/>' +
    '      <input id="inpRounds" inputType="number" text="1" textSize="14sp"/>' +
    '      <horizontal margin="0 18 0 0">' +
    '        <button id="btnSaveTask" text="保存" w="0" layout_weight="1" bg="#1E88E5" textColor="#FFFFFF"/>' +
    '        <button id="btnBackTask" text="返回" w="0" layout_weight="1" margin="8 0 0 0"/>' +
    '      </horizontal>' +
    '    </vertical>' +

    /* 设置 */
    '    <vertical id="pageSettings" padding="12" visibility="gone">' +
    '      <horizontal gravity="center_vertical">' +
    '        <text text="显示悬浮球" textColor="#E8F0F8" textSize="14sp" w="0" layout_weight="1"/>' +
    '        <switch id="swFloaty" checked="true"/>' +
    '      </horizontal>' +
    '      <horizontal gravity="center_vertical" margin="0 14 0 0">' +
    '        <text text="后台保活（电池优化）" textColor="#E8F0F8" textSize="14sp" w="0" layout_weight="1"/>' +
    '        <text id="batteryState" text="检测中" textColor="#8FA3B8" textSize="12sp" margin="0 0 8 0"/>' +
    '        <button id="btnBattery" text="去设置" textSize="12sp" h="36"/>' +
    '      </horizontal>' +
    '      <text text="关闭电池优化可防止脚本被系统杀掉" textColor="#66788A" textSize="11sp" margin="0 2 0 10"/>' +
    '      <text text="运行模式" textColor="#E8F0F8" textSize="14sp" margin="0 14 0 6"/>' +
    '      <horizontal>' +
    '        <button id="btnModePush" text="自动推关" w="0" layout_weight="1" textSize="13sp"/>' +
    '        <button id="btnModeLoop" text="循环刷取" w="0" layout_weight="1" textSize="13sp" margin="8 0 0 0"/>' +
    '      </horizontal>' +
    '      <text text="推关：持续往下一关推，战斗较长，等 2 分钟" textColor="#66788A" textSize="11sp" margin="0 4 0 0"/>' +
    '      <text text="循环：每轮结束点左箭头退回上一关再刷，等 1 分钟" textColor="#66788A" textSize="11sp"/>' +
    '      <text text="每步延迟 (ms)" textColor="#E8F0F8" textSize="14sp" margin="0 10 0 6"/>' +
    '      <input id="inpDelay" inputType="number" textSize="14sp"/>' +
    '      <text text="找图超时 (ms)" textColor="#E8F0F8" textSize="14sp" margin="0 12 0 6"/>' +
    '      <input id="inpTimeout" inputType="number" textSize="14sp"/>' +
    '      <text text="匹配阈值 (0.5 ~ 1.0)" textColor="#E8F0F8" textSize="14sp" margin="0 12 0 6"/>' +
    '      <input id="inpThreshold" inputType="number" textSize="14sp"/>' +
    '      <horizontal margin="0 18 0 0">' +
    '        <button id="btnSaveCfg" text="保存" w="0" layout_weight="1" bg="#1E88E5" textColor="#FFFFFF"/>' +
    '        <button id="btnBackCfg" text="返回" w="0" layout_weight="1" margin="8 0 0 0"/>' +
    '      </horizontal>' +
    '    </vertical>' +

    /* 权限 */
    '    <vertical id="pagePerm" padding="12" visibility="gone">' +
    '      <text text="运行所需权限" textColor="#E8F0F8" textSize="14sp" margin="0 0 0 8"/>' +
    '      <horizontal gravity="center_vertical" margin="0 4 0 0">' +
    '        <text text="无障碍服务" textColor="#C8D6E4" textSize="13sp" w="0" layout_weight="1"/>' +
    '        <text id="permA11y" text="检测中" textColor="#8FA3B8" textSize="12sp" margin="0 0 8 0"/>' +
    '        <button id="btnA11y" text="去开启" textSize="12sp" h="36"/>' +
    '      </horizontal>' +
    '      <horizontal gravity="center_vertical" margin="0 4 0 0">' +
    '        <text text="悬浮窗权限" textColor="#C8D6E4" textSize="13sp" w="0" layout_weight="1"/>' +
    '        <text id="permOverlay" text="检测中" textColor="#8FA3B8" textSize="12sp" margin="0 0 8 0"/>' +
    '        <button id="btnOverlay" text="去开启" textSize="12sp" h="36"/>' +
    '      </horizontal>' +
    '      <horizontal gravity="center_vertical" margin="0 4 0 0">' +
    '        <text text="屏幕截图" textColor="#C8D6E4" textSize="13sp" w="0" layout_weight="1"/>' +
    '        <text id="permCap" text="检测中" textColor="#8FA3B8" textSize="12sp" margin="0 0 8 0"/>' +
    '        <button id="btnCap" text="去授权" textSize="12sp" h="36"/>' +
    '      </horizontal>' +
    '      <button id="btnRecheck" text="重新检测" margin="0 16 0 0"/>' +
    '      <button id="btnBackPerm" text="返回"/>' +
    '    </vertical>' +

    /* 日志 */
    '    <vertical id="pageLogs" padding="12" visibility="gone">' +
    '      <horizontal>' +
    '        <button id="btnCopyLog" text="复制全部" w="0" layout_weight="1" bg="#1E88E5" textColor="#FFFFFF"/>' +
    '        <button id="btnClearLog" text="清空" w="0" layout_weight="1" margin="8 0 0 0"/>' +
    '        <button id="btnBackLog" text="返回" w="0" layout_weight="1" margin="8 0 0 0"/>' +
    '      </horizontal>' +
    '      <scroll layout_weight="1" bg="#0C1014" padding="8" marginTop="8">' +
    '        <text id="logFull" text="" textColor="#93A4B6" textSize="11sp" typeface="monospace"/>' +
    '      </scroll>' +
    '    </vertical>' +

    '  </frame>' +
    '</vertical>'
);

/* ================= 页面切换 ================= */

var PAGES = ["pageHome", "pageTask", "pageSettings", "pagePerm", "pageLogs"];

function showPage(id) {
    for (var i = 0; i < PAGES.length; i++) {
        ui[PAGES[i]].setVisibility(PAGES[i] === id ? 0 : 8);
    }
}

/* ================= 日志渲染 ================= */

function refreshLogs() {
    var lines = Log.all();
    var tail = [];
    var start = Math.max(0, lines.length - 6);
    for (var i = start; i < lines.length; i++) {
        var l = lines[i];
        tail.push("[" + l.t + "][" + l.level.charAt(0) + "] " + l.msg);
    }
    ui.logPreview.setText(tail.join("\n"));
    ui.logFull.setText(Log.asText());
}

var _logTimer = null;
function startLogTimer() {
    if (_logTimer) { return; }
    _logTimer = setInterval(function () {
        try { ui.run(refreshLogs); } catch (e) { }
    }, 1000);
}

/* ================= 状态显示 ================= */

function refreshStatus() {
    var running = Maze.isRunning();
    var paused = Maze.isPaused();
    if (!running) {
        ui.statusText.setText("空闲");
        ui.statusDot.setTextColor(android.graphics.Color.parseColor("#5A6A7A"));
        ui.roundText.setText("未运行");
        Floaty.setState("idle");
        return;
    }
    if (paused) {
        ui.statusText.setText("已暂停");
        ui.statusDot.setTextColor(android.graphics.Color.parseColor("#FFB300"));
        Floaty.setState("paused");
    } else {
        ui.statusText.setText("运行中");
        ui.statusDot.setTextColor(android.graphics.Color.parseColor("#43A047"));
        Floaty.setState("running");
    }
    ui.roundText.setText("第 " + Maze.getRound() + " 轮" +
        (Config.get("rounds") > 0 ? (" / 共 " + Config.get("rounds") + " 轮") : "（无限）"));
}

var _statusTimer = null;
function startStatusTimer() {
    if (_statusTimer) { return; }
    _statusTimer = setInterval(function () {
        try { ui.run(refreshStatus); } catch (e) { }
    }, 800);
}

/* ================= 任务控制 ================= */

var _taskThread = null;

/** 轻量提示：任意线程都能安全调用 */
function tips(msg) {
    try {
        ui.run(function () {
            try { toast(msg); } catch (e) { }
        });
    } catch (e) {
        try { toast(msg); } catch (e2) { }
    }
}

function startTask(silent) {
    if (Maze.isRunning()) {
        Log.warn("任务已在运行");
        return;
    }
    if (!permAccessibility()) {
        Log.error("无障碍服务未开启，无法点击");
        if (!silent) { showPage("pagePerm"); }
        return;
    }

    if (Config.get("useFloaty")) {
        if (!Floaty.isShowing()) {
            Floaty.show({
                onTap: function () {
                    if (Maze.isPaused()) {
                        Maze.resume();
                        Log.info("悬浮球：继续");
                        tips("▶ 已继续");
                    } else if (Maze.isRunning()) {
                        Maze.pause();
                        Log.info("悬浮球：暂停");
                        tips("⏸ 已暂停");
                    } else {
                        // 未运行：直接启动任务，不切换 UI 页面（避免抢前台弹界面）
                        threads.start(function () { startTask(true); });
                        tips("▶ 已开始");
                    }
                    try { ui.run(refreshStatus); } catch (e) { }
                },
                onLongPress: function () {
                    Maze.stop();
                    Log.warn("悬浮球长按：停止任务");
                    try { ui.run(refreshStatus); } catch (e) { }
                }
            });
        }
    }

    _taskThread = threads.start(function () {
        // 截图权限已在 UI 层申请；这里只校验，绝不阻塞申请
        if (!_captureOk) {
            Log.error("尚未获得截图权限，请到「权限」页点「去授权」");
            try { ui.run(function () { showPage("pagePerm"); }); } catch (e) { }
            return;
        }

        var size = "";
        try {
            var im = images.captureScreen();
            size = im.getWidth() + "x" + im.getHeight();
            im.recycle();
        } catch (e) {
            Log.error("截图失败: " + e);
            return;
        }
        Log.info("截图画面: " + size);

        try {
            Maze.run({
                onLost: function () {
                    Log.warn("已切出游戏，任务挂起，回到游戏后点悬浮球继续");
                }
            });
        } catch (e) {
            Log.error("任务线程异常: " + e);
        } finally {
            try { ui.run(refreshStatus); } catch (e) { }
        }
    });
}

/* ================= 事件绑定 ================= */

ui.btnStart.on("click", function () {
    startTask();
});

ui.btnPause.on("click", function () {
    if (!Maze.isRunning()) { return; }
    if (Maze.isPaused()) {
        Maze.resume();
        Log.info("继续运行");
    } else {
        Maze.pause();
        Log.info("已暂停");
    }
    refreshStatus();
});

ui.btnStop.on("click", function () {
    Maze.stop();
    Log.warn("已请求停止");
    refreshStatus();
});

ui.btnTask.on("click", function () { loadTaskPage(); showPage("pageTask"); });
ui.btnSettings.on("click", function () { loadSettingsPage(); showPage("pageSettings"); });
ui.btnPerm.on("click", function () { refreshPerm(); showPage("pagePerm"); });
ui.btnLogs.on("click", function () { refreshLogs(); showPage("pageLogs"); });

ui.btnBackTask.on("click", function () { showPage("pageHome"); });
ui.btnBackCfg.on("click", function () { showPage("pageHome"); });
ui.btnBackPerm.on("click", function () { showPage("pageHome"); });
ui.btnBackLog.on("click", function () { showPage("pageHome"); });

/* -------- 任务配置 -------- */

var _slots = [null, null, null];

function slotLabel(idx) {
    if (!_slots[idx]) { return "目标 " + (idx + 1) + "：未选择"; }
    var e = Config.findItem(_slots[idx]);
    if (!e) { return "目标 " + (idx + 1) + "：未选择"; }
    return "目标 " + (idx + 1) + "：" + e.group + (e.sub ? (">" + e.sub) : "") + " > " + e.item.label;
}

function refreshSlotButtons() {
    ui.slot1.setText(slotLabel(0));
    ui.slot2.setText(slotLabel(1));
    ui.slot3.setText(slotLabel(2));
}

function loadTaskPage() {
    var saved = Config.get("enhanceSlots") || [];
    _slots = [saved[0] || null, saved[1] || null, saved[2] || null];
    ui.inpRounds.setText("" + (Config.get("rounds") || 0));
    refreshSlotButtons();
}

function pickSlot(idx) {
    var flat = Config.flatItems();
    var labels = ["（不选择）"];
    for (var i = 0; i < flat.length; i++) { labels.push(flat[i].label); }

    // dialogs 会阻塞，必须放到工作线程，否则 UI 线程报错
    threads.start(function () {
        try {
            var sel = dialogs.select("选择目标 " + (idx + 1), labels);
            if (sel < 0) { return; }
            var newId = sel === 0 ? null : flat[sel - 1].id;
            ui.run(function () {
                _slots[idx] = newId;
                refreshSlotButtons();
            });
        } catch (e) {
            Log.error("选择目标失败: " + e);
        }
    });
}

ui.slot1.on("click", function () { pickSlot(0); });
ui.slot2.on("click", function () { pickSlot(1); });
ui.slot3.on("click", function () { pickSlot(2); });

ui.btnSaveTask.on("click", function () {
    var rounds = parseInt(ui.inpRounds.getText(), 10);
    if (isNaN(rounds) || rounds < 0) { rounds = 0; }
    var slotCopy = [_slots[0] || "", _slots[1] || "", _slots[2] || ""];
    threads.start(function () {
        try {
            Config.set("enhanceSlots", slotCopy);
            Config.set("rounds", rounds);
            Log.info("配置已保存：轮数=" + rounds + "，目标=" + slotCopy.join(","));
            ui.run(function () {
                toast("已保存");
                showPage("pageHome");
            });
        } catch (e) {
            Log.error("保存配置失败: " + e);
        }
    });
});

/* -------- 设置 -------- */

function refreshModeButtons() {
    var mode = Config.get("mode") || "push";
    var onBg = android.graphics.Color.parseColor("#1E88E5");
    var offBg = android.graphics.Color.parseColor("#37474F");
    try {
        ui.btnModePush.setBackgroundColor(mode === "push" ? onBg : offBg);
        ui.btnModePush.setTextColor(android.graphics.Color.WHITE);
        ui.btnModeLoop.setBackgroundColor(mode === "loop" ? onBg : offBg);
        ui.btnModeLoop.setTextColor(android.graphics.Color.WHITE);
    } catch (e) { }
}

ui.btnModePush.on("click", function () {
    threads.start(function () {
        try {
            Config.set("mode", "push");
            Log.info("运行模式 -> 自动推关（待机 2 分钟）");
            ui.run(function () { refreshModeButtons(); toast("已切换：自动推关"); });
        } catch (e) { Log.error("切换模式失败: " + e); }
    });
});

ui.btnModeLoop.on("click", function () {
    threads.start(function () {
        try {
            Config.set("mode", "loop");
            Log.info("运行模式 -> 循环刷取（待机 1 分钟，结束回退上一关）");
            ui.run(function () { refreshModeButtons(); toast("已切换：循环刷取"); });
        } catch (e) { Log.error("切换模式失败: " + e); }
    });
});

function loadSettingsPage() {
    ui.swFloaty.setChecked(!!Config.get("useFloaty"));
    ui.inpDelay.setText("" + Config.get("stepDelay"));
    ui.inpTimeout.setText("" + Config.get("waitTimeout"));
    ui.inpThreshold.setText("" + Config.get("threshold"));
    refreshModeButtons();
    refreshBatteryState();
}

/** 是否已加入电池优化白名单 */
function isIgnoringBattery() {
    try {
        var pm = context.getSystemService(context.POWER_SERVICE);
        return pm.isIgnoringBatteryOptimizations(context.getPackageName());
    } catch (e) {
        return false;
    }
}

function refreshBatteryState() {
    var ok = isIgnoringBattery();
    ui.batteryState.setText(ok ? "已忽略" : "未设置");
    ui.batteryState.setTextColor(android.graphics.Color.parseColor(ok ? "#43A047" : "#E53935"));
}

function openBatterySettings() {
    var pkg = context.getPackageName();
    // 1) 直接申请忽略电池优化（部分 ROM 支持直达）
    try {
        app.startActivity({
            action: "android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            data: "package:" + pkg
        });
        Log.info("已打开电池优化申请页");
        return;
    } catch (e) { }

    // 2) 退回电池优化列表
    try {
        app.startActivity({ action: "android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS" });
        Log.info("已打开电池优化列表，请找到本应用并选择「不限制」");
        return;
    } catch (e2) { }

    // 3) 再退回应用详情页
    try {
        app.startActivity({
            action: "android.settings.APPLICATION_DETAILS_SETTINGS",
            data: "package:" + pkg
        });
        Log.warn("已打开应用详情页，请手动进入「电池」相关设置");
    } catch (e3) {
        Log.error("无法打开电池设置: " + e3);
    }
}

ui.btnBattery.on("click", function () {
    openBatterySettings();
    setTimeout(function () {
        try { ui.run(refreshBatteryState); } catch (e) { }
    }, 1500);
});

ui.btnSaveCfg.on("click", function () {
    var delay = parseInt(ui.inpDelay.getText(), 10);
    var timeout = parseInt(ui.inpTimeout.getText(), 10);
    var threshold = parseFloat(ui.inpThreshold.getText());
    var useFloaty = ui.swFloaty.isChecked();

    threads.start(function () {
        try {
            Config.set("useFloaty", useFloaty);
            if (!isNaN(delay) && delay >= 0) { Config.set("stepDelay", delay); }
            if (!isNaN(timeout) && timeout > 0) { Config.set("waitTimeout", timeout); }
            if (!isNaN(threshold) && threshold > 0.3 && threshold <= 1) {
                Config.set("threshold", threshold);
            }
            if (!useFloaty) { Floaty.hide(); }
            Log.info("设置已保存");
            ui.run(function () {
                toast("已保存");
                showPage("pageHome");
            });
        } catch (e) {
            Log.error("保存设置失败: " + e);
        }
    });
});

/* -------- 权限 -------- */

function refreshPerm() {
    var a11y = permAccessibility();
    var ov = permOverlay();
    var cap = _captureOk;

    ui.permA11y.setText(a11y ? "已开启" : "未开启");
    ui.permA11y.setTextColor(android.graphics.Color.parseColor(a11y ? "#43A047" : "#E53935"));
    ui.permOverlay.setText(ov ? "已开启" : "未开启");
    ui.permOverlay.setTextColor(android.graphics.Color.parseColor(ov ? "#43A047" : "#E53935"));
    ui.permCap.setText(cap ? "已授权" : "未授权");
    ui.permCap.setTextColor(android.graphics.Color.parseColor(cap ? "#43A047" : "#E53935"));
}

ui.btnA11y.on("click", function () { openAccessibilitySettings(); });
ui.btnOverlay.on("click", function () {
    Log.info("申请悬浮窗权限...");
    Floaty.requestPermission();
    setTimeout(function () {
        try { ui.run(refreshPerm); } catch (e) { }
    }, 600);
});
ui.btnCap.on("click", function () {
    Log.info("申请屏幕截图权限...");
    permCapture(true);
});
ui.btnRecheck.on("click", function () { refreshPerm(); });

/* -------- 日志 -------- */

ui.btnCopyLog.on("click", function () { Log.copyAll(); });
ui.btnClearLog.on("click", function () { Log.clear(); refreshLogs(); });

/* ================= 初始化 ================= */

(function init() {
    Log.info("应用启动");
    Log.info("屏幕: " + device.width + "x" + device.height + " | SDK " + device.sdkInt);
    Log.info("资源根: " + BASE);

    // 欢迎艺术字（用 src 属性设置，打包环境无 setImageBitmap）
    try {
        var wpath = BASE + "/assets/welcome.png";
        if (files.exists(wpath)) {
            ui.welcomeArt.attr("src", "file://" + wpath);
        } else {
            Log.warn("欢迎图不存在: " + wpath);
        }
    } catch (e) {
        Log.warn("欢迎图加载失败: " + e);
    }

    refreshPerm();
    refreshSlotButtons();
    refreshStatus();
    refreshLogs();
    startStatusTimer();
    startLogTimer();

    if (!permAccessibility()) {
        Log.warn("无障碍未开启，请先到「权限」页开启");
    }
})();

// 保持脚本存活
setInterval(function () { }, 1000);
