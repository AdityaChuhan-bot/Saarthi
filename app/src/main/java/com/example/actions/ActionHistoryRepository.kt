package com.example.actions

import com.example.data.local.ActionHistoryDao
import com.example.data.local.ActionHistoryEntity
import kotlinx.coroutines.flow.Flow

class ActionHistoryRepository(
    private val dao: ActionHistoryDao
) {
    val history: Flow<List<ActionHistoryEntity>> = dao.observeHistory(100)

    suspend fun record(
        request: ActionRequest,
        definition: ActionDefinition,
        status: String,
        resultMessage: String,
        approvedByUser: Boolean
    ) {
        val summary = if (request.parameters.isEmpty()) {
            "No parameters"
        } else {
            request.parameters.entries.joinToString(" · ") { (k, v) ->
                val safeValue = if (k.contains("key", ignoreCase = true) || k.contains("secret", ignoreCase = true)) {
                    "[redacted]"
                } else {
                    v.take(80)
                }
                "$k=$safeValue"
            }
        }
        dao.insert(
            ActionHistoryEntity(
                requestId = request.requestId,
                actionId = definition.id.key,
                title = definition.title,
                riskLevel = definition.riskLevel.name,
                parametersSummary = summary,
                status = status,
                resultMessage = resultMessage.take(500),
                approvedByUser = approvedByUser,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getAllSnapshot(): List<ActionHistoryEntity> = dao.getAllSnapshot()

    suspend fun clearAll() = dao.clearAll()
}
