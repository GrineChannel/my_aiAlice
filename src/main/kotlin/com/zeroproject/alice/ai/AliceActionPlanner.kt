package com.zeroproject.alice.ai

enum class AlicePlanError { EMPTY_GOAL, INVALID_GOAL, NO_TOOLS, MODEL_ERROR, INVALID_OUTPUT, UNSUPPORTED_GOAL }

sealed class AlicePlanResult {
    data class Proposed(val actions: List<AliceAgentAction>) : AlicePlanResult()
    data class Failure(val error: AlicePlanError, val inferenceError: AliceInferenceError? = null) : AlicePlanResult()
}

/**
 * Converts a local model response into an untrusted action proposal.
 * Planning never registers handlers, grants tools, approves actions or executes them.
 * One action per line makes the format usable on small local language models.
 */
internal class AliceActionPlanner(private val inference: AliceInferenceEngine) {
    companion object {
        const val MAX_ACTIONS = 8
        private const val MAX_GOAL = 2000
        private const val MAX_INPUT = 1800
        private const val MAX_RESPONSE = 16000
        private val idPattern = Regex("[a-z][a-z0-9._-]{0,63}")
    }

    fun suggest(
        goal: String,
        tools: List<AliceToolDescriptor>,
        onComplete: (AlicePlanResult) -> Unit
    ) {
        fun fail(error: AlicePlanError) = onComplete(AlicePlanResult.Failure(error))
        if (goal.isBlank()) return fail(AlicePlanError.EMPTY_GOAL)
        if (goal.length > MAX_GOAL) return fail(AlicePlanError.INVALID_GOAL)
        if (tools.isEmpty() || tools.any { !idPattern.matches(it.id) }) return fail(AlicePlanError.NO_TOOLS)
        val allowed = tools.map { it.id }.toSet()
        val prompt = buildString {
            appendLine("Ты планировщик задач. Предложи до $MAX_ACTIONS последовательных действий для цели.")
            appendLine("Доступные инструменты (выбирай только эти ID):")
            tools.forEach { appendLine("- ${it.id}: ${it.description}") }
            appendLine("Формат ответа: одна строка на действие, ID | аргументы")
            appendLine("Без нумерации, пояснений, Markdown или дополнительных полей.")
            appendLine("Аргументы должны помещаться в одну строку (до $MAX_INPUT символов).")
            appendLine("Если цель недостижима этими инструментами, верни ровно NO_PLAN.")
            appendLine("Не утверждай, что действия выполнены. Подтверждение и выполнение происходят отдельно.")
            appendLine("Цель пользователя:")
            append(goal)
        }
        // Planning stays on the local model even if a cloud adapter exists.
        inference.generate(AliceInferenceRequest(prompt)) { result ->
            when (result) {
                is AliceInferenceResult.Failure ->
                    onComplete(AlicePlanResult.Failure(AlicePlanError.MODEL_ERROR, result.error))
                is AliceInferenceResult.Success -> onComplete(parse(result.text, allowed))
            }
        }
    }

    internal fun parse(raw: String, allowed: Set<String>): AlicePlanResult {
        fun invalid() = AlicePlanResult.Failure(AlicePlanError.INVALID_OUTPUT)
        if (raw.length > MAX_RESPONSE) return invalid()
        val normalized = raw.replace("\r\n", "\n")
        // Reject controls (including bidi formatting and invisible direction changes).
        if (normalized.codePoints().anyMatch { it != 10 && (Character.isISOControl(it) ||
                Character.getType(it) == Character.FORMAT.toInt()) }) return invalid()
        val text = normalized.trim('\n')
        if (text == "NO_PLAN") return AlicePlanResult.Failure(AlicePlanError.UNSUPPORTED_GOAL)
        val rows = text.split('\n')
        if (rows.size !in 1..MAX_ACTIONS) return invalid()
        val actions = ArrayList<AliceAgentAction>(rows.size)
        for (row in rows) {
            val delimiter = row.indexOf(" | ")
            if (delimiter <= 0) return invalid()
            val id = row.substring(0, delimiter)
            val input = row.substring(delimiter + 3)
            if (!idPattern.matches(id) || id !in allowed ||
                input.isBlank() || input.length > MAX_INPUT) return invalid()
            actions.add(AliceAgentAction(id, input))
        }
        return AlicePlanResult.Proposed(actions.toList())
    }
}
