
package com.example.lifeos.service.ai

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AiIntentEntities(
    val title: String?,
    val date: String?,
    val time: String?,
    val dayOfWeek: String?,
    val taskType: String?,
    val selectedDays: List<String> = emptyList(),
    val category: String? = null,
    val frequency: String? = null,
    val targetPerWeek: Int? = null,
    val targetValue: Double? = null,
    val unit: String? = null,
    val reminderEnabled: Boolean = false,
    val reminderTime: String? = null
)

data class AiIntentResponse(
    val intent: String,
    val entities: AiIntentEntities,
    val reply: String,
    val requiresConfirmation: Boolean
)

object AiApiService {

    private const val BASE_URL = "http://127.0.0.1:8000"

    private const val CHAT_ENDPOINT = "$BASE_URL/chat"
    private const val INTENT_ENDPOINT = "$BASE_URL/intent"

    // Existing AI chat functionality
    fun sendMessage(message: String): String {

        val responseText = postMessage(CHAT_ENDPOINT, message)

        val jsonResponse = JSONObject(responseText)

        return jsonResponse.getString("response")
    }

    // AI intent detection
    fun detectIntent(message: String): AiIntentResponse {

        val responseText = postMessage(INTENT_ENDPOINT, message)

        val jsonResponse = JSONObject(responseText)

        val entitiesJson = jsonResponse.getJSONObject("entities")

        val selectedDaysJson = entitiesJson.optJSONArray("selected_days")

        val selectedDays = buildList {
            if (selectedDaysJson != null) {
                for (i in 0 until selectedDaysJson.length()) {
                    add(selectedDaysJson.getString(i))
                }
            }
        }

        val entities = AiIntentEntities(
            title = getNullableString(entitiesJson, "title"),
            date = getNullableString(entitiesJson, "date"),
            time = getNullableString(entitiesJson, "time"),
            dayOfWeek = getNullableString(entitiesJson, "day_of_week"),
            taskType = getNullableString(entitiesJson, "task_type"),
            selectedDays = selectedDays,
            category = getNullableString(entitiesJson, "category"),
            frequency = getNullableString(entitiesJson, "frequency"),
            targetPerWeek = getNullableInt(entitiesJson, "target_per_week"),
            targetValue = getNullableDouble(entitiesJson, "target_value"),
            unit = getNullableString(entitiesJson, "unit"),
            reminderEnabled = entitiesJson.optBoolean(
                "reminder_enabled",
                false
            ),
            reminderTime = getNullableString(
                entitiesJson,
                "reminder_time"
            )
        )

        return AiIntentResponse(
            intent = jsonResponse.getString("intent"),
            entities = entities,
            reply = jsonResponse.getString("reply"),
            requiresConfirmation = jsonResponse.getBoolean(
                "requires_confirmation"
            )
        )
    }

    // Shared HTTP communication
    private fun postMessage(
        endpoint: String,
        message: String
    ): String {

        var connection: HttpURLConnection? = null

        try {

            connection = URL(endpoint)
                .openConnection() as HttpURLConnection

            connection.requestMethod = "POST"
            connection.connectTimeout = 10000
            connection.readTimeout = 300000
            connection.doOutput = true

            connection.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            val requestBody = JSONObject()
                .put("message", message)
                .toString()

            connection.outputStream.use { output ->
                output.write(
                    requestBody.toByteArray(Charsets.UTF_8)
                )
            }

            val responseCode = connection.responseCode

            val responseText = if (responseCode in 200..299) {

                connection.inputStream.bufferedReader().use {
                    it.readText()
                }

            } else {

                connection.errorStream?.bufferedReader()?.use {
                    it.readText()
                } ?: "No error details received"

            }

            if (responseCode !in 200..299) {
                throw Exception(
                    "Backend error ($responseCode): $responseText"
                )
            }

            return responseText

        } finally {
            connection?.disconnect()
        }
    }

    // Handles JSON null values safely
    private fun getNullableString(
        json: JSONObject,
        key: String
    ): String? {

        return if (json.isNull(key)) {
            null
        } else {
            json.getString(key)
        }
    }

    private fun getNullableInt(
        json: JSONObject,
        key: String
    ): Int? {

        if (json.isNull(key)) return null

        val value = json.opt(key)

        return if (value is Number) {
            value.toInt()
        } else {
            null
        }
    }

    private fun getNullableDouble(
        json: JSONObject,
        key: String
    ): Double? {

        if (json.isNull(key)) return null

        val value = json.opt(key)

        return if (value is Number) {
            value.toDouble()
        } else {
            null
        }
    }
}
