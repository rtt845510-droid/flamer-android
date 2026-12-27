
package com.flamer.app

internal data class GesturePose(val lx: Float, val ly: Float, val rx: Float, val ry: Float)

internal val GESTURE_POSES = mapOf(
    "idle" to GesturePose(.08f,.73f,.92f,.73f),
    "greeting" to GesturePose(.035f,.31f,.91f,.69f),
    "wave" to GesturePose(.045f,.27f,.92f,.72f),
    "listening" to GesturePose(.08f,.65f,.91f,.27f),
    "thinking" to GesturePose(.08f,.79f,.70f,.39f),
    "explaining" to GesturePose(.10f,.70f,.94f,.39f),
    "pointing" to GesturePose(.08f,.76f,.98f,.30f),
    "presenting" to GesturePose(.035f,.48f,.965f,.48f),
    "agree" to GesturePose(.08f,.38f,.92f,.38f),
    "disagree" to GesturePose(.08f,.67f,.92f,.67f),
    "shrug" to GesturePose(.015f,.47f,.985f,.47f),
    "celebrate" to GesturePose(.035f,.20f,.965f,.20f),
    "laugh" to GesturePose(.12f,.48f,.88f,.48f),
    "curious" to GesturePose(.08f,.58f,.91f,.35f),
    "surprised" to GesturePose(.02f,.25f,.98f,.25f),
    "confused" to GesturePose(.07f,.45f,.93f,.59f),
    "unsure" to GesturePose(.10f,.63f,.90f,.44f),
    "comfort" to GesturePose(.16f,.56f,.84f,.56f),
    "encourage" to GesturePose(.08f,.35f,.92f,.35f),
    "apologize" to GesturePose(.25f,.66f,.75f,.66f),
    "thanks" to GesturePose(.25f,.42f,.75f,.42f),
    "love" to GesturePose(.15f,.39f,.85f,.39f),
    "cool" to GesturePose(.08f,.71f,.92f,.71f),
    "warning" to GesturePose(.08f,.34f,.92f,.34f),
    "stop" to GesturePose(.08f,.42f,.92f,.42f),
    "idea" to GesturePose(.08f,.73f,.73f,.22f),
    "focus" to GesturePose(.16f,.73f,.84f,.73f),
    "tired" to GesturePose(.10f,.81f,.90f,.81f),
    "sleepy" to GesturePose(.13f,.83f,.87f,.83f),
    "proud" to GesturePose(.08f,.42f,.92f,.42f),
    "question" to GesturePose(.08f,.72f,.91f,.24f),
    "compare" to GesturePose(.035f,.50f,.965f,.50f),
    "count" to GesturePose(.08f,.42f,.92f,.30f),
    "welcome" to GesturePose(.025f,.44f,.975f,.44f),
    "goodbye" to GesturePose(.045f,.26f,.92f,.70f),
    "analyze" to GesturePose(.10f,.77f,.72f,.37f),
    "success" to GesturePose(.025f,.19f,.975f,.19f),
    "failure" to GesturePose(.13f,.80f,.87f,.80f),
    "urgent" to GesturePose(.035f,.30f,.965f,.30f),
    "secret" to GesturePose(.20f,.52f,.80f,.52f),
    "wink" to GesturePose(.08f,.70f,.92f,.35f),
    "clap" to GesturePose(.38f,.46f,.62f,.46f),
    "reading" to GesturePose(.15f,.68f,.85f,.68f),
    "writing" to GesturePose(.13f,.75f,.87f,.60f),
    "searching" to GesturePose(.08f,.73f,.72f,.34f),
    "brainstorm" to GesturePose(.035f,.39f,.965f,.39f),
    "calm" to GesturePose(.10f,.70f,.90f,.70f),
    "empathy" to GesturePose(.20f,.54f,.80f,.54f),
    "motivate" to GesturePose(.04f,.32f,.96f,.32f),
    "teach" to GesturePose(.08f,.71f,.95f,.40f),
    "celebration" to GesturePose(.02f,.18f,.98f,.18f),
    "thinking_hard" to GesturePose(.09f,.80f,.70f,.31f),
    // Rabbit-inspired pet behaviors, translated into Flamer's own body language.
    "sniff" to GesturePose(.18f,.46f,.80f,.58f),
    "explore" to GesturePose(.025f,.48f,.975f,.68f),
    "alert" to GesturePose(.04f,.18f,.96f,.18f),
    "groom" to GesturePose(.34f,.40f,.66f,.40f),
    "rest" to GesturePose(.22f,.91f,.78f,.91f),
    "binky" to GesturePose(.005f,.08f,.995f,.08f),
    "peek" to GesturePose(.18f,.22f,.92f,.72f),
    "wiggle" to GesturePose(.005f,.34f,.995f,.68f),
    "stretch" to GesturePose(.025f,.12f,.975f,.12f),
    "bounce" to GesturePose(.005f,.06f,.995f,.06f),
    "dance" to GesturePose(.005f,.20f,.995f,.20f),
    "yawn" to GesturePose(.25f,.91f,.75f,.91f),
    "tilt" to GesturePose(.06f,.42f,.94f,.82f),
    "look" to GesturePose(.025f,.54f,.995f,.32f),
    "playful" to GesturePose(.005f,.24f,.995f,.72f),
    "shy" to GesturePose(.30f,.56f,.70f,.56f),
    "happy" to GesturePose(.015f,.13f,.985f,.13f),
    "surprised" to GesturePose(.02f,.18f,.98f,.18f),
    "laugh" to GesturePose(.10f,.42f,.90f,.42f),
    "wink" to GesturePose(.08f,.70f,.92f,.35f)
)

private val GESTURE_RULES = listOf(
    "sad" to listOf("грустно", "печально", "расстроен", "расстроена", "мне одиноко", "тяжело на душе"),
    "excited" to listOf("не могу дождаться", "в восторге", "обалдеть", "вау!", "это невероятно"),
    "happy" to listOf("мне приятно", "рад это слышать", "рада это слышать", "отличное настроение"),
    "wink" to listOf("хитро", "между прочим", "ну ты понял", "😉"),
    "apologize" to listOf("извини", "прошу прощения", "моя ошибка", "сожалею"),
    "thanks" to listOf("спасибо", "благодар", "ценю это"),
    "love" to listOf("люблю", "обнимаю", "❤️", "❤"),
    "comfort" to listOf("держись", "я рядом", "не один", "не одна", "мне жаль", "сочувств"),
    "encourage" to listOf("у тебя получится", "верю в тебя", "ты справишься", "не сдавайся"),
    "warning" to listOf("осторожно", "предупреж", "риск", "опасно", "важно помнить"),
    "stop" to listOf("остановись", "не делай", "не стоит", "не отправляй"),
    "urgent" to listOf("срочно", "немедленно", "прямо сейчас", "экстренно"),
    "success" to listOf("готово", "успешно", "получилось", "всё работает", "запущено"),
    "failure" to listOf("не получилось", "ошибка", "не удалось", "сломал", "сбой"),
    "celebrate" to listOf("поздравляю", "ура", "победа", "круто получилось"),
    "laugh" to listOf("ахаха", "хаха", "😂", "🤣", "смешно", "шутка"),
    "surprised" to listOf("ого", "ничего себе", "неожиданно", "удивительно", "вот это да"),
    "curious" to listOf("интересно", "любопытно", "а что если", "расскажи подробнее"),
    "confused" to listOf("не понял", "непонятно", "запутан", "странно звучит"),
    "unsure" to listOf("возможно", "не уверен", "не уверена", "вероятно", "похоже"),
    "disagree" to listOf("не согласен", "неправильно", "это не так", "однако"),
    "agree" to listOf("согласен", "именно", "совершенно верно", "ты прав", "ты права"),
    "idea" to listOf("идея", "предлагаю", "можно сделать", "есть вариант", "придумал"),
    "question" to listOf("?", "почему", "зачем", "как думаешь"),
    "compare" to listOf("сравним", "сравнение", "в отличие", "с одной стороны"),
    "count" to listOf("первое", "второе", "третье", "во-первых", "во-вторых", "шаг 1", "1."),
    "pointing" to listOf("вот здесь", "обрати внимание", "смотри", "главное"),
    "presenting" to listOf("например", "вот вариант", "представь", "покажу"),
    "teach" to listOf("объясню", "разберём", "разберем", "это означает", "проще говоря"),
    "analyze" to listOf("анализ", "разберём по", "разберем по", "причина", "данные показывают"),
    "searching" to listOf("поищу", "ищу", "найду", "проверю источники"),
    "reading" to listOf("прочитал", "из документа", "в тексте сказано", "цитата"),
    "writing" to listOf("написал", "черновик", "вот текст", "вариант сообщения"),
    "motivate" to listOf("план действий", "начни с", "следующий шаг", "действуй"),
    "proud" to listOf("горжусь", "отличная работа", "сильный результат"),
    "secret" to listOf("между нами", "по секрету", "не рассказывай"),
    "goodbye" to listOf("пока", "до встречи", "увидимся", "спокойной ночи"),
    "welcome" to listOf("добро пожаловать", "привет", "здравствуй", "рад тебя видеть"),
    "calm" to listOf("спокойно", "без паники", "не торопись", "по порядку"),
    "happy" to listOf("рад", "рада", "приятно", "классно", "здорово"),
    "excited" to listOf("восторг", "невероятно", "обалдеть", "вау"),
    "surprised" to listOf("ого", "ничего себе", "неожиданно", "вот это да"),
    "laugh" to listOf("ахаха", "хаха", "смешно", "😂", "🤣"),
    "wink" to listOf("😉", "хитро", "между прочим"),
    "shy" to listOf("неловко", "смущён", "смущен", "стесняюсь"),
    "playful" to listOf("поиграем", "шалость", "подшутить", "игриво")
)

internal fun gestureForText(raw: String): String {
    val text = raw.lowercase()
    return GESTURE_RULES.firstOrNull { (_, keys) -> keys.any { text.contains(it) } }?.first
        ?: when {
            text.length > 700 -> "explaining"
            text.length > 260 -> "presenting"
            text.length > 90 -> "teach"
            else -> "calm"
        }
}


internal fun gestureSequenceForText(raw: String): List<String> {
    val text = raw.lowercase()
    val matches = GESTURE_RULES
        .filter { (_, keys) -> keys.any { text.contains(it) } }
        .map { it.first }
        .distinct()
    val fallback = when {
        text.length > 700 -> listOf("explaining", "teach", "presenting", "count", "focus")
        text.length > 260 -> listOf("presenting", "explaining", "idea", "pointing")
        text.length > 90 -> listOf("teach", "explaining", "question")
        text.contains("?") -> listOf("curious", "question", "listening")
        else -> listOf("calm", "wave", "curious")
    }
    return (matches + fallback).distinct().take(7)
}
