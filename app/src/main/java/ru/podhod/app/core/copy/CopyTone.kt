package ru.podhod.app.core.copy

enum class CopyTone(val storageKey: String) {
    FRIENDLY("friendly"),
    SERIOUS("serious"),
    ENCOURAGING("encouraging"),
    FIZRUK("fizruk");

    companion object {
        fun fromStorageKey(value: String?): CopyTone = entries.firstOrNull { it.storageKey == value } ?: FRIENDLY
    }
}

enum class MessageFrequency(val storageKey: String) {
    OFF("off"),
    RARE("rare"),
    USUAL("usual"),
    OFTEN("often");

    companion object {
        fun fromStorageKey(value: String?): MessageFrequency = entries.firstOrNull { it.storageKey == value } ?: USUAL
    }
}

enum class CopyEvent {
    FIRST_LAUNCH, WELCOME, WELCOME_EVENING, RETURN_AFTER_BREAK, WORKOUT_START, SET_RECORDED,
    REST_STARTED, REST_COMPLETE, SET_EDITED, SET_UNDONE, EXERCISE_SKIPPED, EXERCISE_REPLACED,
    WORKOUT_PAUSED, WORKOUT_RESUMED, NEW_RECORD, WORKOUT_COMPLETE, WORKOUT_END_EARLY, NO_HISTORY,
}

object EmotionFrequencyPolicy {
    fun shouldShowWelcome(lastShownDay: Long?, today: java.time.LocalDate, frequency: MessageFrequency): Boolean {
        if (frequency == MessageFrequency.OFF) return false
        val intervalDays = if (frequency == MessageFrequency.RARE) 7L else 1L
        return lastShownDay == null || today.toEpochDay() - lastShownDay >= intervalDays
    }
}

object EmotionMessageCatalog {
    fun message(event: CopyEvent, tone: CopyTone, variantIndex: Int = 0): String {
        val options = options(event, tone)
        return options[Math.floorMod(variantIndex, options.size)]
    }

    fun options(event: CopyEvent, tone: CopyTone): List<String> =
        listOf(messages.getValue(tone).getValue(event)) + (alternates[tone to event] ?: emptyList())

    fun isShown(event: CopyEvent, frequency: MessageFrequency): Boolean = when (frequency) {
        MessageFrequency.OFF -> false
        MessageFrequency.RARE -> event in setOf(
            CopyEvent.FIRST_LAUNCH, CopyEvent.WELCOME, CopyEvent.WELCOME_EVENING,
            CopyEvent.RETURN_AFTER_BREAK, CopyEvent.NEW_RECORD,
            CopyEvent.WORKOUT_COMPLETE, CopyEvent.WORKOUT_END_EARLY, CopyEvent.NO_HISTORY,
        )
        MessageFrequency.USUAL -> event != CopyEvent.SET_RECORDED
        MessageFrequency.OFTEN -> true
    }

    private val messages = mapOf(
        CopyTone.FRIENDLY to mapOf(
            CopyEvent.FIRST_LAUNCH to "Начнём с того, что есть.",
            CopyEvent.WELCOME to "Ты снова здесь.",
            CopyEvent.WELCOME_EVENING to "Ещё немного времени для себя.",
            CopyEvent.RETURN_AFTER_BREAK to "Не нужно ничего наверстывать.",
            CopyEvent.WORKOUT_START to "Всё готово. Хорошей тренировки.",
            CopyEvent.SET_RECORDED to "Есть, записано.",
            CopyEvent.REST_STARTED to "Время отдохнуть.",
            CopyEvent.REST_COMPLETE to "Можно продолжать.",
            CopyEvent.SET_EDITED to "Исправили результат.",
            CopyEvent.SET_UNDONE to "Последняя запись отменена.",
            CopyEvent.EXERCISE_SKIPPED to "Пропустили. Идём дальше.",
            CopyEvent.EXERCISE_REPLACED to "План на сегодня обновлён.",
            CopyEvent.WORKOUT_PAUSED to "Продолжим, когда захочешь.",
            CopyEvent.WORKOUT_RESUMED to "Продолжим с того места.",
            CopyEvent.NEW_RECORD to "Новый личный максимум. Хорошая работа.",
            CopyEvent.WORKOUT_COMPLETE to "На сегодня достаточно. Отдыхай.",
            CopyEvent.WORKOUT_END_EARLY to "Сделанное сохранено. Остальное — в другой раз.",
            CopyEvent.NO_HISTORY to "История начинается с первого подхода.",
        ),
        CopyTone.SERIOUS to mapOf(
            CopyEvent.FIRST_LAUNCH to "Тренировочный журнал готов.",
            CopyEvent.WELCOME to "Следующая тренировка готова.",
            CopyEvent.WELCOME_EVENING to "Вечерняя тренировка готова.",
            CopyEvent.RETURN_AFTER_BREAK to "Можно продолжить с текущих результатов.",
            CopyEvent.WORKOUT_START to "Тренировка начата.",
            CopyEvent.SET_RECORDED to "Подход сохранён.",
            CopyEvent.REST_STARTED to "Отдых начат.",
            CopyEvent.REST_COMPLETE to "Время отдыха истекло.",
            CopyEvent.SET_EDITED to "Подход обновлён.",
            CopyEvent.SET_UNDONE to "Подход отменён.",
            CopyEvent.EXERCISE_SKIPPED to "Упражнение пропущено.",
            CopyEvent.EXERCISE_REPLACED to "Упражнение заменено.",
            CopyEvent.WORKOUT_PAUSED to "Тренировка приостановлена.",
            CopyEvent.WORKOUT_RESUMED to "Тренировка возобновлена.",
            CopyEvent.NEW_RECORD to "Зафиксирован новый максимум.",
            CopyEvent.WORKOUT_COMPLETE to "Тренировка завершена.",
            CopyEvent.WORKOUT_END_EARLY to "Тренировка завершена досрочно.",
            CopyEvent.NO_HISTORY to "Записей пока нет.",
        ),
        CopyTone.ENCOURAGING to mapOf(
            CopyEvent.FIRST_LAUNCH to "Здесь начинается твой прогресс.",
            CopyEvent.WELCOME to "Хороший момент сделать что-то для себя.",
            CopyEvent.WELCOME_EVENING to "День ещё не закончен. Действуй в своём темпе.",
            CopyEvent.RETURN_AFTER_BREAK to "Начать снова — уже хороший шаг.",
            CopyEvent.WORKOUT_START to "Не спеши. Найди свой ритм.",
            CopyEvent.SET_RECORDED to "Ещё один подход позади.",
            CopyEvent.REST_STARTED to "Восстановись перед следующим подходом.",
            CopyEvent.REST_COMPLETE to "Продолжай, когда будешь готов.",
            CopyEvent.SET_EDITED to "Отлично, теперь запись точная.",
            CopyEvent.SET_UNDONE to "Бывает. Продолжай спокойно.",
            CopyEvent.EXERCISE_SKIPPED to "Можно менять план под себя.",
            CopyEvent.EXERCISE_REPLACED to "Хорошо, что подстроился под ситуацию.",
            CopyEvent.WORKOUT_PAUSED to "Отдых тоже часть работы.",
            CopyEvent.WORKOUT_RESUMED to "Ты вернулся, этого достаточно.",
            CopyEvent.NEW_RECORD to "Твои усилия дали результат — новый максимум!",
            CopyEvent.WORKOUT_COMPLETE to "Хорошая работа. Теперь восстановись.",
            CopyEvent.WORKOUT_END_EARLY to "Ты сделал столько, сколько сегодня получилось.",
            CopyEvent.NO_HISTORY to "Первая запись — начало пути.",
        ),
        CopyTone.FIZRUK to mapOf(
            CopyEvent.FIRST_LAUNCH to "О, спортсмен появился. Ну, показывай, что умеешь.",
            CopyEvent.WELCOME to "Явился, атлет? Железки уже скучали.",
            CopyEvent.WELCOME_EVENING to "Вечер, значит. Ну что, спортзал ещё не закрыли?",
            CopyEvent.RETURN_AFTER_BREAK to "Сколько зим. Ладно, старые долги не считаем.",
            CopyEvent.WORKOUT_START to "Штангу нашёл, телефон подготовил. Работаем.",
            CopyEvent.SET_RECORDED to "Есть контакт. Записал, не отвертишься.",
            CopyEvent.REST_STARTED to "Передышка положена. Я добрый сегодня.",
            CopyEvent.REST_COMPLETE to "Перекур окончен. Но без геройства.",
            CopyEvent.SET_EDITED to "Ага, бухгалтерию поправили.",
            CopyEvent.SET_UNDONE to "Не было подхода — не было. Без вопросов.",
            CopyEvent.EXERCISE_SKIPPED to "Этот снаряд сегодня поживёт спокойно.",
            CopyEvent.EXERCISE_REPLACED to "Тактическая перестановка. Уже похоже на план.",
            CopyEvent.WORKOUT_PAUSED to "Антракт. Железо подождёт.",
            CopyEvent.WORKOUT_RESUMED to "Так, вернулись к делу.",
            CopyEvent.NEW_RECORD to "Опа. А вот это уже серьёзный разговор!",
            CopyEvent.WORKOUT_COMPLETE to "Всё, орёл, свободен. Иди нормально поешь.",
            CopyEvent.WORKOUT_END_EARLY to "На сегодня отбой. Ты мне ещё целый нужен.",
            CopyEvent.NO_HISTORY to "Пустовато пока. Ну ничего, порядок наведём.",
        ),
    )

    private val alternates = mapOf(
        (CopyTone.FRIENDLY to CopyEvent.WELCOME) to listOf("Рад, что ты заглянул.", "Твоё время для себя — здесь.", "Снова здесь. Хорошей тренировки."),
        (CopyTone.FRIENDLY to CopyEvent.WORKOUT_START) to listOf("Спокойно начинаем. Всё по плану.", "Удачной тренировки — в твоём темпе.", "Первый шаг сделан. Начинаем."),
        (CopyTone.FRIENDLY to CopyEvent.SET_RECORDED) to listOf("Подход на месте.", "Готово, записал.", "Ещё один подход в журнале."),
        (CopyTone.SERIOUS to CopyEvent.WELCOME) to listOf("Журнал готов к работе.", "Тренировочные записи доступны.", "Можно продолжить по текущему плану."),
        (CopyTone.SERIOUS to CopyEvent.WORKOUT_START) to listOf("Приступайте к тренировке.", "Рабочая сессия начата.", "Можно начинать занятие."),
        (CopyTone.SERIOUS to CopyEvent.SET_RECORDED) to listOf("Результат добавлен в журнал.", "Данные подхода сохранены.", "Запись выполненного подхода готова."),
        (CopyTone.ENCOURAGING to CopyEvent.WELCOME) to listOf("Рад снова видеть тебя в деле.", "Сегодня можно двигаться в своём темпе.", "Хорошо, что нашёл время для себя."),
        (CopyTone.ENCOURAGING to CopyEvent.WORKOUT_START) to listOf("Начни спокойно — дальше найдёшь ритм.", "Каждый подход — отдельный шаг.", "Действуй уверенно и без спешки."),
        (CopyTone.ENCOURAGING to CopyEvent.SET_RECORDED) to listOf("Сохранён ещё один выполненный подход.", "Отлично, этот шаг уже в журнале.", "Ты продвигаешься в своём темпе."),
        (CopyTone.FIZRUK to CopyEvent.WELCOME) to listOf("Ну здравствуй. Записывать будем по-честному.", "Атлет на месте. Начинаем без спешки.", "Явился — уже полдела. Остальное запишем."),
        (CopyTone.FIZRUK to CopyEvent.WORKOUT_START) to listOf("Так, без рывков. Начинаем.", "План простой: делаешь, я записываю.", "Начинаем. Главное — ничего не приписывать."),
        (CopyTone.FIZRUK to CopyEvent.SET_RECORDED) to listOf("Подход в журнале. Спорить не с чем.", "Запись готова. Теперь отдыхай.", "Отлично, цифры на месте."),
    )
}
