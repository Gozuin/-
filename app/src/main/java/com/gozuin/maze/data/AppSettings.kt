package com.gozuin.maze.data

import android.content.Context

data class EnhanceTarget(
    val id: String,
    val label: String,
    val group: String,
    val sub: String?,
    val keywords: List<String>
)

object AppSettings {
    private const val PREFS = "maze_native_settings"
    private const val KEY_SLOT_1 = "enhance_slot_1"
    private const val KEY_SLOT_2 = "enhance_slot_2"
    private const val KEY_SLOT_3 = "enhance_slot_3"
    private const val KEY_MODE = "run_mode"
    private const val KEY_MODULE = "task_module"

    const val MODE_LOOP = "loop"
    const val MODE_PUSH = "push"
    const val MODULE_MAZE = "maze"
    const val MODULE_MAINLINE = "mainline"

    val targets: List<EnhanceTarget> = buildList {
        val equipmentSubs = listOf("物理型", "EN型", "敏捷型")
        val equipmentPrefixes = mapOf("物理型" to "p", "EN型" to "e", "敏捷型" to "a")
        for (sub in equipmentSubs) {
            val prefix = equipmentPrefixes.getValue(sub)
            addAll(
                listOf(
                    EnhanceTarget("equip_${prefix}_sensor", "类型装备>$sub>装备传感器", "类型装备", sub, listOf(sub, "传感器")),
                    EnhanceTarget("equip_${prefix}_driver", "类型装备>$sub>装备驱动器", "类型装备", sub, listOf(sub, "驱动器")),
                    EnhanceTarget("equip_${prefix}_battery", "类型装备>$sub>专用电池", "类型装备", sub, listOf(sub, "电池")),
                    EnhanceTarget("equip_${prefix}_engine", "类型装备>$sub>喷气发动机", "类型装备", sub, listOf(sub, "发动机"))
                )
            )
        }
        addAll(
            listOf(
                EnhanceTarget("mine_gold", "采掘>采掘效率（资金）", "采掘", null, listOf("采掘效率", "资金")),
                EnhanceTarget("mine_train", "采掘>采掘效率（训练报告）", "采掘", null, listOf("采掘效率", "训练报告")),
                EnhanceTarget("mine_tech", "采掘>采掘效率（技术报告）", "采掘", null, listOf("采掘效率", "技术报告"))
            )
        )
        val relicSubs = listOf("物理型", "EN型", "敏捷型")
        val relicPrefixes = mapOf("物理型" to "p", "EN型" to "e", "敏捷型" to "a")
        val relicItems = listOf(
            "HP" to "hp",
            "攻击力" to "atk",
            "防御力" to "def",
            "行动速度" to "spd",
            "暴击率" to "crit"
        )
        for (sub in relicSubs) {
            val prefix = relicPrefixes.getValue(sub)
            for ((label, suffix) in relicItems) {
                add(
                    EnhanceTarget(
                        "relic_${prefix}_$suffix",
                        "圣遗物>$sub>圣遗物【$label】",
                        "圣遗物",
                        sub,
                        listOf("圣遗物", label)
                    )
                )
            }
        }
    }

    fun selectedIds(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return listOf(
            prefs.getString(KEY_SLOT_1, "mine_gold").orEmpty(),
            prefs.getString(KEY_SLOT_2, "mine_train").orEmpty(),
            prefs.getString(KEY_SLOT_3, "mine_tech").orEmpty()
        )
    }

    fun saveSelectedIds(context: Context, ids: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SLOT_1, ids.getOrElse(0) { "" })
            .putString(KEY_SLOT_2, ids.getOrElse(1) { "" })
            .putString(KEY_SLOT_3, ids.getOrElse(2) { "" })
            .apply()
    }

    fun selectedTargets(context: Context): List<EnhanceTarget> =
        selectedIds(context).mapNotNull { id -> targets.firstOrNull { it.id == id } }

    fun mode(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODE, MODE_LOOP) ?: MODE_LOOP

    fun saveMode(context: Context, mode: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, mode)
            .apply()
    }

    fun module(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODULE, MODULE_MAZE) ?: MODULE_MAZE

    fun saveModule(context: Context, module: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODULE, module)
            .apply()
    }
}

