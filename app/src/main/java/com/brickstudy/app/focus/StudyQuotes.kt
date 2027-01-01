package com.brickstudy.app.focus

import com.brickstudy.app.data.Prefs
import java.util.Calendar
import kotlin.random.Random

/**
 * 高质量自习鼓励文案库：
 * - 按专注进度（开场 / 深度专注 / 过半坚持 / 冲刺收尾 / 休息调整 / 完成总结）与时段感知分组；
 * - 配合 Prefs 持久化历史记录，保证每次进入自习室、每次轮换都绝不重复单调。
 */
data class StudyQuote(
    val id: String,
    val text: String,
    val author: String = "",
)

enum class QuoteContext {
    OPENING,
    DEEP_FOCUS,
    HALFWAY,
    FINAL_SPRINT,
    REST,
    FINISHED,
}

object StudyQuotes {

    private val opening = listOf(
        StudyQuote("op_01", "把手机反扣的那一刻，世界就只剩下纸、笔和你自己的思路。"),
        StudyQuote("op_02", "不必一口气想完整个章节，先推开眼前这一页的第一行。"),
        StudyQuote("op_03", "专注不是咬牙硬撑，而是允许大脑只处理眼前这一件事。"),
        StudyQuote("op_04", "万物皆有裂隙，耐心落笔的地方，就是思路透光的地方。"),
        StudyQuote("op_05", "起笔之前的犹豫最耗神，写下第一个已知条件，阻力就消了一半。"),
        StudyQuote("op_06", "真正的效率，从拒绝同时做两件事开始。"),
        StudyQuote("op_07", "把呼吸放慢半拍，让浮躁沉下去，让理解浮上来。"),
        StudyQuote("op_08", "凡事最难在开头，一旦进入节奏，时间会站到你这边。"),
        StudyQuote("op_09", "别急着追求完美，先稳稳进入状态，手感会在笔尖慢慢热起来。"),
        StudyQuote("op_10", "学问之进，全在静定。心定下来，难题的轮廓才会清晰。"),
        StudyQuote("op_11", "此刻没有未读消息，没有别人的进度，只有你和你的目标。"),
        StudyQuote("op_12", "给注意力划出一块自留地，接下来这段时间，只属于你的成长。"),
        StudyQuote("op_13", "千里之行，始于足下；千题之解，始于审清这一行的条件。", "化用《老子》"),
        StudyQuote("op_14", "把喧嚣留在门外，在安静里把基础再夯实一寸。"),
    )

    private val deepFocus = listOf(
        StudyQuote("df_01", "慢一点没关系，把一个卡住的逻辑彻底想透，胜过囫囵刷完十道题。"),
        StudyQuote("df_02", "所有后来脱口而出的直觉，都是此刻在草稿纸上反复推演的结果。"),
        StudyQuote("df_03", "看不懂的地方不是在为难你，它在准确标出你即将变强的位置。"),
        StudyQuote("df_04", "耐得住单调的重复，才配得上关键时刻的游刃有余。"),
        StudyQuote("df_05", "把「好像会了」拆解成「每一步都能讲清楚」，差距就是这样拉开的。"),
        StudyQuote("df_06", "读书如掘井，与其浅挖十处，不如深凿一泉。"),
        StudyQuote("df_07", "当你全神贯注时，难题会一点点卸下伪装，露出朴素的结构。"),
        StudyQuote("df_08", "不积跬步，无以至千里；不积小流，无以成江海。", "荀子"),
        StudyQuote("df_09", "博观而约取，厚积而薄发。", "苏轼"),
        StudyQuote("df_10", "你现在多想透的每一个细节，都会在考场上变成最笃定的底气。"),
        StudyQuote("df_11", "别怕草稿纸写乱，思路往往就是在涂改与重算里长出清晰的骨架。"),
        StudyQuote("df_12", "所谓天赋，常常只是比别人多沉下心来思考了二十分钟。"),
        StudyQuote("df_13", "把每一个容易跳步的地方写完整，低级错误自然无处藏身。"),
        StudyQuote("df_14", "真正的聪明，是在无人催促时依然愿意死磕一个微小漏洞。"),
        StudyQuote("df_15", "智者不惑，因为他们把模糊的直觉落成了清晰的步骤。"),
        StudyQuote("df_16", "如果你无法用简单的话讲明白它，说明你还可以再理解深一点。", "理查德·费曼"),
        StudyQuote("df_17", "少看表，多看题；当你忘记时间的时候，收获往往最大。"),
        StudyQuote("df_18", "静水流深，沉住气把这一整块硬骨头啃下来。"),
    )

    private val halfway = listOf(
        StudyQuote("hw_01", "已经走过一半了，最容易分心的波谷就在眼前，稳住别松手。"),
        StudyQuote("hw_02", "想看手机的冲动通常只持续三十秒，再多算两步，它就会自己退潮。"),
        StudyQuote("hw_03", "前半段靠热情，后半段靠定力；真正拉开距离的，往往是现在这一段。"),
        StudyQuote("hw_04", "感觉有点累，说明大脑正在建立新的神经连接——你在真正地长本事。"),
        StudyQuote("hw_05", "行百里者半九十。越是中后程，越值得把字迹和思路守住。", "《战国策》"),
        StudyQuote("hw_06", "坐直一点，深吸一口气，把注意力重新拉回笔尖所指的这一行。"),
        StudyQuote("hw_07", "不要用「待会儿再补」哄骗自己，此刻解决它，待会儿就能彻底轻松。"),
        StudyQuote("hw_08", "坚持不是情绪高涨时的宣言，而是有点疲惫时依然选择继续写下去。"),
        StudyQuote("hw_09", "别让几分钟的浮躁，打断了前面好不容易攒起来的心流。"),
        StudyQuote("hw_10", "困顿之时，不妨把大问题切成两半，先拿下眼前这一小步。"),
        StudyQuote("hw_11", "我们反复做的事造就了我们。优秀不是一次行为，而是一种习惯。", "威尔·杜兰特"),
        StudyQuote("hw_12", "时间正在把你此刻的耐心，一点一点折算成未来的从容。"),
        StudyQuote("hw_13", "古之立大事者，不惟有超世之才，亦必有坚忍不拔之志。", "苏轼"),
        StudyQuote("hw_14", "再坚持一会，等你抬头看进度条时，会感谢此刻没有放弃的自己。"),
    )

    private val finalSprint = listOf(
        StudyQuote("fs_01", "最后一段路了，收好尾、验好算，让这一场专注画上干净的句号。"),
        StudyQuote("fs_02", "越靠近终点越别浮躁，把正在做的这道题踏实写完再抬头。"),
        StudyQuote("fs_03", "临门一脚最见功夫：检查符号、单位与边界条件，不留遗憾。"),
        StudyQuote("fs_04", "还差最后几分钟，稳稳落地，顺手把刚想通的要点记下来。"),
        StudyQuote("fs_05", "马上就到休息时间了，把最后一点余温留给眼前这一步推理。"),
        StudyQuote("fs_06", "善始者实繁，克终者盖寡。把最后几分钟也做到无可挑剔。", "魏徵"),
        StudyQuote("fs_07", "不要在最后两分钟提前散场，完整的闭环会给大脑最好的正反馈。"),
        StudyQuote("fs_08", "顺手复盘一下刚才最卡壳的地方，这几分钟的价值往往翻倍。"),
        StudyQuote("fs_09", "胜利常常属于最后五分钟里依然头脑清醒的人。"),
        StudyQuote("fs_10", "收尾阶段，慢就是快；清清楚楚结束，比草草翻页更有力量。"),
    )

    private val rest = listOf(
        StudyQuote("rs_01", "目光离开桌面，看看窗外远处的线条，让睫状肌彻底放松一下。"),
        StudyQuote("rs_02", "起身走几步、喝口温水，松开耸起的肩膀，大脑会在留白里整理记忆。"),
        StudyQuote("rs_03", "高质量的休息不是刷短视频，而是让注意力真正歇一口气。"),
        StudyQuote("rs_04", "张弛有度才能走得远，趁这几分钟把刚才的思路在脑中自然沉淀。"),
        StudyQuote("rs_05", "闭眼深呼吸三次，把疲惫呼出去，下一轮依然保持敏锐。"),
        StudyQuote("rs_06", "短暂的停顿不是中断，是为了下一段更稳、更久的投入。"),
        StudyQuote("rs_07", "活动一下手腕和颈椎，身体舒展了，思路才会跟着流畅起来。"),
        StudyQuote("rs_08", "别趁休息去翻让人焦虑的消息，把安静感保留到下一轮。"),
        StudyQuote("rs_09", "松开紧握的笔，给自己几分钟无所事事的清爽。"),
        StudyQuote("rs_10", "休息也是学习节奏的一部分，安心歇好，再利落出发。"),
    )

    private val morning = listOf(
        StudyQuote("tm_01", "清晨的头脑最澄澈，把今天最需要思考的硬任务趁现在啃掉。"),
        StudyQuote("tm_02", "天色尚早，安静得刚刚好，用一场扎实的专注开启这一天。"),
        StudyQuote("tm_03", "一日之计在于晨，先把最关键的一块砖稳稳砌上。"),
        StudyQuote("tm_04", "晨光未燥，思路正清，趁着精神饱满去攻克昨天没想透的题。"),
        StudyQuote("tm_05", "当大多数人还在赖床刷手机，你已经悄悄赢下了今天的第一程。"),
    )

    private val afternoon = listOf(
        StudyQuote("ta_01", "午后容易犯困，动笔比干看更提神，边写边算把节奏带起来。"),
        StudyQuote("ta_02", "下午的光线最适合静静推进，不急不躁，一题一题见真章。"),
        StudyQuote("ta_03", "穿过午后的倦意，后面就是一天里最踏实的黄金时段。"),
        StudyQuote("ta_04", "若觉眼皮发沉，不妨把重点读出声或在草稿纸上重新推导一遍。"),
        StudyQuote("ta_05", "把下午这段容易被浪费的时间守住，今天的收获就稳了一大半。"),
    )

    private val lateNight = listOf(
        StudyQuote("tn_01", "夜深人静，世界替你按下了静音键；稳稳收好这一轮，早点休息。"),
        StudyQuote("tn_02", "台灯下的这一方微光，记着你所有的认真与克制。"),
        StudyQuote("tn_03", "深夜不求贪多，把眼前这一处疑难彻底弄明白，便是最好的句点。"),
        StudyQuote("tn_04", "夜色温柔，别和焦虑较劲，专注当下这几十分钟，然后安心好眠。"),
        StudyQuote("tn_05", "在安静的夜里把白天的错题沉淀下来，明天醒来你会更笃定。"),
    )

    private val finished = listOf(
        StudyQuote("fn_01", "又扎实攒下了一段不被打扰的好时光，别忘了把刚悟出的要点收进错题本。"),
        StudyQuote("fn_02", "克制住分心的每一分钟，都在悄悄拉高你的上限。辛苦了，歇一歇吧。"),
        StudyQuote("fn_03", "专注完成。不需要宏大的掌声，你自己知道刚才有多认真。"),
        StudyQuote("fn_04", "一块砖接着一块砖，高墙就是在这样安静的一轮又一轮里砌起来的。"),
        StudyQuote("fn_05", "这段时间没有被碎片信息偷走，它完完整整地变成了你的积累。"),
        StudyQuote("fn_06", "收笔、喝水、远眺一会儿。你刚才守住了自己的节奏，做得很棒。"),
        StudyQuote("fn_07", "每一次按时完成自习，都是对「我说到做到」的一次有力证明。"),
        StudyQuote("fn_08", "日拱一卒，功不唐捐。今天又比昨天稳了一步。"),
        StudyQuote("fn_09", "这一轮干净利落地拿下了。顺手把错题复盘一下，让记忆再牢一层。"),
        StudyQuote("fn_10", "真正的自律不是苦行，而是享受这种掌控自己时间的踏实感。"),
    )

    private fun timeBucket(nowMs: Long): List<StudyQuote> {
        val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..8 -> morning
            in 13..16 -> afternoon
            in 22..23, in 0..2 -> lateNight
            else -> emptyList()
        }
    }

    /** 根据当前自习进度自动推断最契合的文案语境 */
    fun contextFor(isBreakOrPaused: Boolean, progress: Float): QuoteContext = when {
        isBreakOrPaused -> QuoteContext.REST
        progress < 0.22f -> QuoteContext.OPENING
        progress < 0.55f -> QuoteContext.DEEP_FOCUS
        progress < 0.85f -> QuoteContext.HALFWAY
        else -> QuoteContext.FINAL_SPRINT
    }

    /**
     * 抽取一条高质量、且与历史/本场已展示不重复的鼓励文案。
     */
    fun next(
        prefs: Prefs,
        context: QuoteContext,
        sessionUsedIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
    ): StudyQuote {
        val primary = when (context) {
            QuoteContext.OPENING -> opening + timeBucket(nowMs)
            QuoteContext.DEEP_FOCUS -> deepFocus + timeBucket(nowMs)
            QuoteContext.HALFWAY -> halfway
            QuoteContext.FINAL_SPRINT -> finalSprint
            QuoteContext.REST -> rest
            QuoteContext.FINISHED -> finished
        }
        val fallbackPool = when (context) {
            QuoteContext.REST -> rest
            QuoteContext.FINISHED -> finished
            else -> opening + deepFocus + halfway + finalSprint + timeBucket(nowMs)
        }

        val recent = prefs.recentQuoteIds
        val blocked = recent.toSet() + sessionUsedIds

        // 优先从当前语境里挑完全没出现过的
        val freshPrimary = primary.filter { it.id !in blocked }
        val chosen = when {
            freshPrimary.isNotEmpty() -> freshPrimary[Random.nextInt(freshPrimary.size)]
            else -> {
                // 当前语境用完后，从兼容大池里挑没出现过的
                val freshFallback = fallbackPool.filter { it.id !in blocked }
                if (freshFallback.isNotEmpty()) {
                    freshFallback[Random.nextInt(freshFallback.size)]
                } else {
                    // 全部轮换过一轮后，仅避开最近 12 条与本场已展示的，开启新一轮洗牌
                    val softBlocked = recent.takeLast(12).toSet() + sessionUsedIds
                    val softPrimary = primary.filter { it.id !in softBlocked }
                    val softFallback = fallbackPool.filter { it.id !in softBlocked }
                    when {
                        softPrimary.isNotEmpty() -> softPrimary[Random.nextInt(softPrimary.size)]
                        softFallback.isNotEmpty() -> softFallback[Random.nextInt(softFallback.size)]
                        else -> primary[Random.nextInt(primary.size)]
                    }
                }
            }
        }

        prefs.recentQuoteIds = (recent.filter { it != chosen.id } + chosen.id).takeLast(55)
        return chosen
    }
}
