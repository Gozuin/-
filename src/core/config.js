/**
 * config.js — 配置持久化 + 强化项目清单
 */
"use strict";

var STORE_NAME = "maze_explorer_cfg";

/* ============ 强化项目清单 ============
 * 说明：图标不同但名称相同的项目（如圣遗物），
 * 通过 group(大分类) + sub(子分类) 唯一确定。
 * match 为关键词数组，OCR 文本需同时包含全部关键词才算命中，
 * 以规避游戏内命名不一致（如「装备驱动器」vs「装备：驱动器」）。
 */
var ENHANCE_CATALOG = [
    {
        group: "类型装备",
        subs: [
            {
                sub: "物理型", items: [
                    { id: "equip_p_sensor", label: "装备传感器", match: ["物理型", "传感器"] },
                    { id: "equip_p_driver", label: "装备驱动器", match: ["物理型", "驱动器"] },
                    { id: "equip_p_battery", label: "专用电池", match: ["物理型", "电池"] },
                    { id: "equip_p_engine", label: "喷气发动机", match: ["物理型", "发动机"] }
                ]
            },
            {
                sub: "EN型", items: [
                    { id: "equip_e_sensor", label: "装备传感器", match: ["EN型", "传感器"] },
                    { id: "equip_e_driver", label: "装备驱动器", match: ["EN型", "驱动器"] },
                    { id: "equip_e_battery", label: "专用电池", match: ["EN型", "电池"] },
                    { id: "equip_e_engine", label: "喷气发动机", match: ["EN型", "发动机"] }
                ]
            },
            {
                sub: "敏捷型", items: [
                    { id: "equip_a_sensor", label: "装备传感器", match: ["敏捷型", "传感器"] },
                    { id: "equip_a_driver", label: "装备驱动器", match: ["敏捷型", "驱动器"] },
                    { id: "equip_a_battery", label: "专用电池", match: ["敏捷型", "电池"] },
                    { id: "equip_a_engine", label: "喷气发动机", match: ["敏捷型", "发动机"] }
                ]
            }
        ]
    },
    {
        group: "采掘",
        subs: [
            {
                sub: null, items: [
                    { id: "mine_gold", label: "采掘效率（资金）", match: ["采掘效率", "资金"] },
                    { id: "mine_train", label: "采掘效率（训练报告）", match: ["采掘效率", "训练报告"] },
                    { id: "mine_tech", label: "采掘效率（技术报告）", match: ["采掘效率", "技术报告"] }
                ]
            }
        ]
    },
    {
        group: "圣遗物",
        subs: [
            {
                sub: "物理型", items: [
                    { id: "relic_p_hp", label: "圣遗物【HP】", match: ["圣遗物", "HP"] },
                    { id: "relic_p_atk", label: "圣遗物【攻击力】", match: ["圣遗物", "攻击力"] },
                    { id: "relic_p_def", label: "圣遗物【防御力】", match: ["圣遗物", "防御力"] },
                    { id: "relic_p_spd", label: "圣遗物【行动速度】", match: ["圣遗物", "行动速度"] },
                    { id: "relic_p_crit", label: "圣遗物【暴击率】", match: ["圣遗物", "暴击率"] }
                ]
            },
            {
                sub: "EN型", items: [
                    { id: "relic_e_hp", label: "圣遗物【HP】", match: ["圣遗物", "HP"] },
                    { id: "relic_e_atk", label: "圣遗物【攻击力】", match: ["圣遗物", "攻击力"] },
                    { id: "relic_e_def", label: "圣遗物【防御力】", match: ["圣遗物", "防御力"] },
                    { id: "relic_e_spd", label: "圣遗物【行动速度】", match: ["圣遗物", "行动速度"] },
                    { id: "relic_e_crit", label: "圣遗物【暴击率】", match: ["圣遗物", "暴击率"] }
                ]
            },
            {
                sub: "敏捷型", items: [
                    { id: "relic_a_hp", label: "圣遗物【HP】", match: ["圣遗物", "HP"] },
                    { id: "relic_a_atk", label: "圣遗物【攻击力】", match: ["圣遗物", "攻击力"] },
                    { id: "relic_a_def", label: "圣遗物【防御力】", match: ["圣遗物", "防御力"] },
                    { id: "relic_a_spd", label: "圣遗物【行动速度】", match: ["圣遗物", "行动速度"] },
                    { id: "relic_a_crit", label: "圣遗物【暴击率】", match: ["圣遗物", "暴击率"] }
                ]
            }
        ]
    }
];

var DEFAULTS = {
    // 强化目标：三个槽位，存 item id，空串表示不选
    enhanceSlots: ["mine_gold", "mine_train", "mine_tech"],
    // 打几遍：0 = 无限
    rounds: 1,
    // 是否显示悬浮窗
    useFloaty: true,
    // 每步操作后延迟（ms）
    stepDelay: 600,
    // 找图等待上限（ms）
    waitTimeout: 6000,
    // 模板匹配阈值
    threshold: 0.90,
    // 持续找不到任何界面时的自动暂停阈值（ms）
    lostTimeout: 120000,
    mode: "push",
    // 已完成的轮数
    doneRounds: 0
};

var _cache = null;

function load() {
    if (_cache) { return _cache; }
    var s = storages.create(STORE_NAME);
    var cfg = {};
    for (var k in DEFAULTS) {
        if (!DEFAULTS.hasOwnProperty(k)) { continue; }
        var v = s.get(k, DEFAULTS[k]);
        cfg[k] = v;
    }
    _cache = cfg;
    return cfg;
}

function save(cfg) {
    var s = storages.create(STORE_NAME);
    for (var k in cfg) {
        if (!cfg.hasOwnProperty(k)) { continue; }
        s.put(k, cfg[k]);
    }
    _cache = cfg;
}

function get(key) {
    return load()[key];
}

function set(key, value) {
    var cfg = load();
    cfg[key] = value;
    save(cfg);
}

/** 按 id 找到项目定义，返回 {group, sub, item} */
function findItem(id) {
    if (!id) { return null; }
    for (var i = 0; i < ENHANCE_CATALOG.length; i++) {
        var g = ENHANCE_CATALOG[i];
        for (var j = 0; j < g.subs.length; j++) {
            var sub = g.subs[j];
            for (var k = 0; k < sub.items.length; k++) {
                if (sub.items[k].id === id) {
                    return { group: g.group, sub: sub.sub, item: sub.items[k] };
                }
            }
        }
    }
    return null;
}

/** 展平所有项目，供下拉框使用 */
function flatItems() {
    var out = [];
    for (var i = 0; i < ENHANCE_CATALOG.length; i++) {
        var g = ENHANCE_CATALOG[i];
        for (var j = 0; j < g.subs.length; j++) {
            var sub = g.subs[j];
            for (var k = 0; k < sub.items.length; k++) {
                var it = sub.items[k];
                out.push({
                    id: it.id,
                    label: g.group + (sub.sub ? (" > " + sub.sub) : "") + " > " + it.label,
                    group: g.group,
                    sub: sub.sub,
                    item: it
                });
            }
        }
    }
    return out;
}

module.exports = {
    DEFAULTS: DEFAULTS,
    ENHANCE_CATALOG: ENHANCE_CATALOG,
    load: load,
    save: save,
    get: get,
    set: set,
    findItem: findItem,
    flatItems: flatItems
};
