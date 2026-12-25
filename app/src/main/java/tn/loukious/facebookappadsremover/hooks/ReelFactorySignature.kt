package tn.loukious.facebookappadsremover.hooks

/**
 * Stable *shape* of Facebook's reel button factory, not its obfuscated name.
 *
 * 578 had 19 parameters; 580 added a trailing boolean. 587 inserted a second
 * primary-text wrapper before the two labels. Clear that optional secondary
 * text so a copied native Like/count handler cannot survive in Download;
 * preserve trailing flags from the real native button used as the template.
 */
internal object ReelFactorySignature {
    private const val SESSION = "com.facebook.auth.usersession.FbUserSession"
    private const val FUNCTION1 = "kotlin.jvm.functions.Function1"

    data class Layout internal constructor(private val extraPrimary: Int) {
        /** Map a known 578 slot around the additional 587 secondary text. */
        fun argumentIndex(knownSlot: Int): Int =
            knownSlot + if (knownSlot >= 3) extraPrimary else 0

        fun copyTemplate(template: Array<Any?>): Array<Any?> =
            template.copyOf().also { args ->
                // 587's extra C03AU is optional and null-guarded by the native
                // button wrapper. Its native value may contain Like/count
                // text and callbacks; our button needs no secondary count.
                if (extraPrimary == 1) args[3] = null
            }
    }

    fun accepts(types: List<String>): Boolean = layout(types) != null

    fun layout(types: List<String>): Layout? {
        if (types.firstOrNull() != SESSION) return null
        return (0..1).firstNotNullOfOrNull { extra ->
            val layout = Layout(extra)
            fun slot(index: Int): String? = types.getOrNull(layout.argumentIndex(index))
            if (types.size < 19 + extra ||
                (extra == 1 && types[2] != types[3]) ||
                slot(3) != slot(4) ||
                slot(6) != "java.lang.Boolean" || slot(7) != "java.lang.Boolean" ||
                // Facebook declares the test-id slot as Object (String values
                // are accepted); the following caption/metadata slots are String.
                slot(8) !in setOf("java.lang.Object", "java.lang.String") ||
                (9..10).any { slot(it) != "java.lang.String" } ||
                (11..14).any { slot(it) != FUNCTION1 } ||
                slot(15) != "int" ||
                types.drop(layout.argumentIndex(16)).any { it != "boolean" }
            ) null else layout
        }
    }
}

/**
 * Layout factory suy luận cho Facebook 590+ (v1.1.4).
 *
 * Chẩn đoán v1.1.3: cả 10 candidate neo mạnh đều bị loại "no
 * factory-shaped call" — mẫu cứng 578/587 (FbUserSession đầu, đúng 4
 * Function1 ở slot 11-14, >=19 param) không còn khớp. Thay vì đoán mẫu
 * mới, suy luận từng slot từ chính chữ ký factory + liên kết wrapper icon:
 * slot icon là param có type bằng superclass của wrapper ctor tìm thấy
 * trong cùng candidate; slot nhãn là param có ctor(String, Function1);
 * test-id/caption là String/Object sau icon; Function1 trực tiếp, int và
 * boolean đuôi nhận diện theo type. Chỉ dùng khi đủ bằng chứng (xem
 * [infer]); candidate không đủ thì loại kèm log, không hook mù.
 */
internal data class ReelFactoryLayout(
    val wrapperSlots: List<Int>,
    val iconSlot: Int,
    val boolSlots: List<Int>,
    val testIdSlot: Int,
    val captionSlot: Int,
    val nullSlot: Int,
    val functionSlots: List<Int>,
    val intSlot: Int,
    val trailingBoolSlots: List<Int>,
) {
    fun encode(): String = listOf(
        wrapperSlots.joinToString(","),
        iconSlot.toString(),
        boolSlots.joinToString(","),
        testIdSlot.toString(),
        captionSlot.toString(),
        nullSlot.toString(),
        functionSlots.joinToString(","),
        intSlot.toString(),
        trailingBoolSlots.joinToString(","),
    ).joinToString(";")

    companion object {
        fun decode(raw: String): ReelFactoryLayout? {
            val parts = raw.split(';')
            if (parts.size != 9) return null
            fun ints(s: String): List<Int>? =
                if (s.isBlank()) emptyList()
                else s.split(',').map { it.toIntOrNull() ?: return null }
            return ReelFactoryLayout(
                wrapperSlots = ints(parts[0]) ?: return null,
                iconSlot = parts[1].toIntOrNull() ?: return null,
                boolSlots = ints(parts[2]) ?: return null,
                testIdSlot = parts[3].toIntOrNull() ?: return null,
                captionSlot = parts[4].toIntOrNull() ?: return null,
                nullSlot = parts[5].toIntOrNull() ?: return null,
                functionSlots = ints(parts[6]) ?: return null,
                intSlot = parts[7].toIntOrNull() ?: return null,
                trailingBoolSlots = ints(parts[8]) ?: return null,
            )
        }

        /**
         * [wrapperTypeNames]: type có ctor(String, Function1) — caller xác
         * minh bằng reflection/DexKit, hàm này chỉ suy luận vị trí slot.
         */
        fun infer(
            types: List<String>,
            iconBaseType: String,
            wrapperTypeNames: Set<String>,
        ): ReelFactoryLayout? {
            if (types.size < 12) return null
            val iconSlot = types.indexOf(iconBaseType)
            if (iconSlot < 0) return null
            // v1.1.5: chỉ wrapper TRƯỚC icon mới là nhãn nút (primary +
            // cặp label). Facebook 590 có 4 wrapper (2,3 primary, 4,5
            // label) trước icon ở slot 6; bản v1.1.4 lấy take(3) nên bỏ
            // sót label cuối, tap handler rơi vào text phụ và nút hiện
            // nhưng ấn không phản hồi.
            val wrapperSlots = types.indices.filter {
                it < iconSlot && types[it] in wrapperTypeNames
            }
            if (wrapperSlots.size < 2) return null
            val functionSlots = types.indices.filter {
                types[it] == "kotlin.jvm.functions.Function1"
            }
            if (functionSlots.size !in 2..6) return null
            val boolSlots = types.indices.filter {
                it > iconSlot && types[it] == "java.lang.Boolean"
            }.take(2)
            if (boolSlots.isEmpty()) return null
            val afterIcon = (iconSlot + 1 until types.size).toList()
            val testIdSlot = afterIcon.firstOrNull {
                types[it] == "java.lang.Object" || types[it] == "java.lang.String"
            } ?: return null
            val stringSlots = afterIcon.filter {
                it > testIdSlot && types[it] == "java.lang.String"
            }
            val intSlot = types.indices.firstOrNull {
                it > iconSlot && types[it] == "int"
            } ?: return null
            return ReelFactoryLayout(
                wrapperSlots = wrapperSlots.take(4),
                iconSlot = iconSlot,
                boolSlots = boolSlots,
                testIdSlot = testIdSlot,
                captionSlot = stringSlots.getOrNull(0) ?: -1,
                nullSlot = stringSlots.getOrNull(1) ?: -1,
                functionSlots = functionSlots,
                intSlot = intSlot,
                trailingBoolSlots = types.indices.filter {
                    it > intSlot && types[it] == "boolean"
                },
            )
        }
    }
}
