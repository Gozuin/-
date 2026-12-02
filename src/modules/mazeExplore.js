/**
 * mazeExplore.js — 迷宫探索任务模块
 *
 * 界面驱动：每一轮只看「当前是哪个界面」，然后执行该界面对应的动作组，
 * 做完就 continue，不回头重复点同一个东西。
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
var Enhance = require(BASE + "/modules/maze/enhance.js");

/* ---------------- 关卡优先级 ---------------- */
// 数字越小越优先；BOSS_BATTLE 出现即必选
var LEVEL_PRIORITY = [
    { name: "BOSS_BATTLE", pri: 0 },
    { name: "RISKY_BATTLE", pri: 1 },
    { name: "BATTLE", pri: 2 },
    { name: "SHOP", pri: 3 },
    { name: "REST", pri: 4 },
    { name: "HELP", pri: 5 },
    { name: "EVENT", pri: 6 }
];

// 长名先匹配，避免 BATTLE 命中 RISKY_BATTLE 的后半段
var LEVEL_MATCH_ORDER = [
    "RISKY_BATTLE", "BOSS_BATTLE", "BATTLE", "SHOP", "REST", "HELP", "EVENT"
];

/* ---------------- 奖励卡片优先级 ---------------- */
var CARD_TIERS = [
    {
        pri: 1, files: [
            "cards/P1_01_longgong", "cards/P1_23_longgongshoucang"
        ]
    },
    {
        pri: 2, files: [
            "cards/P2_02_shuangchong", "cards/P2_03_gongming", "cards/P2_04_chaozai",
            "cards/P2_05_juedui", "cards/P2_06_kuaisu", "cards/P2_07_zengfu",
            "cards/P2_08_xiangwei", "cards/P2_09_jingying"
        ]
    },
    {
        pri: 3, files: [
            "cards/P3_10_huoli", "cards/P3_11_fusu", "cards/P3_12_nengliang",
            "cards/P3_13_xinxing", "cards/P3_14_xitong"
        ]
    },
    {
        pri: 4, files: [
            "cards/P4_15_sanwei", "cards/P4_16_zhuangjia", "cards/P4_17_fengshou",
            "cards/P4_18_xiyali", "cards/P4_19_shengmingbao", "cards/P4_20_shengmingzhi",
            "cards/P4_21_jingmian", "cards/P4_22_haer",
            "cards/RELIC_01_maichong", "cards/RELIC_02_baolie",
            "cards/RELIC_03_lieyan", "cards/RELIC_04_shanghaijianmian"
        ]
    }
];

/* ---------------- 卡片名称关键词（OCR 保底用） ---------------- */
var CARD_KEYWORDS = [
    { pri: 1, words: ["龙宫矿核心", "龙宫收藏"] },
    {
        pri: 2, words: [
            "双重连击", "共鸣", "超载突袭", "绝对领域",
            "快速代码", "增幅齿轮", "相位转移", "精英增幅"
        ]
    },
    { pri: 3, words: ["活力核心", "复苏", "能量电池", "新星恢复", "系统修复"] },
    {
        pri: 4, words: [
            "三位一体", "装甲齿轮", "丰收", "下压力", "生命爆发",
            "生命之力", "镜面反射", "哈尔护盾",
            "脉冲", "爆裂", "烈焰地狱", "伤害减免"
        ]
    }
];

/* 卡牌标题所在纵向范围（2400x1080 基准） */
var CARD_TITLE_TOP = 200;
var CARD_TITLE_BOTTOM = 285;
/* 标题下方多远算卡片中心（用于点击） */
var CARD_BODY_OFFSET = 310;

/** OCR 保底选卡：读卡片标题，按关键词优先级返回 */
function pickCardByOCR() {
    var img = null;
    try {
        // 注意：ocr.detect 会回收传入的图像，必须用独立截图，绝不能用 Vision 缓存
        try {
            img = images.captureScreen();
        } catch (e0) {
            Log.warn("OCR 保底：独立截图失败 " + e0);
            return null;
        }
        var raw = null;
        try { raw = ocr.detect(img); } catch (e) {
            Log.warn("OCR 不可用: " + e);
            return null;
        } finally {
            try { img.recycle(); } catch (e) { }
            img = null;
        }
        if (!raw || !raw.length) { return null; }

        var titles = [];
        for (var i = 0; i < raw.length; i++) {
            var it = raw[i];
            var b = it.bounds;
            if (!b) { continue; }
            var cy = (b.top + b.bottom) / 2;
            if (cy < CARD_TITLE_TOP || cy > CARD_TITLE_BOTTOM) { continue; }
            var txt = ("" + it.text).replace(/\s+/g, "");
            if (!txt) { continue; }
            titles.push({
                text: txt,
                cx: Math.round((b.left + b.right) / 2),
                cy: Math.round(cy + CARD_BODY_OFFSET)
            });
        }
        if (!titles.length) {
            Log.warn("OCR 保底：标题区未识别到文字");
            return null;
        }

        var names = [];
        for (var t = 0; t < titles.length; t++) { names.push(titles[t].text); }
        Log.info("OCR 读到卡片名: " + names.join(" / "));

        for (var pi = 0; pi < CARD_KEYWORDS.length; pi++) {
            var tier = CARD_KEYWORDS[pi];
            for (var wi = 0; wi < tier.words.length; wi++) {
                for (var ti = 0; ti < titles.length; ti++) {
                    if (titles[ti].text.indexOf(tier.words[wi]) >= 0) {
                        return {
                            name: "OCR_" + tier.words[wi],
                            tier: tier.pri,
                            byOcr: true,
                            match: {
                                point: { x: titles[ti].cx, y: titles[ti].cy },
                                similarity: 1
                            }
                        };
                    }
                }
            }
        }
        Log.warn("OCR 保底：卡片名都不在优先级表内");
    } catch (e) {
        Log.warn("OCR 选卡异常: " + e);
    } finally {
        if (img) { try { img.recycle(); } catch (e2) { } }
    }
    return null;
}


/* ---------------- 运行时状态 ---------------- */
var state = {
    running: false,
    paused: false,
    stopped: false,
    round: 0,
    lastNoMatchAt: 0,
    lastAction: "",
    lastActionAt: 0
};

function now() { return Date.now(); }

/** 暂停/停止检查点，所有长流程里都要调用 */
function checkpoint() {
    while (state.paused && !state.stopped) {
        sleep(200);
    }
    if (state.stopped) {
        throw "STOPPED";
    }
}

function sleepMs(ms) {
    var t = ms || Config.get("stepDelay") || 500;
    sleep(t);
}

/* ---------------- 点击保护 ----------------
 * 同一个目标在短时间内反复点击 = 死循环征兆，
 * 超过阈值就跳过并记录，避免把游戏点崩。
 */
var _clickGuard = {
    key: "",
    at: 0,
    count: 0
};

var CLICK_GUARD_MS = 4000;    // 判定为"同一次操作"的时间窗
var CLICK_GUARD_MAX = 2;      // 窗口内最多点几次

/**
 * 受保护的点击：返回 true 表示真的点了，false 表示被拦下
 * @param key 目标标识（模板名 + 大概位置）
 */
function safeClick(key, x, y) {
    var t = Date.now();
    if (_clickGuard.key === key && (t - _clickGuard.at) < CLICK_GUARD_MS) {
        _clickGuard.count++;
        if (_clickGuard.count > CLICK_GUARD_MAX) {
            Log.warn("「" + key + "」在 " + CLICK_GUARD_MS + "ms 内已点击 " +
                (_clickGuard.count - 1) + " 次无进展，本次跳过");
            return false;
        }
    } else {
        _clickGuard.key = key;
        _clickGuard.count = 1;
    }
    _clickGuard.at = t;
    return Vision.clickPoint(x, y);
}

function safeClickMatch(key, m) {
    if (!m) { return false; }
    return safeClick(key, m.x + Math.round(m.w / 2), m.y + Math.round(m.h / 2));
}

/** 界面指纹：粗略哈希，用来判断"点完界面到底变没变" */
var _lastFingerprint = "";
var _lastFingerprintAt = 0;

function screenFingerprint() {
    // 只取 8x5 = 40 个采样点：足够判断"画面是否变了"，
    // 又不会因为大量 images.pixel 调用把底层位图拖失效
    var img = null;
    try {
        img = Vision.capture();
        var w = img.getWidth(), h = img.getHeight();
        var sum = 0;
        for (var gy = 0; gy < 5; gy++) {
            for (var gx = 0; gx < 8; gx++) {
                var x = Math.floor(w * (gx + 1) / 9);
                var y = Math.floor(h * (gy + 1) / 6);
                if (x >= w) { x = w - 1; }
                if (y >= h) { y = h - 1; }
                var c = images.pixel(img, x, y);
                sum = (sum * 31 + colors.red(c) * 7 + colors.green(c) * 13 + colors.blue(c) * 17) % 1000000007;
            }
        }
        return "" + sum;
    } catch (e) {
        return "";
    }
}

function markFingerprint() {
    _lastFingerprint = screenFingerprint();
    _lastFingerprintAt = Date.now();
}

function fingerprintChanged() {
    var fp = screenFingerprint();
    return fp !== _lastFingerprint;
}

/** 防止同一个动作在极短时间内重复执行 */
function throttle(key, ms) {
    var t = now();
    if (state.lastAction === key && (t - state.lastActionAt) < (ms || 300)) {
        return false;
    }
    state.lastAction = key;
    state.lastActionAt = t;
    return true;
}

/* ---------------- 关卡选择 ---------------- */

/**
 * 在路线选择界面挑出要进的关卡
 *
 * 界面规律（实测）：
 *   左列 = 已走过（彩色）  中列 = 可选（彩色）  右列 = 未解锁（灰度）
 * 走过与可选在颜色上无法区分（S≈141 vs 147），但未解锁是灰度（S≈25）。
 * 所以：先按饱和度剔除未解锁 → 取 x 最大的那一列 = 可选列 → 按优先级选。
 */
function pickLevel() {
    var raw = [];
    var occupied = [];

    for (var oi = 0; oi < LEVEL_MATCH_ORDER.length; oi++) {
        var name = LEVEL_MATCH_ORDER[oi];
        var hits = Vision.findAll("levels/" + name, { threshold: 0.90, max: 12 });
        for (var hi = 0; hi < hits.length; hi++) {
            var h = hits[hi];
            var cx = h.x + Math.round(h.w / 2);
            var cy = h.y + Math.round(h.h / 2);
            var taken = false;
            for (var k = 0; k < occupied.length; k++) {
                if (Math.abs(cx - occupied[k].cx) < 70 && Math.abs(cy - occupied[k].cy) < 35) {
                    taken = true;
                    break;
                }
            }
            if (taken) { continue; }
            occupied.push({ cx: cx, cy: cy });
            raw.push({ name: name, match: h, cx: cx, cy: cy });
        }
    }

    if (!raw.length) {
        Log.warn("界面上没有任何关卡名");
        return null;
    }

    // 剔除未解锁（灰度）
    var alive = [];
    for (var i = 0; i < raw.length; i++) {
        var st = Vision.regionColorStats(raw[i].match);
        if (st.n > 20 && st.s < 60) {
            continue;
        }
        alive.push(raw[i]);
    }
    if (!alive.length) {
        Log.warn("所有关卡节点都是未解锁状态");
        return null;
    }

    // 取 x 最大的一列 = 可选列
    var maxX = -1;
    for (var j = 0; j < alive.length; j++) {
        if (alive[j].cx > maxX) { maxX = alive[j].cx; }
    }
    var group = [];
    for (var m = 0; m < alive.length; m++) {
        if (Math.abs(alive[m].cx - maxX) < 130) { group.push(alive[m]); }
    }
    if (!group.length) { group = alive; }

    // 按优先级挑，同级随机
    for (var p = 0; p < LEVEL_PRIORITY.length; p++) {
        var cands = [];
        for (var q = 0; q < group.length; q++) {
            if (group[q].name === LEVEL_PRIORITY[p].name) { cands.push(group[q]); }
        }
        if (cands.length) {
            var pick = cands[Math.floor(Math.random() * cands.length)];
            Log.info("选中关卡 " + pick.name + "（优先级 " + LEVEL_PRIORITY[p].pri +
                "，可选共 " + group.length + " 个）");
            return pick.match;
        }
    }

    var names = [];
    for (var z = 0; z < group.length; z++) { names.push(group[z].name); }
    Log.warn("可选关卡不在优先级表内: " + names.join(",") + "，取第一个");
    return group[0].match;
}

/* ---------------- 奖励卡片选择 ---------------- */

function pickCard() {
    for (var p = 0; p < CARD_TIERS.length; p++) {
        var tier = CARD_TIERS[p];
        var found = [];
        for (var i = 0; i < tier.files.length; i++) {
            var hits = Vision.findAll(tier.files[i], {
                threshold: Config.get("threshold"),
                max: 4
            });
            for (var j = 0; j < hits.length; j++) {
                found.push({ name: tier.files[i], match: hits[j], tier: tier.pri });
            }
        }
        if (found.length) {
            var pick = found[Math.floor(Math.random() * found.length)];
            return pick;
        }
    }

    // 模板全部未命中 -> OCR 文字识别保底
    var ocrPick = pickCardByOCR();
    if (ocrPick) {
        Log.info("模板未命中，OCR 保底选中：" + ocrPick.name + "（P" + ocrPick.tier + "）");
        return ocrPick;
    }
    return null;
}

/* ---------------- 主循环 ---------------- */

/**
 * @param ctx {onRoundStart, onRoundEnd, isPaused, isStopped}
 */
function run(ctx) {
    state.running = true;
    state.stopped = false;
    state.round = 0;
    state.lastNoMatchAt = now();

    var maxRounds = Config.get("rounds") || 0;   // 0 = 无限
    var waitTimeout = Config.get("waitTimeout") || 6000;

    Log.info("===== 迷宫探索启动，目标轮数: " + (maxRounds > 0 ? maxRounds : "无限") + " =====");

    try {
        while (!state.stopped) {
            checkpoint();

            try {
            var acted = false;

            /* ① 强化界面（有「购买倍率」或「最大强化」） */
            if (Enhance.detect()) {
                Log.info("进入强化界面");
                Enhance.run(ctx);
                Log.info("强化流程结束");
                acted = true;
            }

            /* ② 路线选择界面（右下角有「路线选择」按钮） */
            if (!acted) {
                var enterBtn = Vision.find("buttons/real_route", {
                    threshold: Config.get("threshold")
                });
                if (enterBtn) {
                    var lv = pickLevel();
                    if (lv) {
                        safeClickMatch("level:" + lv.name, lv);
                        sleepMs(400);
                    } else {
                        Log.warn("路线选择界面未找到可选关卡，直接点进入");
                    }
                    var btn2 = Vision.find("buttons/real_route", {
                        threshold: Config.get("threshold"), force: true
                    });
                    if (btn2) {
                        if (safeClickMatch("route-enter", btn2)) {
                            Log.info("点击「路线选择」进入关卡");
                        }
                    }
                    sleepMs(1200);
                    acted = true;
                }
            }

            /* ③ 事件界面（蓝白渐变选择框） */
            if (!acted) {
                var ev = Vision.findAll("events/event_box", { threshold: Config.get("threshold"), max: 4 });
                if (!ev.length) {
                    ev = Vision.findAll("events/event_box2", { threshold: Config.get("threshold"), max: 4 });
                }
                if (ev.length) {
                    var e = ev[Math.floor(Math.random() * ev.length)];
                    safeClickMatch("event", e);
                    Log.info("点击事件选项");
                    sleepMs(800);
                    acted = true;
                }
            }

            /* ④ 主界面（探索准备） */
            if (!acted) {
                var prep = Vision.find("buttons/real_zhunbei", { threshold: Config.get("threshold") });
                if (prep) {
                    if (maxRounds > 0 && state.round >= maxRounds) {
                        Log.info("已达到目标轮数 " + maxRounds + "，结束");
                        break;
                    }

                    var mode = Config.get("mode") || "push";

                    // 循环刷取模式：先点区域左侧箭头退回上一关，再开新一轮
                    if (mode === "loop") {
                        // 主界面刚切回来时可能有过渡动画，重试几次再放弃
                        var arrow = null;
                        for (var atry = 0; atry < 4; atry++) {
                            arrow = Vision.find("buttons/real_arrow_left", {
                                threshold: 0.88, force: true
                            });
                            if (arrow) { break; }
                            sleep(700);
                        }
                        if (arrow) {
                            if (safeClickMatch("arrow-left", arrow)) {
                                Log.info("循环模式：点击区域左箭头，退回上一关");
                            }
                            sleepMs(1500);
                            // 回退后界面刷新，重新定位「探索准备」
                            var prep2 = Vision.find("buttons/real_zhunbei", {
                                threshold: Config.get("threshold"), force: true
                            });
                            if (prep2) { prep = prep2; }
                        } else {
                            Log.warn("循环模式：重试 4 次仍未找到区域左箭头，本轮不做回退");
                        }
                    }

                    state.round++;
                    Log.info("===== 第 " + state.round + " 轮开始（" +
                        (mode === "loop" ? "循环刷取" : "自动推关") + "）=====");
                    safeClickMatch("explore-prep", prep);
                    sleepMs(1500);
                    acted = true;
                }
            }

            /* ⑤ 编队界面（探索） */
            if (!acted) {
                var go = Vision.find("buttons/real_tansuo", { threshold: Config.get("threshold") });
                if (go) {
                    safeClickMatch("explore-go", go);
                    Log.info("点击「探索」进入战斗");
                    sleepMs(2000);
                    acted = true;
                }
            }

            /* ⑥ 战斗中（SKIP） */
            if (!acted) {
                var skip = Vision.find("buttons/btn_skip", { threshold: Config.get("threshold") });
                if (skip) {
                    safeClickMatch("skip", skip);
                    Log.info("点击「SKIP」跳过战斗");
                    sleepMs(2000);
                    acted = true;
                }
            }

            /* ⑦ 结算（下一步） */
            if (!acted) {
                var next = Vision.find("buttons/real_next", { threshold: Config.get("threshold") });
                if (next) {
                    safeClickMatch("next", next);
                    Log.info("点击「下一步」");
                    sleepMs(1500);
                    acted = true;
                }
            }

            /* ⑦b 全通结算页（SEARCH RESULTS，按钮样式不同） */
            if (!acted) {
                var next2 = Vision.find("buttons/real_next2", { threshold: Config.get("threshold") });
                if (next2) {
                    safeClickMatch("next2", next2);
                    Log.info("点击「下一步」（通关结算页）");
                    sleepMs(1500);
                    acted = true;
                }
            }

            /* ⑦c 事件页（片刻安宁等，第三种按钮样式） */
            if (!acted) {
                var next3 = Vision.find("buttons/real_next3", { threshold: Config.get("threshold") });
                if (next3) {
                    safeClickMatch("next3", next3);
                    Log.info("点击「下一步」（事件页）");
                    sleepMs(1500);
                    acted = true;
                }
            }

            /* ⑧ 奖励卡片 */
            if (!acted) {
                var card = pickCard();
                if (card) {
                    var cardName = card.name.split("/")[1];
                    markFingerprint();
                    var clicked = safeClickMatch("card:" + cardName, card.match);
                    if (!clicked) {
                        Log.warn("选卡「" + cardName + "」被防重复点击拦下，等待界面自行变化");
                        sleep(1500);
                    } else {
                        Log.info("选卡 P" + card.tier + " -> " + cardName);
                        sleepMs(900);
                    }
                    acted = true;
                }
            }

            /* ⑨ 离开（Boss 后的选人/商店） */
            if (!acted) {
                var leave = Vision.find("buttons/btn_leave", { threshold: Config.get("threshold") });
                if (leave) {
                    safeClickMatch("leave", leave);
                    Log.info("点击「离开」");
                    sleepMs(1200);
                    acted = true;
                }
            }

            /* ⑩ 收尾：长时间无任何匹配 → 自动暂停 */
            if (!acted) {
                // 无匹配容忍时间：推关模式 2 分钟（新关卡战斗长），循环刷取 1 分钟
                var _lostMs = (Config.get("mode") || "push") === "loop" ? 60000 : 120000;
                if ((now() - state.lastNoMatchAt) > _lostMs) {
                    if (throttle("lost-pause", 5000)) {
                        Log.warn("连续 " + Math.round((now() - state.lastNoMatchAt) / 1000) +
                            "s 未识别到任何游戏界面，已自动暂停（可能是切到了桌面）");
                        if (ctx && ctx.onLost) { ctx.onLost(); }
                        state.paused = true;
                    }
                }
                sleep(300);
            } else {
                state.lastNoMatchAt = now();
            }

            } catch (iterErr) {
                // 单轮异常不终止任务：重置截图缓存后继续下一轮
                Log.warn("本轮异常，已跳过继续: " + iterErr);
                try { Vision.releaseScreen(); } catch (e) { }
                sleep(1000);
            }
        }
    } catch (e) {
        if (e === "STOPPED") {
            Log.info("任务被手动停止");
        } else {
            Log.error("运行异常: " + e);
            try {
                var st = (e && e.stack) ? ('' + e.stack) : '';
                if (st) {
                    var ls = st.split(String.fromCharCode(10));
                    for (var si = 0; si < Math.min(ls.length, 8); si++) { Log.error('  at ' + ls[si]); }
                }
            } catch (e3) { }
            var p = Log.snapshot("exception");
            if (p) { Log.error("现场截图: " + p); }
        }
    } finally {
        state.running = false;
    }
}

function pause() { state.paused = true; }
function resume() { state.paused = false; state.lastNoMatchAt = now(); }
function stop() { state.stopped = true; state.paused = false; }
function isPaused() { return state.paused; }
function isRunning() { return state.running; }
function getRound() { return state.round; }

module.exports = {
    id: "mazeExplore",
    name: "迷宫探索",
    run: run,
    pause: pause,
    resume: resume,
    stop: stop,
    isPaused: isPaused,
    isRunning: isRunning,
    getRound: getRound,
    LEVEL_PRIORITY: LEVEL_PRIORITY,
    CARD_TIERS: CARD_TIERS
};
